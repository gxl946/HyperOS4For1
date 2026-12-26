package io.github.gxl946.hyperos4for1;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** Minimal HyperOS 4 Union OneTap (贴贴分享) WebSocket client + zip downloader. */
final class TapShareSession {
    interface Listener {
        void onRequest(String taskId, JSONObject json);
        void onRemoteCancel(String taskId, String reason);
        void onClosed(String reason);
    }

    private final String ip;
    private final int port;
    private final Listener listener;
    private SSLSocket socket;
    private InputStream in;
    private OutputStream out;
    private final Object writeLock = new Object();
    private volatile boolean closed;

    TapShareSession(String ip, int port, Listener listener) {
        this.ip = ip;
        this.port = port;
        this.listener = listener;
    }

    void connect() {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    doConnect();
                } catch (Throwable t) {
                    Log.e(Xp.TAG, "TapShare WS connect failed", t);
                    if (!closed) listener.onClosed("连接失败: " + t.getMessage());
                }
            }
        }, "hos4-tap-ws").start();
    }

    private void doConnect() throws Exception {
        SSLContext sc = SSLContext.getInstance("TLS");
        sc.init(null, new TrustManager[]{new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) {}
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {}
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }}, new SecureRandom());
        SSLSocket s = (SSLSocket) sc.getSocketFactory().createSocket();
        s.connect(new java.net.InetSocketAddress(ip, port), 8000);
        s.setSoTimeout(0);
        s.startHandshake();
        socket = s;
        in = s.getInputStream();
        out = s.getOutputStream();

        byte[] nonce = new byte[16];
        new SecureRandom().nextBytes(nonce);
        String key = android.util.Base64.encodeToString(nonce, android.util.Base64.NO_WRAP);
        String req = "GET /websocket HTTP/1.1\r\n"
                + "Host: " + ip + ":" + port + "\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + key + "\r\n"
                + "Sec-WebSocket-Version: 13\r\n\r\n";
        out.write(req.getBytes(StandardCharsets.US_ASCII));
        out.flush();

        String status = readHttpHeaders();
        Log.i(Xp.TAG, "TapShare WS handshake: " + status);
        if (status == null || !status.contains(" 101 ")) {
            throw new IOException("bad handshake: " + status);
        }
        readLoop();
    }

    private String readHttpHeaders() throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int state = 0;
        while (buf.size() < 8192) {
            int b = in.read();
            if (b < 0) return null;
            buf.write(b);
            if ((state == 0 || state == 2) && b == '\r') state++;
            else if ((state == 1 || state == 3) && b == '\n') {
                state++;
                if (state == 4) break;
            } else if (b == '\r') state = 1;
            else state = 0;
        }
        String all = buf.toString("UTF-8");
        int idx = all.indexOf("\r\n");
        return idx > 0 ? all.substring(0, idx) : all.trim();
    }

    private void readLoop() {
        try {
            ByteArrayOutputStream msg = null;
            int msgOpcode = 0;
            while (!closed) {
                int b0 = in.read();
                if (b0 < 0) break;
                int b1 = in.read();
                if (b1 < 0) break;
                boolean fin = (b0 & 0x80) != 0;
                int opcode = b0 & 0x0f;
                boolean masked = (b1 & 0x80) != 0;
                long len = b1 & 0x7f;
                if (len == 126) {
                    len = ((in.read() & 0xff) << 8) | (in.read() & 0xff);
                } else if (len == 127) {
                    len = 0;
                    for (int i = 0; i < 8; i++) len = (len << 8) | (in.read() & 0xff);
                }
                byte[] mask = null;
                if (masked) {
                    mask = new byte[4];
                    readFully(mask, 4);
                }
                if (len > 8 * 1024 * 1024) throw new IOException("frame too large " + len);
                byte[] payload = new byte[(int) len];
                readFully(payload, payload.length);
                if (masked) for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];

                if (opcode == 8) { // close
                    Log.i(Xp.TAG, "TapShare WS closed by peer");
                    break;
                }
                if (opcode == 9) { // ping
                    sendFrame(0x0A, payload);
                    continue;
                }
                if (opcode == 10) continue;
                if (opcode == 1 || opcode == 2) {
                    msg = new ByteArrayOutputStream();
                    msg.write(payload);
                    msgOpcode = opcode;
                } else if (opcode == 0 && msg != null) {
                    msg.write(payload);
                }
                if (fin && msg != null) {
                    byte[] full = msg.toByteArray();
                    if (msgOpcode == 1) handleText(new String(full, StandardCharsets.UTF_8));
                    msg = null;
                }
            }
        } catch (Throwable t) {
            if (!closed) Log.w(Xp.TAG, "TapShare WS read ended: " + t);
        } finally {
            if (!closed) listener.onClosed("连接已断开");
        }
    }

    private void readFully(byte[] dst, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(dst, off, len - off);
            if (n < 0) throw new IOException("eof");
            off += n;
        }
    }

    private void handleText(String text) {
        try {
            Log.i(Xp.TAG, "TapShare WS recv: " + text);
            int c1 = text.indexOf(':');
            if (c1 <= 0) return;
            String type = text.substring(0, c1);
            int c2 = text.indexOf(':', c1 + 1);
            if (c2 < 0) return;
            String idStr = text.substring(c1 + 1, c2);
            String rest = text.substring(c2 + 1);
            int q = rest.indexOf('?');
            String name = q >= 0 ? rest.substring(0, q) : rest;
            JSONObject json = null;
            if (q >= 0) {
                try { json = new JSONObject(rest.substring(q + 1)); } catch (Throwable ignored) {}
            }
            if (!"action".equals(type)) return;
            try { Integer.parseInt(idStr); } catch (Throwable t) { return; }
            if ("versionNegotiation".equalsIgnoreCase(name)) {
                JSONObject ack = new JSONObject();
                ack.put("version", 1);
                ack.put("threadLimit", 5);
                sendText("ack:" + idStr + ":" + name + "?" + ack.toString());
            } else if ("tapSendRequest".equalsIgnoreCase(name)) {
                JSONObject ack = new JSONObject();
                ack.put("role", 2);
                sendText("ack:" + idStr + ":" + name + "?" + ack.toString());
                String taskId = json != null ? json.optString("id", json.optString("taskId", "")) : "";
                listener.onRequest(taskId, json != null ? json : new JSONObject());
            } else if ("status".equalsIgnoreCase(name)) {
                if (json != null) {
                    int st = json.optInt("type");
                    String taskId = json.optString("taskId", "");
                    if (st == 2 || st == 3) listener.onRemoteCancel(taskId, json.optString("reason", ""));
                }
            }
        } catch (Throwable t) {
            Log.e(Xp.TAG, "TapShare WS handle failed", t);
        }
    }

    void sendStatus(String taskId, int type, String reason) {
        try {
            JSONObject json = new JSONObject();
            json.put("taskId", taskId);
            json.put("type", type);
            if (reason != null) json.put("reason", reason);
            sendText("action:1:status?" + json);
            Log.i(Xp.TAG, "TapShare WS sent status type=" + type + " task=" + taskId + " reason=" + reason);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "sendStatus failed", t);
        }
    }

    private void sendText(String text) {
        try {
            sendFrame(0x1, text.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable t) {
            Log.e(Xp.TAG, "TapShare WS send failed", t);
        }
    }

    private void sendFrame(int opcode, byte[] payload) throws IOException {
        synchronized (writeLock) {
            OutputStream o = out;
            if (o == null || socket == null || socket.isClosed()) throw new IOException("not connected");
            o.write(0x80 | (opcode & 0x0f));
            int len = payload.length;
            if (len < 126) {
                o.write(0x80 | len);
            } else if (len < 65536) {
                o.write(0x80 | 126);
                o.write((len >> 8) & 0xff);
                o.write(len & 0xff);
            } else {
                o.write(0x80 | 127);
                long l = len;
                for (int i = 7; i >= 0; i--) o.write((int) ((l >> (8 * i)) & 0xff));
            }
            byte[] mask = new byte[4];
            new SecureRandom().nextBytes(mask);
            o.write(mask);
            byte[] masked = new byte[len];
            for (int i = 0; i < len; i++) masked[i] = (byte) (payload[i] ^ mask[i & 3]);
            o.write(masked);
            o.flush();
        }
    }

    void close() {
        closed = true;
        try { if (socket != null) socket.close(); } catch (Throwable ignored) {}
    }

    static SSLSocketFactory trustAllFactory() throws Exception {
        SSLContext sc = SSLContext.getInstance("TLS");
        sc.init(null, new TrustManager[]{new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) {}
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {}
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }}, new SecureRandom());
        return sc.getSocketFactory();
    }

    static File downloadZip(String ip, int port, String taskId, File cacheDir) throws Exception {
        String url = "https://" + ip + ":" + port + "/download?taskId=" + URLEncoder.encode(taskId, "UTF-8");
        Log.i(Xp.TAG, "TapShare downloading " + url);
        HttpsURLConnection conn = (HttpsURLConnection) new URL(url).openConnection();
        conn.setSSLSocketFactory(trustAllFactory());
        conn.setHostnameVerifier(new HostnameVerifier() {
            @Override public boolean verify(String hostname, SSLSession session) { return true; }
        });
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(120000);
        int code = conn.getResponseCode();
        if (code != 200) throw new IOException("HTTP " + code);
        File zb = new File(cacheDir, "tapshare_" + System.currentTimeMillis() + ".zip");
        InputStream is = conn.getInputStream();
        FileOutputStream fos = new FileOutputStream(zb);
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
        } finally {
            try { is.close(); } catch (Throwable ignored) {}
            try { fos.close(); } catch (Throwable ignored) {}
            conn.disconnect();
        }
        return zb;
    }

    static List<String> extractToDownloads(Context ctx, File zipFile, String sender) throws Exception {
        List<String> saved = new ArrayList<>();
        ContentResolver cr = ctx.getContentResolver();
        String relPath = Environment.DIRECTORY_DOWNLOADS + "/MiShare";
        ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile));
        try {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String name = e.getName();
                int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
                if (slash >= 0) name = name.substring(slash + 1);
                if (name.isEmpty()) continue;
                String unique = name;
                int dot = name.lastIndexOf('.');
                for (int k = 1; saved.contains(unique); k++) {
                    unique = dot > 0 ? name.substring(0, dot) + " (" + k + ")" + name.substring(dot) : name + " (" + k + ")";
                }
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, unique);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, relPath);
                String mime = URLConnection.guessContentTypeFromName(unique);
                if (mime != null) cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IOException("MediaStore insert failed for " + unique);
                OutputStream os = cr.openOutputStream(uri);
                if (os == null) throw new IOException("openOutputStream failed for " + unique);
                try {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = zis.read(buf)) > 0) os.write(buf, 0, n);
                } finally {
                    try { os.close(); } catch (Throwable ignored) {}
                }
                cv.clear();
                cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(uri, cv, null, null);
                saved.add(unique);
            }
        } finally {
            try { zis.close(); } catch (Throwable ignored) {}
        }
        return saved;
    }
}

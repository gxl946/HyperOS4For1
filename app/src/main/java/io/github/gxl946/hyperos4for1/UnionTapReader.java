package io.github.gxl946.hyperos4for1;

import android.nfc.Tag;
import android.nfc.tech.IsoDep;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** K40 reader for HyperOS 4 Union T4T HCE tags (贴贴分享). */
final class UnionTapReader {
    static final byte[] AID = hex("D15600015101");
    static final byte[] SELECT_AID = hex("00A4040006D15600015101");
    static final byte[] GET_INFO = hex("00CAA40100");
    static final byte[] GET_CONN = hex("00CAA40200");

    static final class Info {
        String name = "";
        String deviceId = "";
        String ip = "";
        int port;
        int type;
        byte role;
        String ssid;
        String psk;
        String summary() {
            return "name=" + name + " ip=" + ip + " port=" + port + " type=" + type
                    + " role=" + role + " id=" + deviceId;
        }
    }

    private UnionTapReader() {}

    static Info read(Tag tag) {
        IsoDep iso = IsoDep.get(tag);
        if (iso == null) return null;
        try {
            iso.connect();
            iso.setTimeout(2500);
            Log.i(Xp.TAG, "UnionT4T tag id=" + hexStr(tag.getId())
                    + " hist=" + hexStr(iso.getHistoricalBytes())
                    + " hi=" + hexStr(iso.getHiLayerResponse()));
            // HyperOS 4's own reader starts with GET DATA directly (no SELECT AID);
            // the T4T tag exposed by the phone accepts it on a fresh connection.
            byte[] devRaw = pull(iso, GET_INFO, 0, "direct");
            if (devRaw == null) {
                try {
                    byte[] sel = iso.transceive(SELECT_AID);
                    Log.i(Xp.TAG, "UnionT4T SELECT resp=" + hexStr(sel));
                } catch (Throwable t) {
                    Log.w(Xp.TAG, "UnionT4T SELECT failed: " + t);
                }
                devRaw = pull(iso, GET_INFO, 2, "after-select");
            }
            if (devRaw == null) return null;
            byte[] connRaw = pull(iso, GET_CONN, 10, "conn");
            if (connRaw == null) return null;
            Log.i(Xp.TAG, "UnionT4T dev=" + devRaw.length + " conn=" + connRaw.length
                    + " devHex=" + hexStr(devRaw) + " connHex=" + hexStr(connRaw));
            Info info = new Info();
            BundleMap dev = Tlv.decode(devRaw);
            BundleMap conn = Tlv.decode(connRaw);
            info.name = dev.getString(6);
            byte[] id = dev.getBytes(4);
            if (id != null) info.deviceId = hexStr(id);
            byte[] ip = dev.getBytes(23);
            if (ip != null && ip.length == 4) {
                info.ip = (ip[0] & 0xff) + "." + (ip[1] & 0xff) + "." + (ip[2] & 0xff) + "." + (ip[3] & 0xff);
            }
            info.type = conn.getByte(18) & 0xff;
            info.role = (byte) conn.getByte(19);
            info.port = conn.getShort(30);
            info.ssid = conn.getString(26);
            info.psk = conn.getString(27);
            Log.i(Xp.TAG, "UnionT4T parsed " + info.summary());
            return info;
        } catch (Throwable t) {
            Log.w(Xp.TAG, "UnionT4T read failed: " + t);
            return null;
        } finally {
            try { iso.close(); } catch (Throwable ignored) {}
        }
    }

    private static byte[] pull(IsoDep iso, byte[] cmd, int retries, String label) {
        for (int attempt = 0; attempt <= retries; attempt++) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            boolean retry = false;
            for (int i = 0; i < 48; i++) {
                byte[] resp;
                try { resp = iso.transceive(cmd); } catch (java.io.IOException e) { Log.w(Xp.TAG, "UnionT4T " + label + " transceive: " + e); return null; }
                if (resp == null || resp.length < 2) { retry = true; break; }
                int sw = ((resp[resp.length - 2] & 0xff) << 8) | (resp[resp.length - 1] & 0xff);
                if (sw == 0x6A82 || sw == 0x6D00) {
                    Log.w(Xp.TAG, "UnionT4T " + label + " GET DATA sw=0x" + Integer.toHexString(sw)
                            + " attempt=" + attempt + " resp=" + hexStr(resp));
                    retry = true;
                    break;
                }
                out.write(resp, 0, resp.length - 2);
                if (sw == 0x9000) return out.toByteArray();
                if ((sw >> 8) != 0x61) {
                    Log.w(Xp.TAG, "UnionT4T " + label + " GET DATA sw=0x" + Integer.toHexString(sw)
                            + " resp=" + hexStr(resp));
                    return null;
                }
            }
            if (!retry) return null;
            if (attempt < retries) {
                try { Thread.sleep(300L); } catch (InterruptedException ignored) { return null; }
            }
        }
        return null;
    }

    private static boolean swOk(byte[] resp) {
        if (resp == null || resp.length < 2) return false;
        int sw = ((resp[resp.length - 2] & 0xff) << 8) | (resp[resp.length - 1] & 0xff);
        return sw == 0x9000;
    }

    static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    static String hexStr(byte[] b) {
        if (b == null) return "null";
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02X", x & 0xff));
        return sb.toString();
    }

    static final class BundleMap {
        final java.util.Map<Integer, byte[]> map;
        BundleMap(java.util.Map<Integer, byte[]> m) { map = m; }
        byte[] getBytes(int tag) { return map.get(tag); }
        int getByte(int tag) {
            byte[] b = map.get(tag);
            return b != null && b.length > 0 ? (b[0] & 0xff) : 0;
        }
        int getShort(int tag) {
            byte[] b = map.get(tag);
            if (b == null || b.length < 2) return 0;
            return ((b[0] & 0xff) << 8) | (b[1] & 0xff);
        }
        String getString(int tag) {
            byte[] b = map.get(tag);
            if (b == null) return "";
            try { return new String(b, StandardCharsets.UTF_8); } catch (Throwable t) { return ""; }
        }
    }

    static final class Tlv {
        static BundleMap decode(byte[] data) {
            java.util.LinkedHashMap<Integer, byte[]> out = new java.util.LinkedHashMap<>();
            if (data == null) return new BundleMap(out);
            int i = 0;
            while (i + 2 <= data.length) {
                int tag = data[i] & 0xff;
                int len = data[i + 1] & 0xff;
                i += 2;
                if (i + len > data.length) len = data.length - i;
                out.put(tag, Arrays.copyOfRange(data, i, i + len));
                i += len;
            }
            return new BundleMap(out);
        }
    }
}

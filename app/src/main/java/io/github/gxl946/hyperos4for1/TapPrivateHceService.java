package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.nfc.cardemulation.HostApduService;
import android.os.Bundle;
import android.util.Base64;
import android.util.Log;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * K40 as the HyperOS 4 TapShare T4T sender card.
 *
 * HyperOS 4 (K80) reader, after reading E104, selects AID F07869616F6D692E636F6D2F746170,
 * writes its own NDEF into our write buffer (D6), reads our local NDEF back (B0), then sends
 * VERIFY (20) and tells its MiConnect the transfer is done. We keep the K80-written NDEF in
 * Config so NfcDispatchHooks can pass the K80 URL to K40's MiConnect after field-off.
 */
public final class TapPrivateHceService extends HostApduService {
    private static final String TAG = "HyperOS4For1";
    private static final byte[] SW_OK = new byte[]{(byte) 0x90, 0x00};
    private static final byte[] SW_FAIL = new byte[]{(byte) 0x6A, (byte) 0x82};
    private static final byte[] SELECT_E105 = new byte[]{
            0x00, (byte) 0xA4, 0x00, 0x0C, 0x02, (byte) 0xE1, 0x05
    };

    private static final Object LOCK = new Object();
    private static volatile byte[] sLocalNdef;
    private static volatile byte[] sWriteBuf;
    private static volatile int sWritePos;
    private static volatile boolean sWriteDone;

    private Context app() {
        Context c = getApplicationContext();
        return c != null ? c : this;
    }

    private static byte[] ok() {
        return SW_OK.clone();
    }

    private static byte[] fail() {
        return SW_FAIL.clone();
    }

    private static byte[] withSw(byte[] data) {
        if (data == null) return fail();
        byte[] out = new byte[data.length + 2];
        System.arraycopy(data, 0, out, 0, data.length);
        out[data.length] = (byte) 0x90;
        out[data.length + 1] = 0x00;
        return out;
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data == null || prefix == null || data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) if (data[i] != prefix[i]) return false;
        return true;
    }

    private static String currentTapUrl(Context ctx) {
        String url = Config.getString(ctx, Config.KEY_TAP_URL, "");
        if (url == null || url.isEmpty()) {
            String dev = Config.getString(ctx, Config.KEY_TAP_DEVICE_ID, "");
            String adv = Config.getString(ctx, Config.KEY_TAP_ADVDATA, "");
            if (!dev.isEmpty() && !adv.isEmpty()) {
                try {
                    url = "https://g.hyperconnect.mi.com/oneHop/receive?deviceid=" + dev
                            + "&advdata=" + URLEncoder.encode(adv, "UTF-8");
                } catch (Throwable ignored) {}
            }
        }
        return url == null ? "" : url;
    }

    private static byte[] localNdef(Context ctx) {
        byte[] local = sLocalNdef;
        if (local != null && local.length > 0) return local;
        String url = currentTapUrl(ctx);
        if (url.isEmpty()) return new byte[0];
        local = TapNdef.bytes(url);
        sLocalNdef = local;
        return local;
    }

    @Override
    public byte[] processCommandApdu(byte[] apdu, Bundle extras) {
        if (!TapShareGate.enabled(app())) return fail();
        if (apdu == null || apdu.length < 4) return fail();
        int cla = apdu[0] & 0xFF;
        int ins = apdu[1] & 0xFF;
        int p1 = apdu[2] & 0xFF;
        int p2 = apdu[3] & 0xFF;
        Context ctx = app();
        try {
            if (ins == 0xA4) {
                if (startsWith(apdu, TapNdef.AID_PRIVATE_TAP)) {
                    synchronized (LOCK) {
                        sLocalNdef = TapNdef.bytes(currentTapUrl(ctx));
                        sWriteBuf = null;
                        sWritePos = 0;
                        sWriteDone = false;
                        Config.setString(ctx, Config.KEY_TAP_PRIVATE_NDEF, "");
                        Log.i(TAG, "TAP-HCE select private aid localLen=" + sLocalNdef.length
                                + " urlLen=" + currentTapUrl(ctx).length());
                    }
                    return ok();
                }
                if (startsWith(apdu, TapNdef.AID_MITOUCH_T4T)) {
                    synchronized (LOCK) {
                        sLocalNdef = null;
                        sWriteBuf = null;
                        sWritePos = 0;
                        sWriteDone = false;
                    }
                    Log.i(TAG, "TAP-HCE select T4T aid (reset)");
                    return ok();
                }
                if (startsWith(apdu, SELECT_E105)) {
                    synchronized (LOCK) {
                        sLocalNdef = null;
                        sWriteBuf = null;
                        sWritePos = 0;
                        sWriteDone = false;
                        Config.setString(ctx, Config.KEY_TAP_PRIVATE_NDEF, "");
                    }
                    Log.i(TAG, "TAP-HCE select E105");
                    return ok();
                }
                Log.i(TAG, "TAP-HCE select unknown apdu=" + hex(apdu, 24));
                return fail();
            }
            if (ins == 0xD6) {
                return handleUpdateBinary(apdu, ctx);
            }
            if (ins == 0xB0) {
                return handleReadBinary(p1, p2, apdu, ctx);
            }
            if (ins == 0x20) {
                int status = apdu.length > 5 ? (apdu[5] & 0xFF) : -1;
                Log.i(TAG, "TAP-HCE verify status=" + status);
                return ok();
            }
            Log.i(TAG, "TAP-HCE unknown ins=" + Integer.toHexString(ins) + " apdu=" + hex(apdu, 24));
            return fail();
        } catch (Throwable t) {
            Log.e(TAG, "TAP-HCE process failed", t);
            return fail();
        }
    }

    private byte[] handleUpdateBinary(byte[] apdu, Context ctx) {
        if (apdu.length < 5) return fail();
        int off = ((apdu[2] & 0xFF) << 8) | (apdu[3] & 0xFF);
        int len = apdu[4] & 0xFF;
        if (off == 0 && len == 2 && apdu.length >= 7) {
            int total = ((apdu[5] & 0xFF) << 8) | (apdu[6] & 0xFF);
            synchronized (LOCK) {
                sWriteBuf = new byte[Math.max(total, 1)];
                sWritePos = 0;
                sWriteDone = false;
            }
            Log.i(TAG, "TAP-HCE write length=" + total);
            return ok();
        }
        int idx = off - 2;
        if (idx < 0 || apdu.length < 5 + len) {
            Log.w(TAG, "TAP-HCE write bad off=" + off + " len=" + len + " apduLen=" + apdu.length);
            return fail();
        }
        synchronized (LOCK) {
            if (sWriteBuf == null) {
                Log.w(TAG, "TAP-HCE write before length command off=" + off);
                return fail();
            }
            if (idx + len > sWriteBuf.length) {
                Log.w(TAG, "TAP-HCE write overflow off=" + off + " len=" + len + " buf=" + sWriteBuf.length);
                return fail();
            }
            System.arraycopy(apdu, 5, sWriteBuf, idx, len);
            sWritePos += len;
            boolean done = sWritePos >= sWriteBuf.length;
            if (done) {
                sWriteDone = true;
                byte[] written = new byte[sWritePos];
                System.arraycopy(sWriteBuf, 0, written, 0, sWritePos);
                String b64 = Base64.encodeToString(written, Base64.NO_WRAP);
                Config.setString(ctx, Config.KEY_TAP_PRIVATE_NDEF, b64);
                String peerUrl = parseUrl(written);
                Log.i(TAG, "TAP-HCE peer write complete len=" + written.length
                        + " url=" + peerUrl + " head=" + hex(written, 16));
            }
        }
        return ok();
    }

    private byte[] handleReadBinary(int p1, int p2, byte[] apdu, Context ctx) {
        int off = (p1 << 8) | p2;
        int le = apdu.length > 4 ? (apdu[4] & 0xFF) : 0;
        if (le == 0) le = 256;
        byte[] local = localNdef(ctx);
        if (off == 0 && le == 2) {
            int n = local.length;
            return new byte[]{(byte) ((n >> 8) & 0xFF), (byte) (n & 0xFF), (byte) 0x90, 0x00};
        }
        int idx = off - 2;
        if (idx < 0 || idx > local.length) {
            Log.w(TAG, "TAP-HCE read bad off=" + off + " le=" + le + " localLen=" + local.length);
            return fail();
        }
        int n = Math.min(le, local.length - idx);
        byte[] data = new byte[n];
        System.arraycopy(local, idx, data, 0, n);
        Log.i(TAG, "TAP-HCE read off=" + off + " le=" + le + " -> " + n + " localLen=" + local.length);
        return withSw(data);
    }

    private static String parseUrl(byte[] data) {
        try {
            android.nfc.NdefMessage msg = new android.nfc.NdefMessage(data);
            for (android.nfc.NdefRecord r : msg.getRecords()) {
                if (r.getTnf() == android.nfc.NdefRecord.TNF_WELL_KNOWN
                        && java.util.Arrays.equals(r.getType(), android.nfc.NdefRecord.RTD_URI)) {
                    android.net.Uri u = r.toUri();
                    if (u != null) return u.toString();
                }
            }
        } catch (Throwable ignored) {}
        try {
            String s = new String(data, StandardCharsets.UTF_8);
            int i = s.indexOf("https://g.hyperconnect.mi.com");
            if (i >= 0) {
                int j = i;
                while (j < s.length() && s.charAt(j) > 0x20 && s.charAt(j) < 0x7f) j++;
                return s.substring(i, j);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String hex(byte[] b, int max) {
        if (b == null) return "null";
        StringBuilder sb = new StringBuilder();
        int n = Math.min(b.length, max);
        for (int i = 0; i < n; i++) sb.append(String.format("%02x", b[i] & 0xFF));
        if (b.length > max) sb.append("...");
        return sb.toString();
    }

    @Override
    public void onDeactivated(int reason) {
        Log.i(TAG, "TAP-HCE deactivated reason=" + reason + " writeDone=" + sWriteDone + " writePos=" + sWritePos);
    }
}
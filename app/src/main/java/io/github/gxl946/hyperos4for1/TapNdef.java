package io.github.gxl946.hyperos4for1;

import android.nfc.NdefMessage;
import android.nfc.NdefRecord;

/** HyperOS 4 MiTouch "tap_top" T4T wire format shared by the K40 reader and card sides. */
final class TapNdef {
    /** Standard NFC Forum T4T select; HyperOS 4 treats it as MI_TOUCH_T4T_SELECT_AID. */
    static final byte[] AID_MITOUCH_T4T = new byte[]{
            0x00, (byte) 0xA4, 0x04, 0x00, 0x07,
            (byte) 0xD2, 0x76, 0x00, 0x00, (byte) 0x85, 0x01, 0x01, 0x00
    };
    /** 15-byte private AID: F07869616F6D692E636F6D2F746170. */
    static final String AID_PRIVATE_TAP_HEX = "F07869616F6D692E636F6D2F746170";
    static final byte[] AID_PRIVATE_TAP = new byte[]{
            0x00, (byte) 0xA4, 0x04, 0x00, 0x0F,
            (byte) 0xF0, 0x78, 0x69, 0x61, 0x6F, 0x6D, 0x69, 0x2E, 0x63, 0x6F, 0x6D, 0x2F, 0x74, 0x61, 0x70
    };
    private static final String MI_DOMAIN = "com.xiaomi.mi_connect_service";
    private static final String MI_TYPE = "tap_top";
    /** TLV: version=1, targetType=1 (share to Xiaomi), flag=0. */
    private static final byte[] MI_PAYLOAD = new byte[]{
            0x00, 0x01, 0x01,
            0x01, 0x01, 0x01,
            0x02, 0x01, 0x00
    };

    private TapNdef() {}

    static NdefMessage message(String url) {
        // HyperOS 4 NfcDispatcher.isSkipForMitouch() inspects records[0].toUri() only:
        // the hyperconnect URL must be the first record so K80 skips stock dispatch and
        // never falls through to com.miui.tsmclient (transit card page). K80's
        // NfcMiTouchUtils.parseT4tNdefMessage() scans all records, so order is otherwise safe.
        return new NdefMessage(new NdefRecord[]{
                NdefRecord.createUri(url),
                NdefRecord.createExternal(MI_DOMAIN, MI_TYPE, MI_PAYLOAD)
        });
    }

    static byte[] bytes(String url) {
        return message(url).toByteArray();
    }
}
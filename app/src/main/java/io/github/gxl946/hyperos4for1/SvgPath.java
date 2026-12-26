package io.github.gxl946.hyperos4for1;

import android.graphics.Path;

/** Minimal SVG path parser for the absolute M/L/H/V/C/Z paths used by HyperOS 4 vector drawables. */
final class SvgPath {
    private SvgPath() {}

    private static final class Cursor {
        final String s;
        final int n;
        int i;
        Cursor(String s) { this.s = s; this.n = s.length(); }

        void skip() {
            while (i < n) {
                char c = s.charAt(i);
                if (c == ' ' || c == ',' || c == '\n' || c == '\t' || c == '\r') i++;
                else break;
            }
        }

        boolean end() {
            skip();
            return i >= n;
        }

        char peek() {
            skip();
            return i < n ? s.charAt(i) : 0;
        }

        float num() {
            skip();
            int start = i;
            if (i < n && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
            boolean dot = false;
            while (i < n) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') {
                    i++;
                } else if (c == '.' && !dot) {
                    dot = true;
                    i++;
                } else {
                    break;
                }
            }
            if (i == start) return 0f;
            try {
                return Float.parseFloat(s.substring(start, i));
            } catch (Throwable t) {
                return 0f;
            }
        }
    }

    static Path parse(String s) {
        Path path = new Path();
        if (s == null || s.length() == 0) return path;
        Cursor c = new Cursor(s);
        char cmd = 0;
        float cx = 0f, cy = 0f;
        while (!c.end()) {
            char ch = c.peek();
            if (Character.isLetter(ch)) {
                cmd = ch;
                c.i++;
                if (cmd == 'Z' || cmd == 'z') {
                    path.close();
                    continue;
                }
            }
            if (cmd == 'M') {
                float x = c.num(), y = c.num();
                path.moveTo(x, y);
                cx = x; cy = y;
                cmd = 'L';
            } else if (cmd == 'L') {
                float x = c.num(), y = c.num();
                path.lineTo(x, y);
                cx = x; cy = y;
            } else if (cmd == 'H') {
                float x = c.num();
                path.lineTo(x, cy);
                cx = x;
            } else if (cmd == 'V') {
                float y = c.num();
                path.lineTo(cx, y);
                cy = y;
            } else if (cmd == 'C') {
                float x1 = c.num(), y1 = c.num();
                float x2 = c.num(), y2 = c.num();
                float x3 = c.num(), y3 = c.num();
                path.cubicTo(x1, y1, x2, y2, x3, y3);
                cx = x3; cy = y3;
            } else {
                c.i++;
            }
        }
        return path;
    }
}
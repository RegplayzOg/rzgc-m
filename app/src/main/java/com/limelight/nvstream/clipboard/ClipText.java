package com.limelight.nvstream.clipboard;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class ClipText {
    public static final int MAX_BYTES = 262144;

    private static final char REPLACEMENT = '\uFFFD';
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    public final String text;
    public final byte[] bytes;
    public final String hash;

    private ClipText(String text) {
        this.text = text;
        this.bytes = text.getBytes(StandardCharsets.UTF_8);
        this.hash = sha256(bytes);
    }

    public static ClipText of(CharSequence raw) {
        return new ClipText(canonical(raw));
    }

    public boolean isEmpty() {
        return bytes.length == 0;
    }

    public boolean isTooLarge() {
        return bytes.length > MAX_BYTES;
    }

    static String canonical(CharSequence raw) {
        String source = raw.toString();
        int length = source.indexOf('\0');
        if (length < 0) {
            length = source.length();
        }
        StringBuilder out = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            char c = source.charAt(i);
            if (c == '\r') {
                out.append('\n');
                if (i + 1 < length && source.charAt(i + 1) == '\n') {
                    i++;
                }
            } else if (Character.isHighSurrogate(c)) {
                if (i + 1 < length && Character.isLowSurrogate(source.charAt(i + 1))) {
                    out.append(c).append(source.charAt(++i));
                } else {
                    out.append(REPLACEMENT);
                }
            } else if (Character.isLowSurrogate(c)) {
                out.append(REPLACEMENT);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String sha256(byte[] data) {
        byte[] digest;
        try {
            digest = MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        char[] out = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) {
            out[i * 2] = HEX[(digest[i] >> 4) & 0xF];
            out[i * 2 + 1] = HEX[digest[i] & 0xF];
        }
        return new String(out);
    }
}

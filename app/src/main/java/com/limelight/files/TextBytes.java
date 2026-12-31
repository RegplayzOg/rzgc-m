package com.limelight.files;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class TextBytes {
    private static final Charset WINDOWS = Charset.forName("windows-1252");

    private Charset charset;
    private byte[] rest = new byte[0];

    public static String decode(byte[] data, boolean cut) {
        return new TextBytes().add(data, data.length, cut, false);
    }

    private static boolean starts(byte[] data, int... mark) {
        for (int i = 0; i < mark.length; i++) {
            if (data.length <= i || (data[i] & 0xFF) != mark[i]) {
                return false;
            }
        }
        return true;
    }

    private static String utf8(byte[] data, int length) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data, 0, length)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    public String next(byte[] data, int length, boolean more) {
        return add(data, length, more, more);
    }

    private boolean wide() {
        return charset == StandardCharsets.UTF_16LE || charset == StandardCharsets.UTF_16BE;
    }

    private String add(byte[] data, int length, boolean cut, boolean wholeLines) {
        byte[] all = Arrays.copyOf(rest, rest.length + length);
        System.arraycopy(data, 0, all, rest.length, length);
        int mark = 0;
        if (charset == null) {
            charset = starts(all, 0xFF, 0xFE) ? StandardCharsets.UTF_16LE
                    : starts(all, 0xFE, 0xFF) ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8;
            mark = wide() ? 2 : starts(all, 0xEF, 0xBB, 0xBF) ? 3 : 0;
        }
        all = Arrays.copyOfRange(all, mark, all.length);
        int end = wholeLines ? lastLine(all) : all.length;
        if (wide()) {
            end &= ~1;
        }
        rest = Arrays.copyOfRange(all, end, all.length);
        if (charset != StandardCharsets.UTF_8) {
            return new String(all, 0, end, charset);
        }
        for (int drop = 0; drop <= (cut ? 3 : 0) && drop <= end; drop++) {
            String text = utf8(all, end - drop);
            if (text != null) {
                rest = Arrays.copyOfRange(all, end - drop, all.length);
                return text;
            }
        }
        charset = WINDOWS;
        return new String(all, 0, end, charset);
    }

    private int lastLine(byte[] all) {
        for (int i = all.length - 1; i > 0; i--) {
            if (all[i] == '\n') {
                return charset == StandardCharsets.UTF_16LE ? Math.min(all.length, i + 2) : i + 1;
            }
        }
        return all.length;
    }
}

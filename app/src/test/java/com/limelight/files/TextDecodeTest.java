package com.limelight.files;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class TextDecodeTest {
    @Test
    public void commonEncodings() {
        assertEquals("héllo 文件", TextBytes.decode("héllo 文件".getBytes(StandardCharsets.UTF_8), false));
        assertEquals("hi", TextBytes.decode(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'h', 'i'}, false));
        assertEquals("hi", TextBytes.decode(new byte[]{(byte) 0xFF, (byte) 0xFE, 'h', 0, 'i', 0}, false));
        assertEquals("hi", TextBytes.decode(new byte[]{(byte) 0xFE, (byte) 0xFF, 0, 'h', 0, 'i'}, false));
        assertEquals("caf\u00e9", TextBytes.decode(new byte[]{'c', 'a', 'f', (byte) 0xE9}, false));
        assertEquals("", TextBytes.decode(new byte[0], false));
    }

    @Test
    public void aCutCharacterAtTheEndIsDropped() {
        byte[] whole = "abc文".getBytes(StandardCharsets.UTF_8);
        assertEquals("abc", TextBytes.decode(Arrays.copyOf(whole, whole.length - 1), true));
        assertEquals("abc", TextBytes.decode(Arrays.copyOf(whole, whole.length - 2), true));
        assertEquals("abc文", TextBytes.decode(whole, true));
    }
}

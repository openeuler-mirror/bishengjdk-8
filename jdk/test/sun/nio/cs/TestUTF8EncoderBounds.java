/*
 * Copyright (c) Huawei Technologies Co., Ltd. 2026-2026. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary Check UTF-8 array encoder stores at vector and destination boundaries
 * @requires os.arch == "aarch64"
 * @run main/othervm -Xbatch -XX:-TieredCompilation -XX:+UseUTFConversionIntrinsics TestUTF8EncoderBounds
 */

import sun.nio.cs.ArrayEncoder;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Check UTF-8 array encoder stores at vector and destination boundaries.
 *
 * @since 2026-12-09
 */
public class TestUTF8EncoderBounds {
    private static final byte FILL = 0x55;

    public static void main(String[] args) throws Exception {
        CharsetEncoder rawEncoder = StandardCharsets.UTF_8.newEncoder();
        if (!(rawEncoder instanceof ArrayEncoder)) {
            throw new AssertionError("UTF-8 encoder must implement ArrayEncoder");
        }
        ArrayEncoder encoder = (ArrayEncoder) rawEncoder;
        String[] patterns = {
            "ABCDEFGH", "\u4e2d\u0800", "\u0080\u07ff",
            "AAAAAAA\u0080", "\u4e2dAAAAAAA",
            "\u4e2d\u4e2d\u4e2d\u4e2dAA\u0080A", "AAAAAAA\ud83d\ude00"
        };
        int[] lengths = {
            7, 8, 9, 16, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 64, 8192, 8195
        };

        for (String pattern : patterns) {
            for (int length : lengths) {
                checkCase(encoder, pattern, length);
            }
        }
    }

    private static void checkCase(ArrayEncoder encoder, String pattern, int length) throws Exception {
        StringBuilder sb = new StringBuilder();
        while (sb.length() < length) {
            sb.append(pattern);
        }
        sb.setLength(length);
        if (Character.isHighSurrogate(sb.charAt(length - 1))) {
            sb.setCharAt(length - 1, 'A');
        }
        String text = sb.toString();
        ByteBuffer encoded = StandardCharsets.UTF_8.encode(text);
        byte[] expected = new byte[encoded.remaining()];
        encoded.get(expected);

        // Use a nonzero source offset and leave bytes after the encoded
        // prefix observable even for an all-three-byte block.
        char[] src = ("!" + text + "!").toCharArray();
        int max = 3 * length;
        int[] capacities = {max + 16, max, expected.length};
        for (int capacity : capacities) {
            checkCapacity(encoder, text, src, expected, capacity);
        }
        checkZipName(text, expected);
    }

    private static void checkCapacity(ArrayEncoder encoder, String text,
            char[] src, byte[] expected, int capacity) {
        int length = text.length();
        byte[] dst = new byte[capacity];
        byte[] wanted = new byte[capacity];
        Arrays.fill(wanted, FILL);
        System.arraycopy(expected, 0, wanted, 0, expected.length);
        int iterations = length <= 64 ? 500 : 2;
        for (int i = 0; i < iterations; i++) {
            Arrays.fill(dst, FILL);
            int n = encoder.encode(src, 1, length, dst);
            if (n != expected.length || !Arrays.equals(dst, wanted)) {
                throw new AssertionError("ArrayEncoder: length=" + length
                        + ", capacity=" + capacity + ", result=" + n);
            }
            if (!Arrays.equals(expected, text.getBytes(StandardCharsets.UTF_8))) {
                throw new AssertionError("String.getBytes: length=" + length);
            }
        }
    }

    private static void checkZipName(String name, byte[] expected) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry(name));
        }
        byte[] archive = bytes.toByteArray();
        int length = (archive[ZipEntry.LOCNAM] & 0xff) | ((archive[ZipEntry.LOCNAM + 1] & 0xff) << 8);
        byte[] storedName = Arrays.copyOfRange(archive, ZipEntry.LOCHDR, ZipEntry.LOCHDR + length);
        if (length != expected.length || !Arrays.equals(expected, storedName)) {
            throw new AssertionError("Zip entry name: length=" + name.length());
        }
    }
}

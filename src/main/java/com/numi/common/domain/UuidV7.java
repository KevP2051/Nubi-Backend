package com.numi.common.domain;

import java.security.SecureRandom;
import java.util.UUID;

public final class UuidV7 {

  
    private static final SecureRandom RANDOM = new SecureRandom();

    private UuidV7() {
    }

    public static UUID next() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);

        long millis = System.currentTimeMillis();

       
        bytes[0] = (byte) (millis >>> 40);
        bytes[1] = (byte) (millis >>> 32);
        bytes[2] = (byte) (millis >>> 24);
        bytes[3] = (byte) (millis >>> 16);
        bytes[4] = (byte) (millis >>> 8);
        bytes[5] = (byte) millis;

        bytes[6] = (byte) ((bytes[6] & 0x0F) | 0x70);

        bytes[8] = (byte) ((bytes[8] & 0x3F) | 0x80);

        return new UUID(toLong(bytes, 0), toLong(bytes, 8));
    }

    private static long toLong(byte[] bytes, int offset) {
        long value = 0;
        for (int i = offset; i < offset + 8; i++) {
            value = (value << 8) | (bytes[i] & 0xFFL);
        }
        return value;
    }
}

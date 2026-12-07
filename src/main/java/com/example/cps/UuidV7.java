package com.example.cps;
import java.security.SecureRandom;
import java.util.UUID;
public final class UuidV7 {
    private static final SecureRandom R = new SecureRandom();
    private UuidV7() {}
    public static UUID next() {
        long ts = System.currentTimeMillis() & 0xFFFFFFFFFFFFL;
        long msb = (ts << 16) | 0x7000L | (R.nextInt() & 0x0FFFL);
        long lsb = R.nextLong();
        lsb = (lsb & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(msb, lsb);
    }
}

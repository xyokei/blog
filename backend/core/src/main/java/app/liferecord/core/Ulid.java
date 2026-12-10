package app.liferecord.core;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * 26 字符 Crockford Base32 的 ULID:48 位毫秒时间戳 + 80 位随机数。
 * 只接受大写字符,与数据库 {@code ascii_bin} 列一致。
 */
public record Ulid(String value) {

    public static final String FIELD = "mediaId";
    public static final int LENGTH = 26;

    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final long MAX_TIMESTAMP = (1L << 48) - 1;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /** 用给定时刻和安全随机数生成。 */
    public static Ulid generate(Instant at) {
        return generate(at, SECURE_RANDOM);
    }

    public static Ulid generate(Instant at, RandomGenerator random) {
        Objects.requireNonNull(at, "at");
        long millis = at.toEpochMilli();
        if (millis < 0 || millis > MAX_TIMESTAMP) {
            throw new IllegalArgumentException("instant out of ULID range: " + at);
        }
        char[] out = new char[LENGTH];
        long ts = millis;
        for (int i = 9; i >= 0; i--) {
            out[i] = ALPHABET.charAt((int) (ts & 31));
            ts >>>= 5;
        }
        for (int i = 10; i < LENGTH; i++) {
            out[i] = ALPHABET.charAt(random.nextInt(32));
        }
        return new Ulid(new String(out));
    }

    public static Result<Ulid> parse(String raw) {
        if (raw == null || raw.length() != LENGTH) {
            return Result.err(FIELD, "must be a 26-character ULID");
        }
        for (int i = 0; i < LENGTH; i++) {
            if (ALPHABET.indexOf(raw.charAt(i)) < 0) {
                return Result.err(FIELD, "contains an invalid ULID character");
            }
        }
        // 首字符大于 7 会使 48 位时间戳溢出
        if (raw.charAt(0) > '7') {
            return Result.err(FIELD, "timestamp part overflows 48 bits");
        }
        return Result.ok(new Ulid(raw));
    }

    /** 内嵌的毫秒时间戳。 */
    public Instant timestamp() {
        long ms = 0;
        for (int i = 0; i < 10; i++) {
            ms = (ms << 5) | ALPHABET.indexOf(value.charAt(i));
        }
        return Instant.ofEpochMilli(ms);
    }

    @Override
    public String toString() {
        return value;
    }
}

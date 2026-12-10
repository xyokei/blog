package app.liferecord.core;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Optional;

/**
 * Timeline 查询参数。{@code fromUpperExclusive} 为开区间上界:数据库条件为 {@code occurred_at < upper}。
 */
public record TimelineQuery(Optional<Instant> fromUpperExclusive, int limit, Optional<Cursor> cursor) {

    public static final String FROM_FIELD = "from";
    public static final String LIMIT_FIELD = "limit";

    /** 页大小默认值与上限,可由配置注入。 */
    public record Limits(int defaultLimit, int maxLimit) {
        public static final Limits DEFAULT = new Limits(20, 50);

        public Limits {
            if (defaultLimit < 1 || maxLimit < defaultLimit) {
                throw new IllegalArgumentException("require 1 <= defaultLimit <= maxLimit");
            }
        }
    }

    public static Result<TimelineQuery> parse(String from, String limit, String cursor, Limits limits) {
        Optional<Instant> upper = Optional.empty();
        if (from != null) {
            Result<OccurredAt> parsed = OccurredAt.parseInferred(from);
            if (parsed instanceof Result.Err<OccurredAt>) {
                return Result.err(FROM_FIELD, "must match YYYY, YYYY-MM or YYYY-MM-DD and be a real date");
            }
            upper = Optional.of(parsed.orElseThrow().endExclusive());
        }
        Result<Integer> size = parseLimit(limit, limits);
        if (size instanceof Result.Err<Integer>) {
            return new Result.Err<>(size.error());
        }
        Optional<Cursor> decoded = Optional.empty();
        if (cursor != null) {
            Result<Cursor> c = CursorCodec.decode(cursor);
            if (c instanceof Result.Err<Cursor>) {
                return new Result.Err<>(c.error());
            }
            decoded = Optional.of(c.orElseThrow());
        }
        return Result.ok(new TimelineQuery(upper, size.orElseThrow(), decoded));
    }

    private static Result<Integer> parseLimit(String raw, Limits limits) {
        if (raw == null) {
            return Result.ok(limits.defaultLimit());
        }
        if (!raw.matches("[0-9]+")) {
            return Result.err(LIMIT_FIELD, "must be a positive integer");
        }
        BigInteger n = new BigInteger(raw);
        if (n.signum() == 0) {
            return Result.err(LIMIT_FIELD, "must be a positive integer");
        }
        if (n.compareTo(BigInteger.valueOf(limits.maxLimit())) > 0) {
            return Result.ok(limits.maxLimit());
        }
        return Result.ok(n.intValueExact());
    }
}

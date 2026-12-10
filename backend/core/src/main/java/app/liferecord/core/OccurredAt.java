package app.liferecord.core;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 事件发生时间。按精度规范化为 UTC 零点(月取每月 1 日,年取 1 月 1 日)。
 */
public record OccurredAt(Instant instant, DatePrecision precision) {

    public static final String FIELD = "occurredAt";

    private static final Pattern YEAR = Pattern.compile("^(\\d{4})$");
    private static final Pattern MONTH = Pattern.compile("^(\\d{4})-(\\d{2})$");
    private static final Pattern DAY = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$");
    /** 数据库 DATETIME 下限为 1000 年,更早的年份没有实际意义。 */
    private static final int MIN_YEAR = 1000;

    public OccurredAt {
        Objects.requireNonNull(instant, "instant");
        Objects.requireNonNull(precision, "precision");
    }

    /** 按给定精度解析,文本格式必须与精度匹配。 */
    public static Result<OccurredAt> parse(String text, DatePrecision precision) {
        if (text == null) {
            return Result.err(FIELD, "must not be null");
        }
        Objects.requireNonNull(precision, "precision");
        Matcher m = switch (precision) {
            case DAY -> DAY.matcher(text);
            case MONTH -> MONTH.matcher(text);
            case YEAR -> YEAR.matcher(text);
        };
        if (!m.matches()) {
            return Result.err(FIELD, "must match " + pattern(precision) + " for precision " + precision.value());
        }
        return fromMatcher(m, precision);
    }

    /** 按精度名解析;精度为 null 时取默认值 day。 */
    public static Result<OccurredAt> parse(String text, String precision) {
        Result<DatePrecision> p = DatePrecision.parse(precision);
        if (p instanceof Result.Err<DatePrecision> err) {
            return new Result.Err<>(err.error());
        }
        return parse(text, p.orElseThrow());
    }

    /** 从文本格式推断精度(YYYY、YYYY-MM、YYYY-MM-DD),供 Timeline 的 from 参数使用。 */
    public static Result<OccurredAt> parseInferred(String text) {
        if (text == null) {
            return Result.err(FIELD, "must not be null");
        }
        Matcher d = DAY.matcher(text);
        if (d.matches()) {
            return fromMatcher(d, DatePrecision.DAY);
        }
        Matcher mo = MONTH.matcher(text);
        if (mo.matches()) {
            return fromMatcher(mo, DatePrecision.MONTH);
        }
        Matcher y = YEAR.matcher(text);
        if (y.matches()) {
            return fromMatcher(y, DatePrecision.YEAR);
        }
        return Result.err(FIELD, "must match YYYY, YYYY-MM or YYYY-MM-DD");
    }

    private static Result<OccurredAt> fromMatcher(Matcher m, DatePrecision precision) {
        try {
            int year = Integer.parseInt(m.group(1));
            int month = precision == DatePrecision.YEAR ? 1 : Integer.parseInt(m.group(2));
            int day = precision == DatePrecision.DAY ? Integer.parseInt(m.group(3)) : 1;
            if (year < MIN_YEAR) {
                return Result.err(FIELD, "year must be >= " + MIN_YEAR);
            }
            LocalDate date = LocalDate.of(year, month, day);
            return Result.ok(new OccurredAt(date.atStartOfDay().toInstant(ZoneOffset.UTC), precision));
        } catch (DateTimeException e) {
            return Result.err(FIELD, "is not a valid date");
        }
    }

    private static String pattern(DatePrecision precision) {
        return switch (precision) {
            case DAY -> "YYYY-MM-DD";
            case MONTH -> "YYYY-MM";
            case YEAR -> "YYYY";
        };
    }

    /** 按精度输出:YYYY、YYYY-MM 或 YYYY-MM-DD。 */
    public String format() {
        LocalDate date = instant.atOffset(ZoneOffset.UTC).toLocalDate();
        return switch (precision) {
            case DAY -> String.format("%04d-%02d-%02d", date.getYear(), date.getMonthValue(), date.getDayOfMonth());
            case MONTH -> String.format("%04d-%02d", date.getYear(), date.getMonthValue());
            case YEAR -> String.format("%04d", date.getYear());
        };
    }

    /** 该时间段的开区间上界:下一年、下个月 1 日或次日的 UTC 零点。 */
    public Instant endExclusive() {
        LocalDate date = instant.atOffset(ZoneOffset.UTC).toLocalDate();
        LocalDate next = switch (precision) {
            case DAY -> date.plusDays(1);
            case MONTH -> date.plusMonths(1);
            case YEAR -> date.plusYears(1);
        };
        return next.atStartOfDay().toInstant(ZoneOffset.UTC);
    }
}

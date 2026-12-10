package app.liferecord.core;

/** Occurred_At 的精度,仅 day、month、year。 */
public enum DatePrecision {
    DAY("day"),
    MONTH("month"),
    YEAR("year");

    public static final String FIELD = "datePrecision";
    public static final DatePrecision DEFAULT = DAY;

    private final String value;

    DatePrecision(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** 解析精度;null 取默认值 day;其他非法取值返回错误。 */
    public static Result<DatePrecision> parse(String raw) {
        if (raw == null) {
            return Result.ok(DEFAULT);
        }
        for (DatePrecision p : values()) {
            if (p.value.equals(raw)) {
                return Result.ok(p);
            }
        }
        return Result.err(FIELD, "must be one of day, month, year");
    }
}

package app.liferecord.core;

/** Entry 的发布状态。 */
public enum EntryStatus {
    DRAFT("draft"),
    PUBLISHED("published");

    public static final String FIELD = "status";
    /** 未指定状态时的默认值(Req 5.9)。 */
    public static final EntryStatus DEFAULT = DRAFT;

    private final String value;

    EntryStatus(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** 解析状态;null 取默认值 draft;非法取值返回错误。 */
    public static Result<EntryStatus> parse(String raw) {
        if (raw == null) {
            return Result.ok(DEFAULT);
        }
        for (EntryStatus s : values()) {
            if (s.value.equals(raw)) {
                return Result.ok(s);
            }
        }
        return Result.err(FIELD, "must be one of draft, published");
    }
}

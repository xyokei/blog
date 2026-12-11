package app.liferecord.common.web;

import app.liferecord.common.ValidationException;
import app.liferecord.core.Language;
import app.liferecord.core.Result;
import app.liferecord.core.TimelineQuery;

/** 请求参数的解析。非法值统一抛出 {@link ValidationException}(400)。 */
public final class Params {

    private Params() {
    }

    /** 缺省为中文(原文语言);zh、ja、en 以外的值为 400。 */
    public static Language lang(String raw) {
        if (raw == null) {
            return Language.ORIGINAL;
        }
        return Language.fromCode(raw)
                .orElseThrow(() -> new ValidationException("lang", "must be one of zh, ja, en"));
    }

    /** 解析 from、limit、cursor。出错时抛出 400,字段名为出错的参数名。 */
    public static TimelineQuery timeline(String from, String limit, String cursor, TimelineQuery.Limits limits) {
        Result<TimelineQuery> r = TimelineQuery.parse(from, limit, cursor, limits);
        if (r instanceof Result.Err<TimelineQuery> e) {
            throw new ValidationException(java.util.List.of(e.error()));
        }
        return r.orElseThrow();
    }
}

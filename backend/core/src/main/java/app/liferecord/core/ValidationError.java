package app.liferecord.core;

import java.util.Objects;

/**
 * 校验失败信息,指出出错的字段名。上层(后端/CLI)据此映射为 400 或命令行错误。
 */
public record ValidationError(String field, String message) {
    public ValidationError {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(message, "message");
    }
}

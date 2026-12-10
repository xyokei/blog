package app.liferecord.common;

import app.liferecord.core.ValidationError;
import java.util.List;

/** 请求校验失败,映射为 400。{@code errors[].field} 使用请求体中的 JSON 路径。 */
public class ValidationException extends RuntimeException {

    private final transient List<ValidationError> errors;

    public ValidationException(List<ValidationError> errors) {
        super(errors.isEmpty() ? "validation failed" : errors.get(0).field() + ": " + errors.get(0).message());
        this.errors = List.copyOf(errors);
    }

    public ValidationException(String field, String message) {
        this(List.of(new ValidationError(field, message)));
    }

    public List<ValidationError> errors() {
        return errors;
    }
}

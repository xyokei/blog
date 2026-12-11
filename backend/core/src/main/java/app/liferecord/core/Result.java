package app.liferecord.core;

import java.util.Objects;
import java.util.function.Function;

/**
 * 校验结果:成功携带值,失败携带 {@link ValidationError}。core 中的校验不抛出未检查异常。
 */
public sealed interface Result<T> {

    record Ok<T>(T value) implements Result<T> {
    }

    record Err<T>(ValidationError error) implements Result<T> {
        public Err {
            Objects.requireNonNull(error, "error");
        }
    }

    static <T> Result<T> ok(T value) {
        return new Ok<>(value);
    }

    static <T> Result<T> err(String field, String message) {
        return new Err<>(new ValidationError(field, message));
    }

    default boolean isOk() {
        return this instanceof Ok<T>;
    }

    default boolean isErr() {
        return this instanceof Err<T>;
    }

    /** 成功时返回值;失败时抛出 {@link IllegalStateException}(仅用于调用方已确认成功的场合)。 */
    default T orElseThrow() {
        return switch (this) {
            case Ok<T> ok -> ok.value();
            case Err<T> err -> throw new IllegalStateException(
                    err.error().field() + ": " + err.error().message());
        };
    }

    /** 成功时返回值;失败时返回给定的备用值。 */
    default T orElse(T fallback) {
        return switch (this) {
            case Ok<T> ok -> ok.value();
            case Err<T> err -> fallback;
        };
    }

    default ValidationError error() {
        return switch (this) {
            case Ok<T> ok -> throw new IllegalStateException("result is ok");
            case Err<T> err -> err.error();
        };
    }

    default <U> Result<U> map(Function<? super T, ? extends U> fn) {
        return switch (this) {
            case Ok<T> ok -> new Ok<>(fn.apply(ok.value()));
            case Err<T> err -> new Err<>(err.error());
        };
    }
}

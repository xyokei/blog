package app.liferecord.core;

/** 一次发布调用的结果。 */
public sealed interface PublishResult {

    /** {@code status} 如 created、replaced、unchanged,仅用于展示。 */
    record Success(String status) implements PublishResult {
    }

    record Failure(String reason) implements PublishResult {
    }
}

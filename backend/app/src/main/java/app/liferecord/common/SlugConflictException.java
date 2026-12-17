package app.liferecord.common;

/** 目标 slug 已被另一个条目使用,映射为 409。 */
public class SlugConflictException extends RuntimeException {
    public SlugConflictException() {
        super("slug is already used by another entry");
    }
}

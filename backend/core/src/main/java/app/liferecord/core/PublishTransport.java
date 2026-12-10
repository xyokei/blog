package app.liferecord.core;

/** 发布载荷的传输方式。CLI 用 HTTP 调用 PUT /api/entries/{slug},测试可用内存实现。 */
@FunctionalInterface
public interface PublishTransport {
    PublishResult put(EntryPayload payload);
}

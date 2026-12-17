package app.liferecord.core;

/**
 * 发布的传输方式。CLI 用 HTTP 调用后端,测试可用内存实现。
 * 发布状态的文章通过 {@link #put} 写入,隐藏状态的文章通过 {@link #delete} 从服务器移除。
 */
public interface PublishTransport {

    /** 创建或整体替换。 */
    PublishResult put(EntryPayload payload);

    /** 按固定 id 从服务器移除。服务器上本来就没有时也应视为成功。 */
    PublishResult delete(String entryId);
}

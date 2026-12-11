package app.liferecord.media;

import app.liferecord.core.StorageKey;
import java.net.URI;
import java.time.Duration;

/**
 * 对象存储提供者。接口只暴露读取与签名能力:没有 put、delete、list。
 * 上传与列举只在 Publish_CLI 中进行,且其凭据无 Delete 权限。
 */
public interface MediaStorage {

    /** 公开 bucket 的对象地址:Media_Domain + "/" + Storage_Key。 */
    URI publicUrl(StorageKey key);

    /** 私有 bucket 的签名链接。只在本地计算签名,不访问网络。 */
    URI signedUrl(StorageKey key, Duration ttl);
}

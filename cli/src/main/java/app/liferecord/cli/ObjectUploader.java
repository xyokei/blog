package app.liferecord.cli;

import java.nio.file.Path;

/** 把本地文件上传为对象。只有上传,没有删除或覆盖列举(CLI 的凭据也不具备 Delete 权限)。 */
interface ObjectUploader extends AutoCloseable {

    void put(String bucket, String key, Path file, String contentType, String cacheControl);

    @Override
    void close();
}

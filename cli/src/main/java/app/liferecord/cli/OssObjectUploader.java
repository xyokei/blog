package app.liferecord.cli;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.common.auth.DefaultCredentialProvider;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.PutObjectRequest;
import java.nio.file.Path;

/** 阿里云 OSS 实现。对象 key 含随机 ULID,不会覆盖已有对象。 */
final class OssObjectUploader implements ObjectUploader {

    private final OSS client;

    OssObjectUploader(String endpoint, String accessKeyId, String accessKeySecret) {
        this.client = OSSClientBuilder.create()
                .endpoint(endpoint)
                .credentialsProvider(new DefaultCredentialProvider(accessKeyId, accessKeySecret))
                .build();
    }

    @Override
    public void put(String bucket, String key, Path file, String contentType, String cacheControl) {
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentType(contentType);
        metadata.setCacheControl(cacheControl);
        client.putObject(new PutObjectRequest(bucket, key, file.toFile(), metadata));
    }

    @Override
    public void close() {
        client.shutdown();
    }
}

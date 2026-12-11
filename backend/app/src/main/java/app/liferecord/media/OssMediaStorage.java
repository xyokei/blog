package app.liferecord.media;

import app.liferecord.common.config.MediaProperties;
import app.liferecord.common.config.OssProperties;
import app.liferecord.core.MediaUrl;
import app.liferecord.core.StorageKey;
import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.HttpMethod;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.common.auth.DefaultCredentialProvider;
import com.aliyun.oss.common.comm.SignVersion;
import com.aliyun.oss.model.GeneratePresignedUrlRequest;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Duration;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 阿里云 OSS 实现。签名链接使用 V4 签名,走私有 Media_Domain(绑定到私有 bucket 的自定义域名,CNAME 模式)。
 * 生成签名链接是纯本地计算。凭据只具备私有 bucket 的 GetObject 权限。
 */
@Component
public class OssMediaStorage implements MediaStorage {

    private static final Pattern REGION = Pattern.compile("^(?:https?://)?oss-([a-z0-9-]+?)(?:-internal)?\\.aliyuncs\\.com/?$");

    private final MediaProperties media;
    private final Clock clock;
    private final String bucket;
    private final OSS client;

    public OssMediaStorage(MediaProperties media, OssProperties oss, Clock clock) {
        OssProperties.Signer signer = oss.signer();
        this.media = media;
        this.clock = clock;
        this.bucket = signer.bucket();

        ClientBuilderConfiguration conf = new ClientBuilderConfiguration();
        conf.setSignatureVersion(SignVersion.V4);
        conf.setSupportCname(true);
        this.client = OSSClientBuilder.create()
                .endpoint(media.privateDomain())
                .credentialsProvider(new DefaultCredentialProvider(signer.accessKeyId(), signer.accessKeySecret()))
                .clientConfiguration(conf)
                .region(regionOf(signer))
                .build();
    }

    /** 优先用显式配置的 region,否则从 endpoint(oss-cn-hangzhou.aliyuncs.com)推导。 */
    static String regionOf(OssProperties.Signer signer) {
        if (signer.region() != null && !signer.region().isBlank()) {
            return signer.region().trim();
        }
        Matcher m = REGION.matcher(signer.endpoint().trim());
        if (!m.matches()) {
            throw new IllegalStateException(
                    "Cannot derive the OSS region from OSS_SIGNER_ENDPOINT; set OSS_SIGNER_REGION");
        }
        return m.group(1);
    }

    @Override
    public URI publicUrl(StorageKey key) {
        return URI.create(MediaUrl.compose(media.publicDomain(), key));
    }

    @Override
    public URI signedUrl(StorageKey key, Duration ttl) {
        GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(bucket, key.value(), HttpMethod.GET);
        request.setExpiration(Date.from(clock.instant().plus(ttl)));
        try {
            return client.generatePresignedUrl(request).toURI();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("invalid signed URL", e);
        }
    }

    @PreDestroy
    void close() {
        client.shutdown();
    }
}

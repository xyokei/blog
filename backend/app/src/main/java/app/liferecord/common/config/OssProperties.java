package app.liferecord.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 仅用于给私有 bucket 的对象生成签名链接的 RAM 子账号。不具备任何写入或删除权限。 */
@ConfigurationProperties("oss")
public record OssProperties(Signer signer) {

    /**
     * @param endpoint 区域 endpoint,如 oss-cn-hangzhou.aliyuncs.com,用于推导签名所需的 region
     * @param region   可选;留空时从 endpoint 推导
     */
    public record Signer(String endpoint, String region, String accessKeyId, String accessKeySecret,
                         String bucket) {
        @Override
        public String toString() {
            return "Signer[endpoint=" + endpoint + ", accessKeyId=****, accessKeySecret=****, bucket=" + bucket + "]";
        }
    }
}

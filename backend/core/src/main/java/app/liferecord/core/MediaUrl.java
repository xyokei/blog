package app.liferecord.core;

import java.util.Objects;

/** 媒体 URL = Media_Domain + "/" + Storage_Key。更换域名只改变域名部分。 */
public final class MediaUrl {

    private MediaUrl() {
    }

    /** {@code domain} 形如 {@code https://media.example.com},不带结尾斜杠。 */
    public static String compose(String domain, StorageKey key) {
        Objects.requireNonNull(domain, "domain");
        Objects.requireNonNull(key, "key");
        return domain + "/" + key.value();
    }
}

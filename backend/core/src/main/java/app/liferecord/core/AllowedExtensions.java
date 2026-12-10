package app.liferecord.core;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** 允许上传的媒体扩展名(小写,不含点)。 */
public record AllowedExtensions(Set<String> values) {

    public static final String FIELD = "extension";
    public static final AllowedExtensions DEFAULT =
            of(Set.of("jpg", "jpeg", "png", "webp", "gif", "mp4", "mov", "webm"));

    public AllowedExtensions {
        values = Set.copyOf(values);
    }

    /** 由配置覆盖时使用;输入统一转小写并去掉前导点。 */
    public static AllowedExtensions of(Collection<String> raw) {
        return new AllowedExtensions(raw.stream().map(AllowedExtensions::normalize).collect(Collectors.toSet()));
    }

    public boolean isAllowed(String extension) {
        return extension != null && values.contains(normalize(extension));
    }

    static String normalize(String ext) {
        String e = ext.startsWith(".") ? ext.substring(1) : ext;
        return e.toLowerCase(Locale.ROOT);
    }
}

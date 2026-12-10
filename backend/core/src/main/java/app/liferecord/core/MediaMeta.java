package app.liferecord.core;

/** Frontmatter {@code media:} 区块中的一个条目。非中文版本通常只含 id 与 caption。 */
public record MediaMeta(
        String id,
        String bucket,
        String ext,
        String mime,
        String type,
        Integer width,
        Integer height,
        Long bytes,
        String originalName,
        String uploadedAt,
        String caption) {
}

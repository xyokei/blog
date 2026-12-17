package app.liferecord.core;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 批量发布:按 Slug 归并各语言文件,逐个 Entry 解析、校验并通过 {@link PublishTransport} 发送。
 * 单个 Entry 失败不会中止其余 Entry;结束时汇总全部失败。不读取本地媒体文件,也不上传任何媒体。
 */
public final class BulkPublisher {

    private BulkPublisher() {
    }

    public static BulkReport publishAll(List<SourceFile> files, PublishTransport transport) {
        return publishAll(files, transport, Set.of(), new EntryValidator());
    }

    /**
     * @param extraKnownSlugs 不在 files 中、但允许被 {@code entry:<slug>} 链接的 Slug(例如只发布单个文件时仓库中的其他 Entry)
     */
    public static BulkReport publishAll(List<SourceFile> files, PublishTransport transport,
                                        Set<String> extraKnownSlugs, EntryValidator validator) {
        List<BulkReport.PublishedEntry> published = new ArrayList<>();
        List<BulkReport.FailedFile> failures = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        Map<String, Map<Language, SourceFile>> groups = new LinkedHashMap<>();
        for (SourceFile f : files) {
            Result<MarkdownFileName> name = MarkdownFileName.parse(f.path());
            if (name instanceof Result.Err<MarkdownFileName> e) {
                skipped.add(f.path() + ": " + e.error().message());
                continue;
            }
            MarkdownFileName n = name.orElseThrow();
            Map<Language, SourceFile> group = groups.computeIfAbsent(n.baseName(), k -> new EnumMap<>(Language.class));
            SourceFile previous = group.putIfAbsent(n.language(), f);
            if (previous != null) {
                failures.add(new BulkReport.FailedFile(f.path(),
                        "duplicate of " + previous.path() + " (same slug and language)"));
            }
        }

        Set<String> knownSlugs = new HashSet<>(groups.keySet());
        knownSlugs.addAll(extraKnownSlugs);

        for (Map.Entry<String, Map<Language, SourceFile>> g : groups.entrySet()) {
            publishOne(g.getKey(), g.getValue(), transport, knownSlugs, validator, published, failures, warnings);
        }
        return new BulkReport(published, failures, skipped, warnings);
    }

    private static void publishOne(String slug, Map<Language, SourceFile> group, PublishTransport transport,
                                   Set<String> knownSlugs, EntryValidator validator,
                                   List<BulkReport.PublishedEntry> published, List<BulkReport.FailedFile> failures,
                                   List<String> warnings) {
        SourceFile anchor = group.containsKey(Language.ORIGINAL) ? group.get(Language.ORIGINAL)
                : group.values().iterator().next();

        Map<Language, EntryDocument> docs = new EnumMap<>(Language.class);
        boolean parseFailed = false;
        for (Map.Entry<Language, SourceFile> e : group.entrySet()) {
            ParseResult r = FrontmatterParser.parse(e.getValue().path(), e.getValue().content(), e.getKey());
            warnings.addAll(r.warnings());
            if (r.isOk()) {
                docs.put(e.getKey(), r.document());
            } else {
                parseFailed = true;
                for (DocumentError err : r.errors()) {
                    failures.add(new BulkReport.FailedFile(e.getValue().path(),
                            "line " + err.line() + ": " + err.field() + ": " + err.message()));
                }
            }
        }
        if (parseFailed) {
            return;
        }
        for (Language lang : Language.values()) {
            if (!group.containsKey(lang) && lang != Language.ORIGINAL) {
                warnings.add(slug + ": no " + lang.code() + " version");
            }
        }

        EntryAssembler.Assembly a = EntryAssembler.assemble(slug, docs, knownSlugs, validator);
        warnings.addAll(a.warnings());
        if (!a.isOk()) {
            for (String err : a.errors()) {
                failures.add(new BulkReport.FailedFile(anchor.path(), err));
            }
            return;
        }
        try {
            // 隐藏的文章从服务器移除(本地文件不动);发布的文章创建或整体替换
            PublishResult res = a.hidden() ? transport.delete(a.id()) : transport.put(a.payload());
            switch (res) {
                case PublishResult.Success s -> published.add(new BulkReport.PublishedEntry(slug, s.status()));
                case PublishResult.Failure f -> failures.add(new BulkReport.FailedFile(anchor.path(), f.reason()));
            }
        } catch (RuntimeException ex) {
            failures.add(new BulkReport.FailedFile(anchor.path(),
                    "publish failed: " + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage())));
        }
    }
}

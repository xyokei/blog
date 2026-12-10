package app.liferecord.core;

import java.util.List;

/**
 * 批量发布汇总。{@code skipped} 是文件名不合规而未处理的文件,不算失败。
 * 存在失败项时 {@link #exitCode()} 为非零。
 */
public record BulkReport(List<PublishedEntry> published, List<FailedFile> failures, List<String> skipped,
                         List<String> warnings) {

    public record PublishedEntry(String slug, String status) {
    }

    public record FailedFile(String file, String reason) {
    }

    public BulkReport {
        published = List.copyOf(published);
        failures = List.copyOf(failures);
        skipped = List.copyOf(skipped);
        warnings = List.copyOf(warnings);
    }

    public int exitCode() {
        return failures.isEmpty() ? 0 : 1;
    }
}

package app.liferecord.cli;

import app.liferecord.core.BulkPublisher;
import app.liferecord.core.BulkReport;
import app.liferecord.core.SourceFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * {@code lr publish <文件或目录>...}:解析、校验并发布 Markdown。目录会递归扫描 *.md。
 * 默认发布到本地;生产必须显式 --prod,并要求 LR_PUBLISH_TOKEN_PROD。
 * 不读取本地媒体文件,也不上传任何媒体。任一文件失败时退出码非零。
 */
@Command(name = "publish", mixinStandardHelpOptions = true, description = "Publish Markdown entries")
public class PublishCommand implements Callable<Integer> {

    @Parameters(arity = "1..*", paramLabel = "PATH", description = "Markdown files or directories")
    List<Path> paths;

    @Option(names = "--prod", description = "Publish to production (requires LR_API_BASE_PROD and LR_PUBLISH_TOKEN_PROD)")
    boolean prod;

    @Override
    public Integer call() {
        String suffix = prod ? "PROD" : "LOCAL";
        String base = System.getenv("LR_API_BASE_" + suffix);
        if (base == null || base.isBlank()) {
            if (prod) {
                return fail("LR_API_BASE_PROD is not set");
            }
            base = "http://localhost:8080";
        }
        String token = System.getenv("LR_PUBLISH_TOKEN_" + suffix);
        if (token == null || token.isBlank()) {
            return fail("LR_PUBLISH_TOKEN_" + suffix + " is not set");
        }

        List<SourceFile> files;
        try {
            files = collect(paths);
        } catch (UncheckedIOException e) {
            return fail("cannot read files: " + e.getCause().getMessage());
        }
        if (files.isEmpty()) {
            return fail("no Markdown files found");
        }

        System.out.println("Publishing " + files.size() + " file(s) to " + base + (prod ? " [PRODUCTION]" : ""));
        BulkReport report = BulkPublisher.publishAll(files, new HttpPublishTransport(base, token));
        print(report);
        return report.exitCode();
    }

    private static void print(BulkReport report) {
        report.published().forEach(p -> System.out.println("  " + p.status() + "  " + p.slug()));
        if (!report.warnings().isEmpty()) {
            System.out.println("\nWarnings:");
            report.warnings().forEach(w -> System.out.println("  " + w));
        }
        if (!report.skipped().isEmpty()) {
            System.out.println("\nSkipped:");
            report.skipped().forEach(s -> System.out.println("  " + s));
        }
        if (!report.failures().isEmpty()) {
            System.err.println("\nFailed:");
            report.failures().forEach(f -> System.err.println("  " + f.file() + "\n    " + f.reason()));
        }
        System.out.println("\n" + report.published().size() + " published, " + report.failures().size() + " failed");
    }

    private static List<SourceFile> collect(List<Path> inputs) {
        List<Path> found = new ArrayList<>();
        for (Path input : inputs) {
            if (Files.isDirectory(input)) {
                try (Stream<Path> walk = Files.walk(input)) {
                    walk.filter(Files::isRegularFile).filter(PublishCommand::isMarkdown).sorted().forEach(found::add);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            } else {
                found.add(input);
            }
        }
        List<SourceFile> out = new ArrayList<>();
        for (Path p : found) {
            try {
                out.add(new SourceFile(p.toString(), Files.readString(p, StandardCharsets.UTF_8)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return out;
    }

    /** README.md 等不是 Entry 的说明文件不参与发布。 */
    private static boolean isMarkdown(Path p) {
        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".md") && !name.equals("readme.md");
    }

    private static int fail(String message) {
        System.err.println("error: " + message);
        return 1;
    }
}

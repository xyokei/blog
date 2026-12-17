package app.liferecord.cli;

import app.liferecord.core.BulkPublisher;
import app.liferecord.core.BulkReport;
import app.liferecord.core.FrontmatterEdit;
import app.liferecord.core.FrontmatterParser;
import app.liferecord.core.ParseResult;
import app.liferecord.core.Ulid;
import app.liferecord.core.Language;
import app.liferecord.core.MarkdownFileName;
import app.liferecord.core.Result;
import app.liferecord.core.SourceFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * {@code lr publish <文件或目录>...}:解析、校验并发布 Markdown。目录会递归扫描 *.md。
 * 文章只有两种状态:{@code status: published} 发布到服务器;{@code status: hidden}(或不写)隐藏,
 * 会从服务器上移除,本地文件保留不动。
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
        // 按绝对路径去重,保持顺序
        Map<Path, Path> found = new LinkedHashMap<>();
        for (Path input : inputs) {
            if (Files.isDirectory(input)) {
                try (Stream<Path> walk = Files.walk(input)) {
                    walk.filter(Files::isRegularFile).filter(PublishCommand::isMarkdown).sorted()
                            .forEach(p -> found.putIfAbsent(p.toAbsolutePath().normalize(), p));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            } else {
                found.putIfAbsent(input.toAbsolutePath().normalize(), input);
                addSiblingLanguages(input, found);
            }
        }
        List<SourceFile> out = new ArrayList<>();
        for (Path p : found.values()) {
            try {
                String content = Files.readString(p, StandardCharsets.UTF_8);
                out.add(new SourceFile(p.toString(), ensureId(p, content)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return out;
    }

    /**
     * 中文版文件的 Frontmatter 没有 id 时,生成一个并写回文件。id 是这篇文章的固定标识,
     * 一旦写入就不再改变,之后改文件名(网址)也不会被当成新文章。只有文件能解析时才写回。
     */
    private static String ensureId(Path file, String content) throws IOException {
        Result<MarkdownFileName> name = MarkdownFileName.parse(file.toString());
        if (name instanceof Result.Err<MarkdownFileName> || name.orElseThrow().language() != Language.ORIGINAL) {
            return content;
        }
        ParseResult parsed = FrontmatterParser.parse(file.toString(), content);
        if (!parsed.isOk() || parsed.document().id() != null) {
            return content;
        }
        Result<String> edited = FrontmatterEdit.insertId(content, Ulid.generate(Clock.systemUTC().instant()).value());
        if (edited instanceof Result.Err<String>) {
            return content;
        }
        Files.writeString(file, edited.orElseThrow(), StandardCharsets.UTF_8);
        System.out.println("  assigned id to " + file);
        return edited.orElseThrow();
    }

    /**
     * 发布是按 slug 整体替换:请求里没有的语言版本会从数据库中移除。
     * 所以只指定了某个语言的文件时,把同目录下同一 slug 的其他语言文件也一起带上,避免误删翻译。
     */
    private static void addSiblingLanguages(Path file, Map<Path, Path> found) {
        Result<MarkdownFileName> name = MarkdownFileName.parse(file.toString());
        if (name instanceof Result.Err<MarkdownFileName>) {
            return;
        }
        String base = name.orElseThrow().baseName();
        for (Language lang : Language.values()) {
            Path sibling = file.resolveSibling(base + "." + lang.code() + ".md");
            if (Files.isRegularFile(sibling)) {
                found.putIfAbsent(sibling.toAbsolutePath().normalize(), sibling);
            }
        }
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

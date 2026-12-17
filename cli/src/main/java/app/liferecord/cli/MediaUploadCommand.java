package app.liferecord.cli;

import app.liferecord.core.AllowedExtensions;
import app.liferecord.core.MediaIdentity;
import app.liferecord.core.MediaRefRewriter;
import app.liferecord.core.MediaMeta;
import app.liferecord.core.ParseResult;
import app.liferecord.core.FrontmatterParser;
import app.liferecord.core.Result;
import app.liferecord.core.StorageKey;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * {@code lr media upload <文件.md>...}:找出 Markdown 中尚未上传的本地媒体引用,上传到对应 bucket,
 * 并把 Media_ID 与元数据写回 Markdown。
 * <ul>
 *   <li>公开媒体上传到公开 bucket,Frontmatter 含 {@code private: true} 或指定 {@code --private} 时上传到私有 bucket。</li>
 *   <li>公开图片上传前剥离元数据并复检,仍有残留则不上传该文件,Markdown 中的引用保持不变。</li>
 *   <li>公开视频在本机有 ffmpeg 时剥离元数据,没有时只警告并继续。</li>
 *   <li>单个文件失败不中止其余文件,结束时列出全部失败项并以非零退出码结束。</li>
 *   <li>凭据只读环境变量:OSS_ENDPOINT、OSS_ACCESS_KEY_ID、OSS_ACCESS_KEY_SECRET、OSS_BUCKET_PUBLIC、OSS_BUCKET_PRIVATE。</li>
 * </ul>
 */
@Command(name = "upload", mixinStandardHelpOptions = true, description = "Upload local media referenced by Markdown files")
public class MediaUploadCommand implements Callable<Integer> {

    private static final String CACHE_PUBLIC = "public, max-age=31536000, immutable";
    private static final String CACHE_PRIVATE = "private, max-age=3600";

    @Parameters(arity = "1..*", paramLabel = "FILE.md", description = "Markdown files")
    List<Path> files;

    @Option(names = "--private", description = "Upload all media of the given files to the private bucket")
    boolean forcePrivate;

    @Option(names = "--dry-run", description = "Strip, verify and probe the files, but do not upload or modify Markdown")
    boolean dryRun;

    private final Clock clock = Clock.systemUTC();
    private boolean ffmpegChecked;
    private boolean ffmpegAvailable;

    @Override
    public Integer call() {
        List<String> missing = new ArrayList<>();
        String endpoint = dryRun ? null : env("OSS_ENDPOINT", missing);
        String keyId = dryRun ? null : env("OSS_ACCESS_KEY_ID", missing);
        String secret = dryRun ? null : env("OSS_ACCESS_KEY_SECRET", missing);
        String publicBucket = dryRun ? "dry-run-public" : env("OSS_BUCKET_PUBLIC", missing);
        String privateBucket = dryRun ? "dry-run-private" : env("OSS_BUCKET_PRIVATE", missing);
        if (!missing.isEmpty()) {
            System.err.println("error: missing environment variables: " + String.join(", ", missing));
            return 1;
        }

        Path tempDir;
        try {
            tempDir = Files.createTempDirectory("lr-media-");
        } catch (IOException e) {
            System.err.println("error: cannot create a temporary directory");
            return 1;
        }

        List<String> failures = new ArrayList<>();
        int uploaded = 0;
        try (ObjectUploader uploader = dryRun ? new NoOpUploader() : new OssObjectUploader(endpoint, keyId, secret)) {
            for (Path file : files) {
                uploaded += processFile(file, uploader, tempDir, publicBucket, privateBucket, failures);
            }
        } finally {
            deleteQuietly(tempDir);
        }

        System.out.println("\n" + uploaded + " media file(s) " + (dryRun ? "checked (dry run, nothing uploaded)" : "uploaded")
                + ", " + failures.size() + " failed");
        if (!failures.isEmpty()) {
            System.err.println("\nFailed:");
            failures.forEach(f -> System.err.println("  " + f));
            return 1;
        }
        return 0;
    }

    /** @return 本文件成功上传的媒体数量 */
    private int processFile(Path md, ObjectUploader uploader, Path tempDir, String publicBucket,
                            String privateBucket, List<String> failures) {
        String content;
        try {
            content = Files.readString(md, StandardCharsets.UTF_8);
        } catch (IOException e) {
            failures.add(md + ": cannot read file");
            return 0;
        }

        ParseResult parsed = FrontmatterParser.parse(md.toString(), content);
        if (!parsed.isOk()) {
            parsed.errors().forEach(e -> failures.add(e.toString()));
            return 0;
        }
        boolean isPrivate = forcePrivate || Boolean.TRUE.equals(parsed.document().privateFlag());

        Result<List<MediaRefRewriter.LocalRef>> refs = MediaRefRewriter.localRefs(content);
        if (refs instanceof Result.Err<List<MediaRefRewriter.LocalRef>> e) {
            failures.add(md + ": " + e.error().message());
            return 0;
        }
        Set<String> targets = new LinkedHashSet<>();
        refs.orElseThrow().forEach(r -> targets.add(r.path()));
        if (targets.isEmpty()) {
            System.out.println(md + ": nothing to upload");
            return 0;
        }

        Path baseDir = md.toAbsolutePath().getParent();
        Map<String, MediaMeta> done = new LinkedHashMap<>();
        for (String target : targets) {
            try {
                done.put(target, uploadOne(baseDir, target, isPrivate, uploader, tempDir,
                        isPrivate ? privateBucket : publicBucket));
                MediaMeta m = done.get(target);
                System.out.println(md + ": " + (dryRun ? "checked " : "uploaded ") + target + " -> " + m.id()
                        + (isPrivate ? " (private)" : " (public)") + " " + m.mime()
                        + (m.width() == null ? "" : " " + m.width() + "x" + m.height()) + " " + m.bytes() + " bytes");
            } catch (Exception e) {
                // 失败的文件保持引用不变,继续处理其余文件
                failures.add(md + ": " + target + ": " + describe(e));
            }
        }
        if (done.isEmpty() || dryRun) {
            return done.size();
        }

        Result<String> rewritten = MediaRefRewriter.rewrite(content, done);
        if (rewritten instanceof Result.Err<String> e) {
            // 文件已上传但无法写回:提示用户,避免静默丢失 ID
            failures.add(md + ": uploaded " + done.size() + " file(s) but could not update the Markdown ("
                    + e.error().message() + "); media ids: "
                    + done.values().stream().map(MediaMeta::id).toList());
            return done.size();
        }
        try {
            Files.writeString(md, rewritten.orElseThrow(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            failures.add(md + ": uploaded but could not write the file; media ids: "
                    + done.values().stream().map(MediaMeta::id).toList());
        }
        return done.size();
    }

    private MediaMeta uploadOne(Path baseDir, String target, boolean isPrivate, ObjectUploader uploader,
                                Path tempDir, String bucket) throws IOException {
        Path source = resolve(baseDir, target);
        if (!Files.isRegularFile(source)) {
            throw new IllegalStateException("file not found: " + source);
        }
        String ext = extensionOf(source.getFileName().toString());
        if (!AllowedExtensions.DEFAULT.isAllowed(ext)) {
            throw new IllegalStateException("unsupported extension: " + ext);
        }
        boolean video = MediaProbe.isVideo(ext);
        String mime = MediaProbe.mimeOf(ext);

        // 公开媒体上传前剥离元数据;私有媒体不处理
        Path toUpload = source;
        if (!isPrivate) {
            if (video) {
                toUpload = stripVideo(source, ext, tempDir);
            } else {
                toUpload = MetadataStripper.strip(source, ext, tempDir);
                MetadataStripper.verifyClean(toUpload);
            }
        }

        MediaIdentity identity = MediaIdentity.generate(clock.instant());
        StorageKey key = StorageKey.of(identity.mediaId(), identity.uploadedAt(), ext).orElseThrow();
        MediaProbe.Size size = video ? new MediaProbe.Size(null, null) : MediaProbe.imageSize(toUpload);
        long bytes = Files.size(toUpload);

        uploader.put(bucket, key.value(), toUpload, mime, isPrivate ? CACHE_PRIVATE : CACHE_PUBLIC);

        return new MediaMeta(identity.mediaId().value(), isPrivate ? "private" : "public", ext, mime,
                video ? "video" : "image", size.width(), size.height(), bytes,
                source.getFileName().toString(), identity.uploadedAt().toString(), null);
    }

    /** 公开视频:本机有 ffmpeg 时无损剥离容器元数据;没有则警告并继续(不阻断)。 */
    private Path stripVideo(Path source, String ext, Path tempDir) throws IOException {
        if (!ffmpegChecked) {
            ffmpegChecked = true;
            ffmpegAvailable = run("ffmpeg", "-version") == 0;
            if (!ffmpegAvailable) {
                System.err.println("warning: ffmpeg not found; public videos are uploaded without stripping "
                        + "container metadata (it may contain location)");
            }
        }
        if (!ffmpegAvailable) {
            return source;
        }
        Path out = Files.createTempFile(tempDir, "vid-", "." + ext);
        int code = run("ffmpeg", "-nostdin", "-y", "-v", "error", "-i", source.toString(), "-map", "0",
                "-c", "copy", "-map_metadata", "-1", out.toString());
        if (code != 0) {
            throw new IllegalStateException("ffmpeg failed to strip video metadata");
        }
        return out;
    }

    private static int run(String... command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            return p.waitFor();
        } catch (IOException e) {
            return -1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }
    }

    /** Markdown 中的路径相对于该 Markdown 文件所在目录;去掉查询串和锚点,并还原 %XX 转义。 */
    private static Path resolve(Path baseDir, String target) {
        String clean = target;
        int cut = firstOf(clean, '?', '#');
        if (cut >= 0) {
            clean = clean.substring(0, cut);
        }
        clean = URLDecoder.decode(clean.replace("+", "%2B"), StandardCharsets.UTF_8);
        return baseDir.resolve(clean).normalize();
    }

    private static int firstOf(String s, char a, char b) {
        int i = s.indexOf(a);
        int j = s.indexOf(b);
        return i < 0 ? j : j < 0 ? i : Math.min(i, j);
    }

    private static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String env(String name, List<String> missing) {
        String v = System.getenv(name);
        if (v == null || v.isBlank()) {
            missing.add(name);
            return null;
        }
        return v;
    }

    /** 错误信息只含异常类型和消息,不含凭据。 */
    private static String describe(Exception e) {
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }

    private static void deleteQuietly(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // 临时目录残留不影响结果
        }
    }

    /** --dry-run 使用:什么都不上传。 */
    private static final class NoOpUploader implements ObjectUploader {
        @Override
        public void put(String bucket, String key, Path file, String contentType, String cacheControl) {
            // 干跑:不访问网络
        }

        @Override
        public void close() {
        }
    }
}

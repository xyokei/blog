package app.liferecord.cli;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Directory;
import com.drew.metadata.Metadata;
import com.drew.metadata.gif.GifHeaderDirectory;
import com.drew.metadata.jpeg.JpegDirectory;
import com.drew.metadata.png.PngDirectory;
import com.drew.metadata.webp.WebpDirectory;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/** 读取图片尺寸与 MIME 类型。视频不读取尺寸(留空)。 */
final class MediaProbe {

    record Size(Integer width, Integer height) {
    }

    private static final Map<String, String> MIME = Map.ofEntries(
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("png", "image/png"),
            Map.entry("webp", "image/webp"),
            Map.entry("gif", "image/gif"),
            Map.entry("mp4", "video/mp4"),
            Map.entry("mov", "video/quicktime"),
            Map.entry("webm", "video/webm"));

    private MediaProbe() {
    }

    static String mimeOf(String ext) {
        return MIME.get(ext);
    }

    static boolean isVideo(String ext) {
        String m = MIME.get(ext);
        return m != null && m.startsWith("video/");
    }

    static Size imageSize(Path file) throws IOException {
        Metadata metadata;
        try {
            metadata = ImageMetadataReader.readMetadata(file.toFile());
        } catch (ImageProcessingException e) {
            return new Size(null, null);
        }
        for (Directory d : metadata.getDirectories()) {
            if (d instanceof JpegDirectory) {
                return new Size(d.getInteger(JpegDirectory.TAG_IMAGE_WIDTH), d.getInteger(JpegDirectory.TAG_IMAGE_HEIGHT));
            }
            if (d instanceof PngDirectory) {
                Integer w = d.getInteger(PngDirectory.TAG_IMAGE_WIDTH);
                if (w != null) {
                    return new Size(w, d.getInteger(PngDirectory.TAG_IMAGE_HEIGHT));
                }
            }
            if (d instanceof GifHeaderDirectory) {
                return new Size(d.getInteger(GifHeaderDirectory.TAG_IMAGE_WIDTH),
                        d.getInteger(GifHeaderDirectory.TAG_IMAGE_HEIGHT));
            }
            if (d instanceof WebpDirectory) {
                return new Size(d.getInteger(WebpDirectory.TAG_IMAGE_WIDTH),
                        d.getInteger(WebpDirectory.TAG_IMAGE_HEIGHT));
            }
        }
        return new Size(null, null);
    }
}

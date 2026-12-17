package app.liferecord.cli;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Directory;
import com.drew.metadata.Metadata;
import com.drew.metadata.Tag;
import com.drew.metadata.exif.ExifIFD0Directory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * 公开图片上传前的元数据剥离与复检(GPS、拍摄设备、缩略图、XMP 等)。
 * <ul>
 *   <li>JPEG:无损地丢弃全部 APPn 与注释段(只保留 JFIF、ICC 色彩配置和 Adobe 标记),并丢弃第一个 EOI 之后的
 *       附加数据(如动态照片附带的视频)。原图有方向信息时,写入一个只含 Orientation 的最小 Exif,避免图片旋转错误。</li>
 *   <li>PNG:只保留渲染所需的块,丢弃 eXIf、文本和时间等块。</li>
 *   <li>WebP:丢弃 EXIF 与 XMP 块,并更新 VP8X 标志和 RIFF 长度。</li>
 *   <li>GIF:没有 Exif,原样使用,但仍会复检。</li>
 * </ul>
 * 处理后会重新读取元数据复检,发现 GPS 等残留时抛出异常,调用方据此拒绝上传。
 */
final class MetadataStripper {

    private static final int TAG_ORIENTATION = 0x0112;
    private static final Set<String> PNG_KEEP = Set.of("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM",
            "sRGB", "iCCP", "sBIT", "pHYs", "acTL", "fcTL", "fdAT");
    private static final Set<String> FORBIDDEN_DIRECTORIES = Set.of("GpsDirectory", "XmpDirectory",
            "ExifSubIFDDirectory", "ExifThumbnailDirectory", "ExifInteropDirectory", "IptcDirectory",
            "PhotoshopDirectory");

    private MetadataStripper() {
    }

    /** @return 可以上传的文件(位于 tempDir 中);原文件不会被修改 */
    static Path strip(Path source, String ext, Path tempDir) throws IOException {
        byte[] in = Files.readAllBytes(source);
        byte[] out = switch (ext) {
            case "jpg", "jpeg" -> stripJpeg(in, orientationOf(source));
            case "png" -> stripPng(in);
            case "webp" -> stripWebp(in);
            default -> in;
        };
        Path target = Files.createTempFile(tempDir, "img-", "." + ext);
        Files.write(target, out);
        return target;
    }

    /** 复检:发现 GPS、XMP、缩略图、厂商私有数据或 Orientation 以外的 Exif 字段时抛出异常。 */
    static void verifyClean(Path file) throws IOException {
        Metadata metadata;
        try {
            metadata = ImageMetadataReader.readMetadata(file.toFile());
        } catch (ImageProcessingException e) {
            throw new IllegalStateException("cannot re-read image metadata for verification");
        }
        for (Directory d : metadata.getDirectories()) {
            String name = d.getClass().getSimpleName();
            if (FORBIDDEN_DIRECTORIES.contains(name) || name.contains("Makernote")) {
                throw new IllegalStateException("metadata remains after stripping: " + name);
            }
            if (d instanceof ExifIFD0Directory) {
                for (Tag t : d.getTags()) {
                    if (t.getTagType() != TAG_ORIENTATION) {
                        throw new IllegalStateException("Exif data remains after stripping: " + t.getTagName());
                    }
                }
            }
        }
    }

    private static Integer orientationOf(Path source) {
        try {
            ExifIFD0Directory d = ImageMetadataReader.readMetadata(source.toFile())
                    .getFirstDirectoryOfType(ExifIFD0Directory.class);
            return d != null && d.containsTag(TAG_ORIENTATION) ? d.getInteger(TAG_ORIENTATION) : null;
        } catch (ImageProcessingException | IOException e) {
            return null;
        }
    }

    // ---- JPEG ----

    static byte[] stripJpeg(byte[] in, Integer orientation) {
        if (in.length < 4 || u8(in, 0) != 0xFF || u8(in, 1) != 0xD8) {
            throw new IllegalArgumentException("not a JPEG file");
        }
        boolean needExif = orientation != null && orientation > 1 && orientation <= 8;
        boolean exifWritten = !needExif;
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(0xFF);
        out.write(0xD8);
        int pos = 2;
        while (pos + 1 < in.length) {
            if (u8(in, pos) != 0xFF) {
                throw new IllegalArgumentException("malformed JPEG");
            }
            while (pos + 1 < in.length && u8(in, pos + 1) == 0xFF) {
                pos++; // 填充字节
            }
            int marker = u8(in, pos + 1);
            if (marker == 0xD9) { // EOI:之后的附加数据一律丢弃
                if (!exifWritten) {
                    writeMinimalExif(out, orientation);
                }
                out.write(0xFF);
                out.write(0xD9);
                return out.toByteArray();
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                out.write(in, pos, 2);
                pos += 2;
                continue;
            }
            int length = (u8(in, pos + 2) << 8) | u8(in, pos + 3);
            int end = pos + 2 + length;
            if (length < 2 || end > in.length) {
                throw new IllegalArgumentException("malformed JPEG segment");
            }
            if (!exifWritten && marker != 0xE0) {
                writeMinimalExif(out, orientation);
                exifWritten = true;
            }
            if (keepJpegSegment(marker, in, pos + 4, end)) {
                out.write(in, pos, end - pos);
            }
            pos = end;
            if (marker == 0xDA) { // 扫描数据:原样复制,直到遇到下一个真正的标记
                int i = pos;
                while (i + 1 < in.length) {
                    if (u8(in, i) == 0xFF) {
                        int n = u8(in, i + 1);
                        if (n == 0x00 || (n >= 0xD0 && n <= 0xD7)) {
                            i += 2;
                            continue;
                        }
                        if (n == 0xFF) {
                            i++;
                            continue;
                        }
                        break;
                    }
                    i++;
                }
                if (i + 1 >= in.length) {
                    i = in.length;
                }
                out.write(in, pos, i - pos);
                pos = i;
            }
        }
        return out.toByteArray();
    }

    private static boolean keepJpegSegment(int marker, byte[] in, int payloadStart, int end) {
        if (marker == 0xE0 || marker == 0xEE) { // JFIF、Adobe(影响颜色解码)
            return true;
        }
        if (marker == 0xE2) { // 只保留 ICC 色彩配置,丢弃 MPF 等
            byte[] icc = "ICC_PROFILE\0".getBytes(StandardCharsets.US_ASCII);
            if (end - payloadStart < icc.length) {
                return false;
            }
            for (int i = 0; i < icc.length; i++) {
                if (in[payloadStart + i] != icc[i]) {
                    return false;
                }
            }
            return true;
        }
        return !((marker >= 0xE1 && marker <= 0xEF) || marker == 0xFE);
    }

    /** 只含 Orientation 一项的最小 Exif APP1 段(共 36 字节)。 */
    private static void writeMinimalExif(ByteArrayOutputStream out, int orientation) {
        byte[] seg = {
                (byte) 0xFF, (byte) 0xE1, 0x00, 0x22,
                'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0x00, 0x2A, 0, 0, 0, 8,
                0x00, 0x01,
                0x01, 0x12, 0x00, 0x03, 0, 0, 0, 1, 0x00, (byte) orientation, 0, 0,
                0, 0, 0, 0};
        out.write(seg, 0, seg.length);
    }

    // ---- PNG ----

    static byte[] stripPng(byte[] in) {
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        if (in.length < 8) {
            throw new IllegalArgumentException("not a PNG file");
        }
        for (int i = 0; i < 8; i++) {
            if (in[i] != sig[i]) {
                throw new IllegalArgumentException("not a PNG file");
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(in, 0, 8);
        int pos = 8;
        while (pos + 12 <= in.length) {
            int length = ((u8(in, pos) << 24) | (u8(in, pos + 1) << 16) | (u8(in, pos + 2) << 8) | u8(in, pos + 3));
            String type = new String(in, pos + 4, 4, StandardCharsets.ISO_8859_1);
            int end = pos + 12 + length;
            if (length < 0 || end > in.length) {
                throw new IllegalArgumentException("malformed PNG chunk");
            }
            if (PNG_KEEP.contains(type)) {
                out.write(in, pos, end - pos);
            }
            pos = end;
            if ("IEND".equals(type)) {
                break; // IEND 之后的附加数据丢弃
            }
        }
        return out.toByteArray();
    }

    // ---- WebP ----

    static byte[] stripWebp(byte[] in) {
        if (in.length < 12 || !"RIFF".equals(ascii(in, 0)) || !"WEBP".equals(ascii(in, 8))) {
            throw new IllegalArgumentException("not a WebP file");
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream(in.length);
        int pos = 12;
        while (pos + 8 <= in.length) {
            String type = ascii(in, pos);
            int size = u8(in, pos + 4) | (u8(in, pos + 5) << 8) | (u8(in, pos + 6) << 16) | (u8(in, pos + 7) << 24);
            int padded = size + (size & 1);
            int end = pos + 8 + padded;
            if (size < 0 || end > in.length) {
                throw new IllegalArgumentException("malformed WebP chunk");
            }
            if (!"EXIF".equals(type) && !"XMP ".equals(type)) {
                byte[] chunk = new byte[end - pos];
                System.arraycopy(in, pos, chunk, 0, chunk.length);
                if ("VP8X".equals(type) && size >= 1) {
                    chunk[8] = (byte) (chunk[8] & ~0x08 & ~0x04); // 清除 EXIF、XMP 标志位
                }
                body.write(chunk, 0, chunk.length);
            }
            pos = end;
        }
        byte[] payload = body.toByteArray();
        int riffSize = 4 + payload.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream(payload.length + 12);
        out.write('R');
        out.write('I');
        out.write('F');
        out.write('F');
        out.write(riffSize & 0xFF);
        out.write((riffSize >> 8) & 0xFF);
        out.write((riffSize >> 16) & 0xFF);
        out.write((riffSize >> 24) & 0xFF);
        out.write('W');
        out.write('E');
        out.write('B');
        out.write('P');
        out.write(payload, 0, payload.length);
        return out.toByteArray();
    }

    private static String ascii(byte[] b, int offset) {
        return new String(b, offset, 4, StandardCharsets.US_ASCII);
    }

    private static int u8(byte[] b, int i) {
        return b[i] & 0xFF;
    }
}

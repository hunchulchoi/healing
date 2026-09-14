package com.healingmap.photo;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

// 업로드 이미지 심층 검증: 매직 바이트 + 실제 디코딩(jpeg/png) 또는 RIFF 헤더 차원 파싱(webp).
// webp는 JDK ImageIO 미지원이라 차원만 헤더에서 읽는다 — 헤더 파싱 실패 시 fail-closed.
public final class ImageInspector {

    public record ImageInfo(String mime, int width, int height) {}

    static final int MAX_DIMENSION = 10_000;
    static final long MAX_PIXELS = 25_000_000L;

    private ImageInspector() {}

    /** 허용 이미지면 ImageInfo, 아니면 null. */
    public static ImageInfo inspect(byte[] b) {
        String mime = magic(b);
        if (mime == null) return null;
        int[] dims = switch (mime) {
            case "image/jpeg", "image/png" -> decodeRaster(b);
            case "image/webp" -> sniffWebp(b);
            default -> null;
        };
        if (dims == null || !dimsOk(dims[0], dims[1])) return null;
        return new ImageInfo(mime, dims[0], dims[1]);
    }

    static String magic(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF)
            return "image/jpeg";
        if (b.length >= 4 && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47)
            return "image/png";
        if (b.length >= 12 && b[0] == 0x52 && b[1] == 0x49 && b[2] == 0x46 && b[3] == 0x46
                && b[8] == 0x57 && b[9] == 0x45 && b[10] == 0x42 && b[11] == 0x50)
            return "image/webp";
        return null;
    }

    // 헤더에서 차원을 먼저 읽어 상한 초과 시 디코딩 전에 거부 — 디코딩 폭탄의 래스터 할당 방지
    private static int[] decodeRaster(byte[] b) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(b))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if (!dimsOk(w, h)) return null;
                BufferedImage img = reader.read(0);
                return img == null ? null : new int[]{img.getWidth(), img.getHeight()};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    // RIFF 'WEBP' 이후 청크 순회 — 실제 비트스트림 청크(VP8/VP8L)에서 차원 추출.
    // VP8X 캔버스 차원도 상한 검사(렌더링 기준). 비트스트림 없는 컨테이너·애니메이션(ANMF)은 거부(fail-closed).
    private static int[] sniffWebp(byte[] b) {
        int off = 12;
        while (off + 8 <= b.length) {
            String fourcc = new String(b, off, 4, StandardCharsets.US_ASCII);
            int size = le32(b, off + 4);
            if (size < 0 || off + 8L + size > b.length) return null;
            int data = off + 8;
            switch (fourcc) {
                case "VP8 " -> { return vp8Lossy(b, data, size); }
                case "VP8L" -> { return vp8Lossless(b, data, size); }
                case "VP8X" -> {
                    // 확장 컨테이너 캔버스 상한 — 비트스트림 여부는 계속 탐색
                    if (size < 10 || !dimsOk(le24(b, data + 4) + 1, le24(b, data + 7) + 1)) return null;
                    off = data + size + (size & 1);
                }
                default -> off = data + size + (size & 1);
            }
        }
        return null;
    }

    private static int[] vp8Lossy(byte[] b, int data, int size) {
        // 프레임 태그 3B + 시작코드 9D 01 2A + 14bit 너비/높이 (byte 부호 확장 주의 — &0xFF 필수)
        if (size < 10 || (b[data + 3] & 0xFF) != 0x9D
                || (b[data + 4] & 0xFF) != 0x01 || (b[data + 5] & 0xFF) != 0x2A) return null;
        return new int[]{le16(b, data + 6) & 0x3FFF, le16(b, data + 8) & 0x3FFF};
    }

    private static int[] vp8Lossless(byte[] b, int data, int size) {
        // 서명 0x2F + packed LE 14bit (w-1),(h-1)
        if (size < 5 || b[data] != 0x2F) return null;
        int bits = le32(b, data + 1);
        return new int[]{(bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1};
    }

    private static boolean dimsOk(int w, int h) {
        return w >= 1 && h >= 1 && w <= MAX_DIMENSION && h <= MAX_DIMENSION
                && (long) w * h <= MAX_PIXELS;
    }

    private static int le16(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static int le24(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16);
    }

    private static int le32(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16) | ((b[off + 3] & 0xFF) << 24);
    }
}

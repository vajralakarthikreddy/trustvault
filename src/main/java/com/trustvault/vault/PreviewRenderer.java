package com.trustvault.vault;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.trustvault.config.VaultProperties;

/**
 * Builds VIEW previews (guarantee G3: a VIEW grant never receives the original bytes).
 * Every image is watermarked with the viewer's email and the time, so a screenshot
 * can be traced back to the account that took it.
 *
 * Defensive limits: page count, DPI, pixel budget and image dimensions are capped so a
 * hostile file cannot exhaust memory, and any rendering error becomes "preview unavailable".
 */
@Component
public class PreviewRenderer {

    private static final Logger log = LoggerFactory.getLogger(PreviewRenderer.class);

    private static final int MAX_IMAGE_SIDE = 6000;
    private static final long MAX_PAGE_PIXELS = 12_000_000L;
    private static final int MAX_TEXT_BYTES = 200 * 1024;

    private final int maxPages;
    private final int dpi;

    public PreviewRenderer(VaultProperties props) {
        this.maxPages = props.previewMaxPages() > 0 ? props.previewMaxPages() : 10;
        this.dpi = props.previewDpi() > 0 ? props.previewDpi() : 90;
    }

    public Preview render(String contentType, byte[] bytes, String watermark) {
        try {
            return switch (contentType) {
                case "application/pdf" -> renderPdf(bytes, watermark);
                case "image/png", "image/jpeg" -> renderImage(bytes, watermark);
                case "text/plain" -> renderText(bytes);
                default -> Preview.unavailable("There is no preview for this file type.");
            };
        } catch (Exception | OutOfMemoryError e) {
            log.info("Preview could not be rendered: {}", e.toString());
            return Preview.unavailable("A preview could not be generated for this file.");
        }
    }

    private Preview renderPdf(byte[] bytes, String watermark) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            int total = pdf.getNumberOfPages();
            int pages = Math.min(total, maxPages);
            PDFRenderer renderer = new PDFRenderer(pdf);
            List<String> images = new ArrayList<>();
            for (int i = 0; i < pages; i++) {
                PDRectangle box = pdf.getPage(i).getCropBox();
                long pixels = (long) (box.getWidth() / 72f * dpi) * (long) (box.getHeight() / 72f * dpi);
                if (pixels <= 0 || pixels > MAX_PAGE_PIXELS) {
                    continue;
                }
                BufferedImage page = renderer.renderImageWithDPI(i, dpi, ImageType.RGB);
                stamp(page, watermark);
                images.add(toPngDataUri(page));
            }
            if (images.isEmpty()) {
                return Preview.unavailable("This PDF has no pages that can be previewed.");
            }
            String note = total > pages ? "Showing the first " + pages + " of " + total + " pages." : null;
            return new Preview(Preview.Kind.PAGES, images, null, note);
        }
    }

    private Preview renderImage(byte[] bytes, String watermark) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                return Preview.unavailable("This image could not be read.");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return Preview.unavailable("This image could not be read.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                // Check the declared size BEFORE decoding, so a tiny file claiming
                // 100000 x 100000 pixels cannot exhaust memory (decompression bomb).
                if (width <= 0 || height <= 0 || width > MAX_IMAGE_SIDE || height > MAX_IMAGE_SIDE) {
                    return Preview.unavailable("This image is too large to preview.");
                }
                BufferedImage source = reader.read(0);
                BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = copy.createGraphics();
                try {
                    g.setColor(Color.WHITE);
                    g.fillRect(0, 0, width, height);
                    g.drawImage(source, 0, 0, null);
                } finally {
                    g.dispose();
                }
                stamp(copy, watermark);
                return new Preview(Preview.Kind.IMAGE, List.of(toPngDataUri(copy)), null, null);
            } finally {
                reader.dispose();
            }
        }
    }

    private Preview renderText(byte[] bytes) {
        int length = Math.min(bytes.length, MAX_TEXT_BYTES);
        String text = new String(bytes, 0, length, StandardCharsets.UTF_8);
        String note = bytes.length > MAX_TEXT_BYTES ? "Showing the first 200 KB." : null;
        return new Preview(Preview.Kind.TEXT, List.of(), text, note);
    }

    /** Diagonal, repeated, semi-transparent watermark plus a solid footer band. */
    static void stamp(BufferedImage image, String text) {
        int width = image.getWidth();
        int height = image.getHeight();
        int fontSize = Math.max(12, Math.min(width, height) / 28);

        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, fontSize));
            g.setColor(new Color(156, 122, 60, 60));
            g.rotate(Math.toRadians(-30), width / 2.0, height / 2.0);
            int stepX = g.getFontMetrics().stringWidth(text) + fontSize * 3;
            int stepY = fontSize * 5;
            for (int y = -height; y < height * 2; y += stepY) {
                for (int x = -width; x < width * 2; x += stepX) {
                    g.drawString(text, x, y);
                }
            }
        } finally {
            g.dispose();
        }

        Graphics2D band = image.createGraphics();
        try {
            int bandHeight = fontSize + 12;
            band.setColor(new Color(255, 255, 255, 225));
            band.fillRect(0, height - bandHeight, width, bandHeight);
            band.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            band.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(11, fontSize - 4)));
            band.setColor(new Color(27, 36, 53));
            band.drawString(text, 10, height - 8);
        } finally {
            band.dispose();
        }
    }

    private static String toPngDataUri(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }
}

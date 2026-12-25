/*
 * Copyright (c) 2026 Nidhal Ben Yarou
 * 
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * 
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 * 
 */
package dev.flowrunner.script;

import dev.flowrunner.http.FilePart;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.SneakyThrows;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Makes files to upload, always the same ones for the same seed.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class FileGenerator {

    private static final int MAX_SIDE = 4000;
    private static final int MAX_SIZE = 20_000_000;
    private static final int SHAPES = 12;

    static FilePart image(String format, int width, int height, Random random) {
        requireBetween("width", width, 1, MAX_SIDE);
        requireBetween("height", height, 1, MAX_SIDE);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(colorOf(random));
        graphics.fillRect(0, 0, width, height);
        for (int i = 0; i < SHAPES; i++) {
            graphics.setColor(colorOf(random));
            graphics.fillOval(random.nextInt(width), random.nextInt(height), 1 + width / 3, 1 + height / 3);
        }
        graphics.dispose();
        return new FilePart("generated.%s".formatted(format), "image/%s".formatted(format), encode(image, format));
    }

    /**
     * @param size exact number of bytes, or 0 to keep the text as it is
     */
    static FilePart text(String text, int size) {
        requireBetween("size", size, 0, MAX_SIZE);
        byte[] content = text.getBytes(StandardCharsets.UTF_8);
        if (size > 0) {
            String repeated = "%s ".formatted(text).replaceAll("[^\\x20-\\x7E]", "?");
            content = repeated.repeat(size / repeated.length() + 1)
                    .substring(0, size)
                    .getBytes(StandardCharsets.US_ASCII);
        }
        return new FilePart("generated.txt", "text/plain", content);
    }

    /**
     * @param size number of bytes to reach at least, or 0 for the smallest file
     */
    static FilePart pdf(String text, int size) {
        requireBetween("size", size, 0, MAX_SIZE);
        String shown = text.replaceAll("[^\\x20-\\x7E]", "?").replaceAll("([\\\\()])", "\\\\$1");
        String page = "BT /F1 14 Tf 40 750 Td (%s) Tj ET".formatted(shown);
        List<String> objects = List.of(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R "
                        + "/Resources << /Font << /F1 5 0 R >> >> >>",
                "<< /Length %d >>\nstream\n%s\nendstream".formatted(page.length(), page),
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>");
        String document = pdfOf(objects, "");
        if (document.length() < size) {
            document = pdfOf(objects, "%%%s\n".formatted("p".repeat(size - document.length())));
        }
        return new FilePart("generated.pdf", "application/pdf", document.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * The text is ASCII only, so that positions in it are positions in the file.
     */
    private static String pdfOf(List<String> objects, String padding) {
        StringBuilder document = new StringBuilder("%PDF-1.4\n").append(padding);
        List<Integer> positions = new ArrayList<>();
        for (String object : objects) {
            positions.add(document.length());
            document.append("%d 0 obj\n%s\nendobj\n".formatted(positions.size(), object));
        }
        int table = document.length();
        document.append("xref\n0 %d\n0000000000 65535 f \n".formatted(objects.size() + 1));
        positions.forEach(position -> document.append("%010d 00000 n \n".formatted(position)));
        document.append("trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n"
                .formatted(objects.size() + 1, table));
        return document.toString();
    }

    @SneakyThrows
    private static byte[] encode(BufferedImage image, String format) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, format, output)) {
            throw new IllegalArgumentException("Images can't be written as '%s'".formatted(format));
        }
        return output.toByteArray();
    }

    private static Color colorOf(Random random) {
        return new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }

    private static void requireBetween(String name, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException("%s must be between %d and %d".formatted(name, min, max));
        }
    }
}

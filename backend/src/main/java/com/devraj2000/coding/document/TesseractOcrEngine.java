package com.devraj2000.coding.document;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.stream.Stream;

/** Isolated Tesseract CLI adapter. Document content is passed via private temp files, never logged. */
@Component
public class TesseractOcrEngine implements DocumentTextExtractor.OcrEngine {
    private final boolean enabled;
    private final String executable;
    private final String language;
    private final int timeoutSeconds;

    public TesseractOcrEngine(
            @Value("${app.document-extraction.ocr.enabled:false}") boolean enabled,
            @Value("${app.document-extraction.ocr.executable:tesseract}") String executable,
            @Value("${app.document-extraction.ocr.language:eng}") String language,
            @Value("${app.document-extraction.ocr.timeout-seconds:90}") int timeoutSeconds) {
        this.enabled = enabled;
        this.executable = executable;
        this.language = language;
        this.timeoutSeconds = Math.max(5, Math.min(timeoutSeconds, 300));
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public String recognize(byte[] pngBytes) throws IOException {
        if (!enabled) throw new IllegalStateException("OCR is disabled.");
        Path directory = Files.createTempDirectory("medcode-ocr-");
        try {
            Path input = directory.resolve("page.png");
            Path outputBase = directory.resolve("result");
            Path output = directory.resolve("result.txt");
            Files.write(input, pngBytes);
            Process process;
            try {
                process = new ProcessBuilder(executable, input.toString(),
                    outputBase.toString(), "-l", language, "--psm", "3")
                    .redirectErrorStream(true)
                    .redirectOutput(directory.resolve("tesseract.log").toFile())
                    .start();
            } catch (IOException ex) {
                throw new IOException("Configured OCR engine could not be started.", ex);
            }
            try {
                if (!process.waitFor(Duration.ofSeconds(timeoutSeconds).toMillis(),
                        java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                    throw new IOException("OCR processing timed out.");
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
                throw new IOException("OCR processing was interrupted.", ex);
            }
            if (process.exitValue() != 0 || !Files.exists(output)) {
                throw new IOException("OCR processing failed. Check the OCR runtime configuration.");
            }
            String text = Files.readString(output);
            if (text.length() > 5_000_000) {
                throw new IOException("OCR output exceeds the allowed size.");
            }
            return text;
        } finally {
            try (Stream<Path> files = Files.walk(directory)) {
                files.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (IOException ignored) { }
                });
            }
        }
    }
}

package cn.jualn.miniapp.module.media.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.third.cos.service.CosService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.poi.UnsupportedFileFormatException;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class ManagedAttachmentInspector {
    public record Metadata(String contentType, long sizeBytes) {
    }

    private final CosService cos;
    private final ObjectMapper json;
    @Value("${app.media.ffprobe-path:}")
    private String ffprobePath = "";

    public Metadata inspect(String key, String kind) {
        Path file;
        try {
            file = Files.createTempFile("jualn-attachment-", ".upload");
        } catch (IOException e) {
            throw AttachmentRegistrationService.unavailable(e);
        }
        try {
            cos.downloadObject(key, file, 209715200L);
            long size = Files.size(file);
            if (size == 0) invalid();
            String type;
            if (Set.of("IMAGE", "POSTER", "QR_CODE").contains(kind)) {
                try (var input = ImageIO.createImageInputStream(file.toFile())) {
                    var readers = ImageIO.getImageReaders(input);
                    if (!readers.hasNext()) {
                        byte[] header;
                        try (var bytes = Files.newInputStream(file)) {
                            header = bytes.readNBytes(12);
                        }
                        if (header.length == 12 && new String(header, 0, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")
                                && new String(header, 8, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("WEBP"))
                            throw AttachmentRegistrationService.unavailable();
                        invalid();
                    }
                    var reader = readers.next();
                    try {
                        reader.setInput(input);
                        long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                        if (pixels <= 0 || pixels > 40_000_000L || reader.read(0) == null) invalid();
                        type = "image/" + reader.getFormatName().toLowerCase(java.util.Locale.ROOT).replace("jpg", "jpeg");
                    } finally {
                        reader.dispose();
                    }
                }
            } else if ("VIDEO".equals(kind)) {
                video(file, size);
                type = "video/mp4";
            } else if ("LINK".equals(kind)) {
                try (var input = new BufferedInputStream(Files.newInputStream(file))) {
                    type = URLConnection.guessContentTypeFromStream(input);
                    if (type == null) type = "application/octet-stream";
                }
            } else if ("PDF".equals(kind)) {
                try (var pdf = Loader.loadPDF(file.toFile())) {
                    if (pdf.getNumberOfPages() < 1) invalid();
                }
                type = "application/pdf";
            } else if ("WORD".equals(kind)) {
                try (var stream = Files.newInputStream(file); var input = FileMagic.prepareToCheckMagic(stream)) {
                    var magic = FileMagic.valueOf(input);
                    if (magic == FileMagic.OLE2) {
                        try (var doc = new HWPFDocument(input)) {
                            doc.getRange();
                        }
                        type = "application/msword";
                    } else if (magic == FileMagic.OOXML) {
                        try (var doc = new XWPFDocument(input)) {
                            doc.getBodyElements();
                        }
                        type = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
                    } else {
                        invalid();
                        return null;
                    }
                }
            } else {
                invalid();
                return null;
            }
            return new Metadata(type, size);
        } catch (IOException | UnsupportedFileFormatException e) {
            invalid();
            return null;
        } finally {
            if (file != null) try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                throw AttachmentRegistrationService.unavailable();
            }
        }
    }

    void video(Path file, long size) throws IOException {
        byte[] header = new byte[12];
        try (var input = Files.newInputStream(file)) {
            if (input.readNBytes(header, 0, 12) != 12) invalid();
        }
        String marker = new String(header, 4, 4, StandardCharsets.US_ASCII);
        String brand = new String(header, 8, 4, StandardCharsets.US_ASCII);
        if (!"ftyp".equals(marker) || !Set.of("isom", "iso2", "iso3", "iso4", "iso5", "iso6", "mp41", "mp42", "avc1", "M4V ").contains(brand))
            invalid();
        if (ffprobePath.isBlank()) return;
        if (!Path.of(ffprobePath).isAbsolute() || !Files.isRegularFile(Path.of(ffprobePath)))
            throw AttachmentRegistrationService.unavailable();
        Path output = Files.createTempFile("jualn-video-probe-", ".json");
        Process process = null;
        try {
            process = new ProcessBuilder(ffprobePath, "-v", "error", "-show_streams", "-show_format", "-of", "json", file.toString())
                    .redirectOutput(output.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!process.waitFor(30, TimeUnit.SECONDS)) throw AttachmentRegistrationService.unavailable();
            if (process.exitValue() != 0 || Files.size(output) > 1048576) invalid();
            var probe = json.readTree(output.toFile());
            var streams = probe.path("streams");
            int videoCount = 0, audioCount = 0;
            for (var stream : streams) {
                String codecType = stream.path("codec_type").asText();
                String codec = stream.path("codec_name").asText();
                if ("video".equals(codecType)) {
                    videoCount++;
                    if (!"h264".equals(codec)) invalid();
                } else if ("audio".equals(codecType)) {
                    audioCount++;
                    if (!"aac".equals(codec)) invalid();
                } else invalid();
            }
            if (videoCount != 1 || audioCount > 1) invalid();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw AttachmentRegistrationService.unavailable();
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
            Files.deleteIfExists(output);
        }
    }

    private static void invalid() {
        throw ContractProblemException.validation(new ContractProblemException.Violation("body", "#/url", "INVALID_VALUE", "Uploaded file does not match attachment kind or exceeds inspection limits"));
    }
}

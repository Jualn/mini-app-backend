package cn.jualn.miniapp.module.media.service.inspection;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import org.apache.poi.poifs.filesystem.DocumentEntry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Basic format checks on an Article snapshot. Reads container metadata only. */
public final class ArticleDocumentInspector {
    public static final long MAX_BYTES = 50L * 1024 * 1024;
    public static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final byte[] ZIP_HEADER = {'P', 'K', 3, 4};
    private static final Pattern PDF_EOF_LINE = Pattern.compile("(?:^|[\\r\\n])%%EOF[ \\t]*(?:[\\r\\n]|$)");

    private ArticleDocumentInspector() {}

    public static boolean isDocument(String kind) {
        return "PDF".equals(kind) || "WORD".equals(kind);
    }

    public static String type(String kind, String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if ("PDF".equals(kind) && lower.endsWith(".pdf")) return "application/pdf";
        if ("WORD".equals(kind) && lower.endsWith(".docx")) return DOCX;
        if ("WORD".equals(kind) && lower.endsWith(".doc")) return "application/msword";
        StrictJsonFields.invalid("#/url", "Use a .pdf file for PDF or a .doc/.docx file for Word.");
        return null;
    }

    static void verify(Path snapshot, String type) {
        boolean matches;
        try {
            matches = switch (type) {
                case "application/pdf" -> isPdf(snapshot);
                case "application/msword" -> isDoc(snapshot);
                case DOCX -> isDocx(snapshot);
                default -> false;
            };
        } catch (IOException | RuntimeException malformed) {
            matches = false;
        }
        if (!matches) StrictJsonFields.invalid("#/url", "Document format differs from the declaration or the file is incomplete");
    }

    private static boolean isPdf(Path snapshot) throws IOException {
        try (var file = new RandomAccessFile(snapshot.toFile(), "r")) {
            byte[] header = new byte[8];
            file.readFully(header);
            if (!new String(header, StandardCharsets.US_ASCII).matches("%PDF-[12]\\.[0-9]")) return false;
            byte[] tail = new byte[(int) Math.min(1024, file.length())];
            file.seek(file.length() - tail.length);
            file.readFully(tail);
            // Some generators leave data after the final EOF line. Keep the probe bounded.
            return PDF_EOF_LINE.matcher(new String(tail, StandardCharsets.US_ASCII)).find();
        }
    }

    private static boolean isDoc(Path snapshot) throws IOException {
        try (var container = new POIFSFileSystem(snapshot.toFile(), true)) {
            var root = container.getRoot();
            return root.hasEntry("WordDocument") && root.getEntry("WordDocument") instanceof DocumentEntry entry
                    && entry.getSize() > 0;
        }
    }

    private static boolean isDocx(Path snapshot) throws IOException {
        try (var input = Files.newInputStream(snapshot)) {
            if (!Arrays.equals(input.readNBytes(ZIP_HEADER.length), ZIP_HEADER)) return false;
        }
        try (var archive = new ZipFile(snapshot.toFile())) {
            return hasPart(archive, "[Content_Types].xml") && hasPart(archive, "_rels/.rels")
                    && hasPart(archive, "word/document.xml");
        }
    }

    private static boolean hasPart(ZipFile archive, String name) {
        var entry = archive.getEntry(name);
        return entry != null && !entry.isDirectory() && entry.getSize() > 0;
    }
}

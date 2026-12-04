package cn.jualn.miniapp.module.media.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.ArticleBodyCodec;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.filter.FilterFactory;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.pdfparser.PDFParser;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Bounded passive parsing of public Article documents; never fetches relationships or executes content.
 */
public final class ArticleDocumentInspector {
    private static final long PDF_STREAM_LIMIT = 40L * 1024 * 1024;
    private static final long PDF_IMAGE_TOTAL_LIMIT = 1024L * 1024 * 1024;
    private static final long PDF_IMAGE_PIXEL_LIMIT = 16_000_000;

    public static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    public static String type(String kind, String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if ("PDF".equals(kind) && lower.endsWith(".pdf")) return "application/pdf";
        if ("WORD".equals(kind) && lower.endsWith(".docx")) return DOCX;
        if ("WORD".equals(kind) && lower.endsWith(".doc")) return "application/msword";
        invalid("Use a .pdf file for PDF or a .doc/.docx file for Word.");
        return null;
    }

    public String extract(Path file, String contentType) {
        try {
            long size = Files.size(file);
            if (size == 0) invalid("The document is empty.");
            if (size > 10485760L) invalid("The document exceeds the 10 MiB file size limit.");
            String result;
            if ("application/pdf".equals(contentType)) {
                try (var input = new RandomAccessReadBufferedFile(file)) {
                    var parser = new PDFParser(input);
                    try (var pdf = parser.parse(false)) {
                        if (pdf.isEncrypted())
                            invalid("Remove PDF encryption or password protection before uploading.");
                        int pages = pdf.getNumberOfPages();
                        if (pages < 1 || pages > 1000) invalid("The PDF must contain between 1 and 1000 pages.");
                        inspectPdf(pdf.getDocumentCatalog().getCOSObject(), Collections.newSetFromMap(new IdentityHashMap<>()), 0, new PdfDecodeBudget());
                        var output = new LimitedText();
                        new PDFTextStripper().writeText(pdf, output);
                        result = output.toString();
                    }
                }
            } else if (DOCX.equals(contentType)) {
                inspectZip(file);
                try (var input = Files.newInputStream(file); var doc = new XWPFDocument(input);
                     var extractor = new XWPFWordExtractor(doc)) {
                    result = extractor.getText();
                }
            } else if ("application/msword".equals(contentType)) {
                try (var input = Files.newInputStream(file); var fs = new POIFSFileSystem(input)) {
                    inspectOle(fs.getRoot(), 0);
                    try (var doc = new HWPFDocument(fs); var extractor = new WordExtractor(doc)) {
                        result = extractor.getText();
                    }
                }
            } else {
                invalid("The declared document format must be PDF, DOC or DOCX.");
                return null;
            }
            if (result == null) invalid();
            if (result.length() > 200000)
                invalid("The document exceeds the 200,000 character extraction limit. Split the document.");
            return result.trim();
        } catch (ContractProblemException e) {
            throw e;
        } catch (InvalidPasswordException e) {
            invalid("Remove PDF encryption or password protection before uploading.");
            return null;
        } catch (IOException | RuntimeException e) {
            invalid();
            return null;
        }
    }

    private void inspectOle(DirectoryEntry directory, int depth) {
        if (depth > 32) invalid();
        for (var entry : directory) {
            String name = entry.getName().toLowerCase(Locale.ROOT);
            if (Set.of("vba", "macros", "_vba_project_cur", "encryptedpackage", "encryptioninfo").contains(name))
                invalid();
            if ("objectpool".equals(name) && (!entry.isDirectoryEntry() || ((DirectoryEntry) entry).getEntryCount() > 0))
                invalid();
            if (entry.isDirectoryEntry()) inspectOle((DirectoryEntry) entry, depth + 1);
        }
    }

    private void inspectZip(Path file) throws IOException {
        long total = 0;
        int count = 0;
        var names = new HashSet<String>();
        try (var zip = new ZipFile(file.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (++count > 2048 || !names.add(name) || name.contains("..") || name.startsWith("/") || name.contains("\\")
                        || name.contains("vbaproject") || name.contains("/embeddings/") || name.contains("activex") || name.contains("altchunk"))
                    invalid();
                try (var input = zip.getInputStream(entry)) {
                    byte[] bytes = input.readNBytes(10485761);
                    total += bytes.length;
                    if (bytes.length > 10485760 || total > 41943040) invalid();
                    var checksum = new CRC32();
                    checksum.update(bytes);
                    if (entry.getSize() != bytes.length || entry.getCrc() != checksum.getValue()) invalid();
                    if (name.endsWith(".rels") || name.endsWith(".xml")) inspectXml(bytes);
                }
            }
            if (!names.contains("word/document.xml") || !names.contains("[content_types].xml")) invalid();
        }
    }

    private void inspectXml(byte[] bytes) {
        try {
            var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
            var elements = doc.getElementsByTagName("*");
            for (int i = 0; i < elements.getLength(); i++) {
                var element = (org.w3c.dom.Element) elements.item(i);
                if ("External".equalsIgnoreCase(element.getAttribute("TargetMode")) || element.getAttribute("ContentType").toLowerCase(Locale.ROOT).contains("macroenabled") || element.getAttribute("Type").endsWith("/aFChunk"))
                    invalid();
            }
        } catch (Exception e) {
            invalid();
        }
    }

    private void inspectPdf(org.apache.pdfbox.cos.COSBase value, Set<org.apache.pdfbox.cos.COSBase> seen, int depth, PdfDecodeBudget decoded) throws IOException {
        if (value == null || !seen.add(value)) return;
        if (depth > 128 || seen.size() > 100000)
            invalid("The PDF structure exceeds the inspection limits. Re-export or split the PDF.");
        if (value instanceof org.apache.pdfbox.cos.COSObject object)
            inspectPdf(object.getObject(), seen, depth + 1, decoded);
        else if (value instanceof org.apache.pdfbox.cos.COSDictionary dictionary) {
            if (value instanceof COSStream stream) decoded.inspect(stream);
            for (var key : dictionary.keySet()) {
                if (Set.of("A", "AA", "OpenAction", "JS", "JavaScript", "EmbeddedFiles", "RichMedia", "Launch", "XFA").contains(key.getName()))
                    invalid("Remove PDF actions, interactive features or embedded files before uploading.");
                inspectPdf(dictionary.getItem(key), seen, depth + 1, decoded);
            }
        } else if (value instanceof org.apache.pdfbox.cos.COSArray array)
            for (var item : array) inspectPdf(item, seen, depth + 1, decoded);
    }

    private static final class PdfDecodeBudget {
        private long streamBytes;
        private long imageBytes;

        private void inspect(COSStream stream) throws IOException {
            if (supportsImageBudget(stream)) {
                inspectImage(stream);
                return;
            }
            try (var input = stream.createInputStream()) {
                byte[] buffer = new byte[8192];
                int length;
                while ((length = input.read(buffer)) != -1) {
                    streamBytes += length;
                    if (streamBytes > PDF_STREAM_LIMIT) {
                        invalid("PDF content exceeds the 40 MiB decoded size limit. Optimize or split the PDF.");
                    }
                }
            }
        }

        private boolean supportsImageBudget(COSStream stream) {
            if (!COSName.IMAGE.equals(stream.getCOSName(COSName.SUBTYPE))
                    || !COSName.FLATE_DECODE.equals(stream.getFilters())
                    || stream.getDictionaryObject(COSName.DECODE_PARMS) != null) {
                return false;
            }
            int width = stream.getInt(COSName.WIDTH);
            int height = stream.getInt(COSName.HEIGHT);
            return width > 0 && height > 0 && (long) width * height <= PDF_IMAGE_PIXEL_LIMIT;
        }

        private void inspectImage(COSStream stream) throws IOException {
            // Decode directly into a bounded counter. COSStream.createInputStream buffers decoded data.
            try (var input = stream.createRawInputStream()) {
                FilterFactory.INSTANCE.getFilter(COSName.FLATE_DECODE).decode(input, new OutputStream() {
                    private long bytes;

                    @Override
                    public void write(int value) {
                        count(1);
                    }

                    @Override
                    public void write(byte[] buffer, int offset, int length) {
                        count(length);
                    }

                    private void count(int length) {
                        bytes += length;
                        if (bytes > PDF_STREAM_LIMIT) {
                            invalid("A PDF image exceeds the 40 MiB decoded size limit. Reduce its resolution.");
                        }
                        imageBytes += length;
                        if (imageBytes > PDF_IMAGE_TOTAL_LIMIT) {
                            invalid("PDF images exceed the 1 GiB total decoded size limit. Optimize or split the PDF.");
                        }
                    }
                }, stream, 0);
            }
        }
    }

    private static final class LimitedText extends Writer {
        private final StringBuilder value = new StringBuilder();

        @Override
        public void write(char[] chars, int offset, int length) {
            if (value.length() + length > 200000)
                invalid("The document exceeds the 200,000 character extraction limit. Split the document.");
            value.append(chars, offset, length);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }

        @Override
        public String toString() {
            return value.toString();
        }
    }

    private static void invalid() {
        invalid("The document could not be validated. Check its format and re-export a complete, unencrypted PDF, DOC or DOCX.");
    }

    private static void invalid(String detail) {
        ArticleBodyCodec.invalid("#/url", detail);
    }
}

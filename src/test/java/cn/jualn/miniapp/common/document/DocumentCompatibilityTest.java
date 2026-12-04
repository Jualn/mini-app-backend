package cn.jualn.miniapp.common.document;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionGoTo;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DocumentCompatibilityTest {
    private static final String HTTPS = "https://example.org/competition";
    private static final String MAILTO = "mailto:contest@example.org";
    private final DocumentInspector inspector = new DocumentInspector();
    @TempDir Path directory;

    @Test
    void pdfSupportsUserInvokedLinksBookmarksAndJpegScans() throws Exception {
        var path = directory.resolve("navigation.pdf");
        try (var pdf = new PDDocument()) {
            var page = new PDPage();
            pdf.addPage(page);
            var destination = new PDPageFitDestination();
            destination.setPage(page);
            var goTo = new PDActionGoTo();
            goTo.setDestination(destination);
            var internal = new PDAnnotationLink();
            internal.setRectangle(new PDRectangle(10, 10));
            internal.setAction(goTo);
            page.getAnnotations().add(internal);
            page.getAnnotations().add(link(HTTPS));

            var outline = new PDDocumentOutline();
            pdf.getDocumentCatalog().setDocumentOutline(outline);
            var item = new PDOutlineItem();
            item.setTitle("Registration");
            var contact = new PDActionURI();
            contact.setURI(MAILTO);
            item.setAction(contact);
            outline.addLast(item);

            try (var stream = new PDPageContentStream(pdf, page)) {
                stream.drawImage(JPEGFactory.createFromImage(pdf, new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB)), 0, 0);
            }
            pdf.save(path.toFile());
        }

        var result = inspect(path, "application/pdf");
        assertEquals("", result.text());
        assertEquals(2, result.linkTargets().size());
        assertTrue(result.linkTargets().containsAll(List.of(HTTPS, MAILTO)));
    }

    @Test
    void pdfRejectsAutomaticExternalLinkAndUserInvokedUnsupportedDestination() throws Exception {
        for (boolean automatic : List.of(true, false)) {
            var path = directory.resolve("action-" + automatic + ".pdf");
            try (var pdf = new PDDocument()) {
                var page = new PDPage();
                pdf.addPage(page);
                var link = link(automatic ? HTTPS : "file:///private/report.pdf");
                if (automatic) pdf.getDocumentCatalog().setOpenAction(link.getAction());
                else page.getAnnotations().add(link);
                pdf.save(path.toFile());
            }
            assertThrows(DocumentInspector.Rejected.class, () -> inspect(path, "application/pdf"));
        }
    }

    @Test
    void pdfRejectsImageDimensionsBeforeDecoding() throws Exception {
        var path = directory.resolve("image-metadata.pdf");
        try (var pdf = new PDDocument()) {
            var page = new PDPage();
            pdf.addPage(page);
            try (var stream = new PDPageContentStream(pdf, page)) {
                var image = JPEGFactory.createFromImage(pdf, new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB));
                stream.drawImage(image, 0, 0);
                image.getCOSObject().setInt(COSName.WIDTH, 5000);
                image.getCOSObject().setInt(COSName.HEIGHT, 4000);
            }
            pdf.save(path.toFile());
        }
        assertTrue(assertThrows(DocumentInspector.Rejected.class, () -> inspect(path, "application/pdf"))
                .getMessage().contains("pixel limit"));
    }

    @Test
    void pdfRejectsTruncatedFlateInsteadOfReturningPartialText() throws Exception {
        var path = directory.resolve("truncated-flate.pdf");
        var compressed = new java.io.ByteArrayOutputStream();
        try (var encoder = new java.util.zip.DeflaterOutputStream(compressed)) {
            encoder.write("q Q".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
        try (var pdf = new PDDocument()) {
            var page = new PDPage();
            pdf.addPage(page);
            var stream = new PDStream(pdf);
            stream.getCOSObject().setItem(COSName.FILTER, COSName.FLATE_DECODE);
            byte[] bytes = compressed.toByteArray();
            try (var raw = stream.getCOSObject().createRawOutputStream()) {
                raw.write(bytes, 0, bytes.length - 2);
            }
            page.setContents(stream);
            pdf.save(path.toFile());
        }
        assertThrows(DocumentInspector.Rejected.class, () -> inspect(path, "application/pdf"));
    }

    @Test
    void docxAllowsOnlyPassiveHyperlinkRelationshipsAndPreservesText() throws Exception {
        for (String relationship : List.of("hyperlink", "image")) {
            var path = directory.resolve(relationship + ".docx");
            try (var doc = new XWPFDocument(); var out = Files.newOutputStream(path)) {
                doc.createParagraph().createHyperlinkRun(HTTPS).setText("Registration");
                doc.createTable().getRow(0).getCell(0).setText("Schedule");
                if ("image".equals(relationship)) {
                    doc.getPackagePart().addExternalRelationship(HTTPS,
                            "http://schemas.openxmlformats.org/officeDocument/2006/relationships/image");
                }
                doc.write(out);
            }
            if ("hyperlink".equals(relationship)) {
                var result = inspect(path, DocumentInspector.DOCX);
                assertTrue(result.text().contains("Registration"));
                assertTrue(result.text().contains("Schedule"));
                assertEquals(List.of(HTTPS), result.linkTargets());
            } else {
                assertThrows(DocumentInspector.Rejected.class, () -> inspect(path, DocumentInspector.DOCX));
            }
        }
    }

    @Test
    void wordFieldPolicyKeepsBookmarksAndNormalHyperlinksButRejectsExternalImport() {
        var text = new DocumentInspector.InspectionText(new DocumentInspector.Budget());
        DocumentLinks.inspectWordField(" HYPERLINK \"" + MAILTO + "\" ", text);
        DocumentLinks.inspectWordField(" HYPERLINK \\l \"schedule\" ", text);
        DocumentLinks.inspectWordField(" PAGEREF schedule ", text);
        assertEquals(List.of(MAILTO), text.result().linkTargets());
        assertThrows(DocumentInspector.Rejected.class, () -> DocumentLinks.inspectWordField(" INCLUDETEXT ", text));
    }

    private DocumentInspector.Result inspect(Path path, String type) {
        return inspector.inspect(path, type, new DocumentInspector.Budget());
    }

    private PDAnnotationLink link(String uri) {
        var action = new PDActionURI();
        action.setURI(uri);
        var link = new PDAnnotationLink();
        link.setRectangle(new PDRectangle(10, 10));
        link.setAction(action);
        return link;
    }
}

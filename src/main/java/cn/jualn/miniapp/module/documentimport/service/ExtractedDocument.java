package cn.jualn.miniapp.module.documentimport.service;

import cn.jualn.miniapp.common.document.DocParser;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;

/** The synchronous extraction result. Neither file bytes nor open parser resources cross into generation. */
public record ExtractedDocument(String text, String extractionScope) {
    public static ExtractedDocument extract(byte[] bytes, DocParser.Format format) throws IOException {
        String text;
        if (format == DocParser.Format.PDF) {
            // Import evidence follows visual position, unlike the shared parser's default stream order.
            try (var pdf = Loader.loadPDF(bytes)) {
                var stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                text = stripper.getText(pdf).trim();
            }
        } else {
            text = DocParser.extract(bytes, format);
        }
        return new ExtractedDocument(text.replace("\r\n", "\n").replace('\r', '\n'), format.extractionScope());
    }
}

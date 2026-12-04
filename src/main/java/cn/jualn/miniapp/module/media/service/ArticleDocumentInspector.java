package cn.jualn.miniapp.module.media.service;

import cn.jualn.miniapp.common.document.DocumentInspector;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.ArticleBodyCodec;
import org.springframework.http.HttpStatus;

import java.nio.file.Path;
import java.util.Locale;

/** Attachment-format declaration and HTTP problem mapping for the local media workflow. */
public final class ArticleDocumentInspector {
    public static final String DOCX = DocumentInspector.DOCX;
    private final DocumentInspector documents = new DocumentInspector();

    public static String type(String kind, String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if ("PDF".equals(kind) && lower.endsWith(".pdf")) return "application/pdf";
        if ("WORD".equals(kind) && lower.endsWith(".docx")) return DOCX;
        if ("WORD".equals(kind) && lower.endsWith(".doc")) return "application/msword";
        ArticleBodyCodec.invalid("#/url", "Use a .pdf file for PDF or a .doc/.docx file for Word.");
        return null;
    }

    public String extract(Path snapshot, String type) {
        return inspect(snapshot, type, new DocumentInspector.Budget()).text();
    }

    DocumentInspector.Result inspect(Path snapshot, String type, DocumentInspector.Budget budget) {
        try {
            return documents.inspect(snapshot, type, budget);
        } catch (DocumentInspector.Rejected failure) {
            ArticleBodyCodec.invalid("#/url", failure.getMessage());
            throw failure;
        } catch (DocumentInspector.Busy failure) {
            throw new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                    "/problems/content-safety-check-unavailable", "Document inspection is busy or exceeded its processing time.");
        }
    }
}

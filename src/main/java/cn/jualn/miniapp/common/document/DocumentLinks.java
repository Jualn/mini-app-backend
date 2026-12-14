package cn.jualn.miniapp.common.document;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static cn.jualn.miniapp.common.document.DocumentInspector.reject;

final class DocumentLinks {
    private static final Set<String> SAFE_FIELDS = Set.of("PAGE", "NUMPAGES", "SECTION", "SECTIONPAGES",
            "PAGEREF", "REF", "NOTEREF", "TOC", "TOA", "TA", "SEQ", "STYLEREF", "XE", "TC", "INDEX",
            "DATE", "TIME", "CREATEDATE", "SAVEDATE", "PRINTDATE", "TITLE", "AUTHOR", "SUBJECT",
            "FILENAME", "FILESIZE", "DOCPROPERTY", "DOCVARIABLE", "QUOTE", "SYMBOL", "LISTNUM",
            "MERGEFIELD", "IF", "COMPARE", "FORMTEXT", "FORMCHECKBOX", "FORMDROPDOWN", "=", "EQ");
    private static final Pattern FIELD = Pattern.compile("(?s)^\\s*([A-Za-z]+|=)(?:\\s+(.*))?$");
    private static final Pattern TARGET = Pattern.compile("(?s)^(?:\"([^\"\\r\\n]+)\"|([^\\s\"\\\\]+))(?:\\s+.*)?$");
    private static final Pattern LOCAL_BOOKMARK = Pattern.compile("(?is)^\\\\l\\s+(?:\"[^\"\\r\\n]+\"|[^\\s\"\\\\]+)(?:\\s+.*)?$");

    private DocumentLinks() {
    }

    static String checked(String target) {
        if (target == null || target.isBlank() || target.length() > 4096
                || target.indexOf('\\') >= 0 || target.codePoints().anyMatch(Character::isISOControl)) {
            throw reject("A document hyperlink has an invalid destination.");
        }
        try {
            var uri = URI.create(target);
            String scheme = uri.getScheme();
            if (scheme == null && target.startsWith("#") && uri.getRawFragment() != null
                    && !uri.getRawFragment().isEmpty()) return target;
            if (scheme != null) {
                switch (scheme.toLowerCase(Locale.ROOT)) {
                    case "http", "https" -> {
                        if (uri.getHost() != null && uri.getRawUserInfo() == null) return target;
                    }
                    case "mailto" -> {
                        if (!uri.getRawSchemeSpecificPart().isBlank()) return target;
                    }
                    default -> {
                    }
                }
            }
        } catch (IllegalArgumentException ignored) {
            // A malformed or unsupported URI is a document validation failure.
        }
        throw reject("Use a valid HTTP, HTTPS, MAILTO or internal bookmark hyperlink.");
    }

    static void inspectWordField(String instruction, DocumentInspector.InspectionText output) {
        var field = FIELD.matcher(instruction.trim());
        if (!field.matches()) throw reject("The Word document contains an unreadable field.");
        String kind = field.group(1).toUpperCase(Locale.ROOT);
        if (!"HYPERLINK".equals(kind)) {
            if (!SAFE_FIELDS.contains(kind)) throw reject("The Word document contains an unsupported or active field.");
            return;
        }
        String arguments = field.group(2);
        if (arguments != null && LOCAL_BOOKMARK.matcher(arguments).matches()) return;
        if (arguments != null) {
            var target = TARGET.matcher(arguments);
            if (target.matches()) {
                output.link(target.group(1) == null ? target.group(2) : target.group(1));
                return;
            }
        }
        throw reject("The Word document contains an unreadable hyperlink field.");
    }
}

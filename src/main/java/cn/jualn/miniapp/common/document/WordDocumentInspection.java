package cn.jualn.miniapp.common.document;

import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.ZipFile;

import static cn.jualn.miniapp.common.document.DocumentInspector.reject;

final class WordDocumentInspection {
    private static final int ZIP_TOTAL_LIMIT = 40 * 1024 * 1024;
    private static final String WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String WORD_STRICT = "http://purl.oclc.org/ooxml/wordprocessingml/main";
    private static final String REL = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String CONTENT_TYPES = "http://schemas.openxmlformats.org/package/2006/content-types";
    private static final String OFFICE_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/";
    private static final String OFFICE_REL_STRICT = "http://purl.oclc.org/ooxml/officeDocument/relationships/";
    private static final Set<String> BLOCKED_RELATIONS = Set.of("oleobject", "package", "afchunk", "vbaproject",
            "control", "activexcontrol", "attachedtemplate", "externaldata");
    private static final Set<String> BLOCKED_WORD_ELEMENTS = Set.of("altChunk", "object", "control", "attachedTemplate");
    private static final Set<String> WORD_TEXT = Set.of("t", "delText");
    private static final Set<String> AUX_TEXT_NS = Set.of("http://schemas.openxmlformats.org/drawingml/2006/main",
            "http://schemas.openxmlformats.org/officeDocument/2006/math", "http://purl.oclc.org/ooxml/drawingml/main",
            "http://purl.oclc.org/ooxml/officeDocument/math");

    private final DocumentInspector.InspectionText output;
    private final DocumentInspector.Budget budget;
    private boolean mainRelationship;
    private boolean mainContentType;

    WordDocumentInspection(DocumentInspector.InspectionText output, DocumentInspector.Budget budget) {
        this.output = output;
        this.budget = budget;
    }

    void inspectDocx(Path file) throws IOException {
        var names = new HashSet<String>();
        long total = 0;
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setXMLResolver((publicId, systemId, baseUri, namespace) -> {
            throw new XMLStreamException("External XML resources are prohibited");
        });
        try (var zip = new ZipFile(file.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                budget.checkTime();
                var entry = entries.nextElement();
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (!names.add(name) || names.size() > 2048 || name.startsWith("/") || name.contains("\\")
                        || Arrays.asList(name.split("/")).contains("..")) {
                    throw reject("The DOCX package contains invalid or excessive ZIP entries.");
                }
                if (name.contains("/embeddings/") || name.contains("/activex/") || name.endsWith("/vbaproject.bin"))
                    active();
                try (var input = zip.getInputStream(entry)) {
                    byte[] bytes = input.readNBytes(DocumentInspector.MAX_FILE_BYTES + 1);
                    budget.charge(bytes.length);
                    total += bytes.length;
                    if (bytes.length > DocumentInspector.MAX_FILE_BYTES || total > ZIP_TOTAL_LIMIT) {
                        throw reject("The DOCX exceeds the ZIP expansion limits.");
                    }
                    var checksum = new CRC32();
                    checksum.update(bytes);
                    if (entry.getSize() != bytes.length || entry.getCrc() != checksum.getValue()) {
                        throw reject("The DOCX package failed its ZIP integrity check.");
                    }
                    if (name.endsWith(".svg"))
                        throw reject("SVG document attachments are outside the passive image profile.");
                    if (name.endsWith(".rels") || name.endsWith(".xml")) inspectXml(factory, bytes, name);
                }
            }
        }
        if (!names.contains("word/document.xml") || !mainRelationship || !mainContentType) {
            throw reject("The DOCX does not contain a complete Word document package.");
        }
    }

    private void inspectXml(XMLInputFactory factory, byte[] bytes, String part) {
        try {
            var xml = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
            try {
                readXml(xml, part);
            } finally {
                xml.close();
            }
        } catch (XMLStreamException failure) {
            throw reject("The DOCX contains malformed XML or a prohibited external XML declaration.");
        }
    }

    private void readXml(XMLStreamReader xml, String part) throws XMLStreamException {
        var fields = new Fields();
        int depth = 0;
        int textDepth = -1;
        int instructionDepth = -1;
        boolean bodyPart = part.startsWith("word/") && !part.endsWith(".rels");
        while (xml.hasNext()) {
            budget.checkTime();
            int event = xml.next();
            if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE) active();
            if (event == XMLStreamConstants.START_ELEMENT) {
                if (++depth > 128 || xml.getAttributeCount() > 256) {
                    throw reject("The DOCX XML structure exceeds the inspection limits.");
                }
                String ns = xml.getNamespaceURI();
                String name = xml.getLocalName();
                boolean word = WORD.equals(ns) || WORD_STRICT.equals(ns);
                if (depth == 1) checkRoot(part, ns, name, word);
                if (REL.equals(ns) && "Relationship".equals(name)) inspectRelation(xml, part);
                if (CONTENT_TYPES.equals(ns)) inspectContentType(xml);
                if (word && BLOCKED_WORD_ELEMENTS.contains(name)) active();
                inspectDirectResources(xml);
                if (word && "fldSimple".equals(name)) {
                    DocumentLinks.inspectWordField(Objects.toString(xml.getAttributeValue(ns, "instr"), ""), output);
                }
                if (word && "fldChar".equals(name)) {
                    fields.marker(xml.getAttributeValue(ns, "fldCharType"));
                }
                if (word && "instrText".equals(name)) instructionDepth = depth;
                if (bodyPart && ((word && WORD_TEXT.contains(name)) || (ns != null && AUX_TEXT_NS.contains(ns) && "t".equals(name)))) {
                    textDepth = depth;
                }
                if (bodyPart && word && ("tab".equals(name) || "br".equals(name))) output.write(" ", 0, 1);
            } else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                if (instructionDepth == depth) fields.instruction(xml.getText());
                if (textDepth == depth) output.write(xml.getTextCharacters(), xml.getTextStart(), xml.getTextLength());
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if (instructionDepth == depth) instructionDepth = -1;
                if (textDepth == depth) textDepth = -1;
                if (bodyPart && "p".equals(xml.getLocalName())
                        && (WORD.equals(xml.getNamespaceURI()) || WORD_STRICT.equals(xml.getNamespaceURI())))
                    output.write("\n", 0, 1);
                depth--;
            }
        }
        fields.complete();
    }

    private void checkRoot(String part, String ns, String name, boolean word) {
        if ((part.endsWith(".rels") && (!REL.equals(ns) || !"Relationships".equals(name)))
                || ("[content_types].xml".equals(part) && (!CONTENT_TYPES.equals(ns) || !"Types".equals(name)))
                || ("word/document.xml".equals(part) && (!word || !"document".equals(name)))) {
            throw reject("The DOCX contains an invalid package part.");
        }
    }

    private void inspectDirectResources(XMLStreamReader xml) {
        for (int i = 0; i < xml.getAttributeCount(); i++) {
            String attribute = xml.getAttributeLocalName(i);
            if (!"src".equalsIgnoreCase(attribute) && !"href".equalsIgnoreCase(attribute)) continue;
            String target = xml.getAttributeValue(i).trim();
            if (target.contains(":") || target.startsWith("//") || target.contains("\\")) active();
        }
    }

    private void inspectContentType(XMLStreamReader xml) {
        String type = Objects.toString(xml.getAttributeValue(null, "ContentType"), "").toLowerCase(Locale.ROOT);
        if ("Override".equals(xml.getLocalName()) && "/word/document.xml".equals(xml.getAttributeValue(null, "PartName"))
                && type.equals("application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml")) {
            mainContentType = true;
        }
        if (type.contains("macroenabled") || type.contains("vbaproject") || type.contains("activex")
                || type.contains("oleobject") || type.contains("altchunk")) active();
    }

    private void inspectRelation(XMLStreamReader xml, String part) {
        String type = Objects.toString(xml.getAttributeValue(null, "Type"), "");
        String mode = xml.getAttributeValue(null, "TargetMode");
        String target = xml.getAttributeValue(null, "Target");
        String relationName = type.substring(type.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (BLOCKED_RELATIONS.contains(relationName)) active();
        if (target == null || target.isBlank()) throw reject("A DOCX package relationship has no target.");
        if ("_rels/.rels".equals(part)
                && (type.equals(OFFICE_REL + "officeDocument") || type.equals(OFFICE_REL_STRICT + "officeDocument"))
                && (mode == null || "Internal".equals(mode))
                && ("word/document.xml".equals(target) || "/word/document.xml".equals(target))) {
            mainRelationship = true;
        }
        if ("External".equals(mode)) {
            if (!(type.equals(OFFICE_REL + "hyperlink") || type.equals(OFFICE_REL_STRICT + "hyperlink"))) active();
            output.link(target);
        } else if ((mode != null && !"Internal".equals(mode)) || target.contains(":")
                || target.startsWith("//") || target.contains("\\")) {
            active();
        }
    }

    void inspectDoc(Path file) throws IOException {
        try (var input = Files.newInputStream(file); var fs = new POIFSFileSystem(input)) {
            inspectOle(fs.getRoot(), 0);
            try (var document = new HWPFDocument(fs); var extractor = new WordExtractor(document)) {
                String raw = document.getDocumentText();
                budget.charge((long) raw.length() * 2);
                if (raw.length() > DocumentInspector.MAX_TEXT)
                    throw reject("The DOC exceeds the text inspection limit.");
                readBinaryFields(raw);
                var story = document.getOverallRange();
                for (int i = 0; i < story.numCharacterRuns(); i++) {
                    budget.checkTime();
                    var run = story.getCharacterRun(i);
                    if (run.isOle2() || run.isObj()) active();
                }
                output.write(extractor.getText());
            }
        }
    }

    private void readBinaryFields(String raw) {
        var fields = new Fields();
        int chunkStart = 0;
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == 19 || ch == 20 || ch == 21) {
                if (fields.inInstruction()) fields.instruction(raw.substring(chunkStart, i));
                fields.marker(ch == 19 ? "begin" : ch == 20 ? "separate" : "end");
                chunkStart = i + 1;
            }
        }
        fields.complete();
    }

    private void inspectOle(DirectoryEntry directory, int depth) {
        if (depth > 32) throw reject("The DOC directory structure exceeds the inspection limit.");
        for (var entry : directory) {
            budget.checkTime();
            String name = entry.getName().toLowerCase(Locale.ROOT);
            if (Set.of("vba", "macros", "_vba_project_cur", "encryptedpackage", "encryptioninfo").contains(name))
                active();
            if ("objectpool".equals(name) && (!entry.isDirectoryEntry() || ((DirectoryEntry) entry).getEntryCount() > 0))
                active();
            if (entry.isDirectoryEntry()) inspectOle((DirectoryEntry) entry, depth + 1);
        }
    }

    private static void active() {
        throw reject("The Word document contains an unsupported active feature, external resource or embedded object.");
    }

    private final class Fields {
        private final Deque<Field> stack = new ArrayDeque<>();

        boolean inInstruction() {
            return !stack.isEmpty() && !stack.peek().result;
        }

        void instruction(String code) {
            if (!inInstruction()) throw reject("The Word document contains an unbound field instruction.");
            var field = stack.peek();
            if ((long) field.instruction.length() + code.length() > 8192) {
                throw reject("A Word field instruction exceeds the inspection limit.");
            }
            field.instruction.append(code);
        }

        void marker(String type) {
            switch (Objects.toString(type, "")) {
                case "begin" -> {
                    if (stack.size() >= 32) throw reject("Word fields exceed the nesting limit.");
                    stack.push(new Field());
                }
                case "separate", "end" -> {
                    if (stack.isEmpty()) throw reject("The Word document contains an incomplete field.");
                    var field = stack.peek();
                    if (!field.result) {
                        DocumentLinks.inspectWordField(field.instruction.toString(), output);
                        field.result = true;
                    }
                    if ("end".equals(type)) stack.pop();
                }
                default -> throw reject("The Word document contains an unsupported field marker.");
            }
        }

        void complete() {
            if (!stack.isEmpty()) throw reject("The Word document contains an incomplete field.");
        }
    }

    private static final class Field {
        private final StringBuilder instruction = new StringBuilder();
        private boolean result;
    }
}

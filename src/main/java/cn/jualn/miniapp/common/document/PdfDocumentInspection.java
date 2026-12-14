package cn.jualn.miniapp.common.document;

import org.apache.pdfbox.contentstream.PDContentStream;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.pdfparser.PDFParser;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.checkerframework.checker.nullness.qual.NonNull;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;

import static cn.jualn.miniapp.common.document.DocumentInspector.reject;

final class PdfDocumentInspection {
    private static final long STREAM_LIMIT = 40L * 1024 * 1024;
    private static final long IMAGE_TOTAL_LIMIT = 1024L * 1024 * 1024;
    private static final long PIXEL_LIMIT = 16_000_000;
    private static final Set<String> BLOCKED_KEYS = Set.of("AA", "JS", "JavaScript", "EmbeddedFiles", "EF",
            "AF", "RichMediaContent", "RichMediaSettings", "XFA", "AcroForm", "PA");
    private static final Set<String> BLOCKED_SUBTYPES = Set.of("FileAttachment", "RichMedia", "Screen",
            "Movie", "Sound", "3D", "Widget", "Projection", "PS");
    private static final Set<String> ACTION_KINDS = Set.of("GoTo", "GoToR", "GoToE", "Launch", "Thread", "URI", "Sound",
            "Movie", "Hide", "Named", "SubmitForm", "ResetForm", "ImportData", "JavaScript", "SetOCGState",
            "Rendition", "Trans", "GoTo3DView", "GoToDPart", "RichMediaExecute");
    private static final Set<String> DEST_MODES = Set.of("XYZ", "Fit", "FitH", "FitV", "FitR", "FitB", "FitBH", "FitBV");

    private final DocumentInspector.InspectionText output;
    private final DocumentInspector.Budget budget;
    private final Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<COSDictionary> outlineItems = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<COSDictionary> actions = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<COSDictionary> permittedActions = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<COSStream, Long> contentSizes = new IdentityHashMap<>();
    private long ordinaryBytes;
    private long imageBytes;

    PdfDocumentInspection(DocumentInspector.InspectionText output, DocumentInspector.Budget budget) {
        this.output = output;
        this.budget = budget;
    }

    void inspect(Path file) throws IOException {
        try (var input = new RandomAccessReadBufferedFile(file); var pdf = new PDFParser(input).parse(false)) {
            if (pdf.isEncrypted()) throw reject("Remove PDF encryption or password protection before uploading.");
            if (pdf.getNumberOfPages() < 1 || pdf.getNumberOfPages() > 1000) {
                throw reject("The PDF must contain between 1 and 1000 pages.");
            }
            var catalog = pdf.getDocumentCatalog().getCOSObject();
            if (catalog.getDictionaryObject(COSName.OUTLINES) instanceof COSDictionary root) collectOutlines(root);
            visit(catalog, 0);
            if (!permittedActions.containsAll(actions)) active();
            long pageBytes = 0;
            int contentReferences = 0;
            for (var page : pdf.getPages()) {
                var streams = page.getContentStreams();
                while (streams.hasNext()) {
                    budget.checkTime();
                    var size = contentSizes.get(streams.next().getCOSObject());
                    if (size == null || ++contentReferences > 100_000 || (pageBytes += size) > STREAM_LIMIT) {
                        throw reject("The PDF page contents exceed the combined decoded size limit.");
                    }
                }
                inspectInlineImages(page);
            }
            new PDFTextStripper().writeText(pdf, output);
        }
    }

    private void collectOutlines(COSDictionary root) {
        var todo = new ArrayDeque<COSDictionary>();
        todo.add(root);
        while (!todo.isEmpty()) {
            budget.checkTime();
            var item = todo.remove();
            if (!outlineItems.add(item)) continue;
            if (outlineItems.size() > 100_000) throw reject("The PDF exceeds the outline limit.");
            for (var key : List.of(COSName.FIRST, COSName.NEXT)) {
                if (item.getDictionaryObject(key) instanceof COSDictionary child) todo.add(child);
            }
        }
        outlineItems.remove(root);
    }

    private void visit(COSBase value, int depth) throws IOException {
        if (value == null || !seen.add(value)) return;
        budget.checkTime();
        if (depth > 128 || seen.size() > 100_000) throw reject("The PDF structure exceeds the inspection limits.");
        if (value instanceof COSObject object) {
            visit(object.getObject(), depth + 1);
        } else if (value instanceof COSDictionary dict) {
            String actionKind = dict.getNameAsString(COSName.S);
            if (COSName.getPDFName("Action").equals(dict.getCOSName(COSName.TYPE))
                    || (actionKind != null && ACTION_KINDS.contains(actionKind))) actions.add(dict);
            String subtype = dict.getNameAsString(COSName.SUBTYPE);
            if (subtype != null && BLOCKED_SUBTYPES.contains(subtype)) active();
            if (COSName.getPDFName("EmbeddedFile").equals(dict.getCOSName(COSName.TYPE))) active();
            for (var key : dict.keySet()) {
                if (BLOCKED_KEYS.contains(key.getName())) active();
                if (COSName.A.equals(key) && ("Link".equals(subtype) || outlineItems.contains(dict))) {
                    action(dict.getDictionaryObject(key), true);
                } else if (COSName.OPEN_ACTION.equals(key)) {
                    if (!COSName.CATALOG.equals(dict.getCOSName(COSName.TYPE))) active();
                    COSBase target = dict.getDictionaryObject(key);
                    if (target instanceof COSDictionary) action(target, false);
                    else destination(target);
                } else if (COSName.A.equals(key) && !"StructElem".equals(dict.getNameAsString(COSName.TYPE))) {
                    // Other owners do not get an executable action slot.
                    if (dict.getDictionaryObject(key) instanceof COSDictionary candidate
                            && (candidate.containsKey(COSName.S) || COSName.getPDFName("Action").equals(candidate.getCOSName(COSName.TYPE))))
                        active();
                }
                visit(dict.getItem(key), depth + 1);
            }
            if (dict instanceof COSStream stream) {
                inspectStream(stream);
                if ("Form".equals(subtype)) inspectInlineImages(new PDFormXObject(stream));
            }
        } else if (value instanceof COSArray array) {
            for (var item : array) visit(item, depth + 1);
        }
    }

    private void action(COSBase value, boolean userInvoked) {
        if (!(value instanceof COSDictionary action) || action instanceof COSStream
                || action.containsKey(COSName.NEXT)) {
            active();
            return;
        }
        String kind = action.getNameAsString(COSName.S, "");
        if ("GoTo".equals(kind)) {
            destination(action.getDictionaryObject(COSName.D));
        } else if (userInvoked && "URI".equals(kind)
                && !action.getBoolean(COSName.getPDFName("IsMap"), false)
                && action.getDictionaryObject(COSName.URI) instanceof COSString target
                && !target.getString().startsWith("#")) {
            output.link(target.getString());
        } else {
            active();
        }
        permittedActions.add(action);
    }

    private void destination(COSBase value) {
        if (value instanceof COSName || value instanceof COSString) return;
        if (value instanceof COSArray array && array.size() >= 2 && array.size() <= 6
                && array.getObject(0) instanceof COSDictionary page
                && COSName.PAGE.equals(page.getCOSName(COSName.TYPE))
                && array.getObject(1) instanceof COSName mode && DEST_MODES.contains(mode.getName())) {
            for (int i = 2; i < array.size(); i++) {
                COSBase coordinate = array.getObject(i);
                if (coordinate != null && !(coordinate instanceof COSNumber) && !(coordinate instanceof COSNull))
                    active();
            }
            return;
        }
        active();
    }

    private void inspectInlineImages(PDContentStream content) throws IOException {
        budget.checkTime();
        var parser = new PDFStreamParser(content);
        try {
            Object token;
            while ((token = parser.parseNextToken()) != null) {
                budget.checkTime();
                if (!(token instanceof Operator operator) || !"BI".equals(operator.getName())) continue;

                var parameters = operator.getImageParameters();
                byte[] encoded = operator.getImageData();
                if (parameters == null || encoded == null) throw reject("The PDF contains an incomplete inline image.");
                try (var stream = new COSStream()) {
                    stream.setItem(COSName.SUBTYPE, COSName.IMAGE);
                    stream.setInt(COSName.WIDTH, parameters.getInt(COSName.WIDTH, COSName.W, -1));
                    stream.setInt(COSName.HEIGHT, parameters.getInt(COSName.HEIGHT, COSName.H, -1));
                    stream.setItem(COSName.FILTER, parameters.getDictionaryObject(COSName.FILTER, COSName.F));
                    stream.setItem(COSName.DECODE_PARMS, parameters.getDictionaryObject(COSName.DECODE_PARMS, COSName.DP));
                    try (var raw = stream.createRawOutputStream()) {
                        raw.write(encoded);
                    }
                    inspectStream(stream);
                }
            }
        } finally {
            parser.close();
        }
    }

    private void inspectStream(COSStream stream) throws IOException {
        boolean image = COSName.IMAGE.equals(stream.getCOSName(COSName.SUBTYPE));
        int width = image ? stream.getInt(COSName.WIDTH) : 0;
        int height = image ? stream.getInt(COSName.HEIGHT) : 0;
        if (image && (width < 1 || height < 1 || (long) width * height > PIXEL_LIMIT)) {
            throw reject("A PDF image exceeds the image dimension or pixel limit.");
        }

        String filter = filter(stream);
        try (var raw = stream.createRawInputStream()) {
            var counter = new DecodeCounter(image);
            switch (filter) {
                case "" -> raw.transferTo(counter);
                case "FlateDecode", "Fl" -> inspectFlate(stream, raw, width, height, counter);
                case "DCTDecode", "DCT" -> {
                    if (!image) throw unsupportedEncoding();
                    inspectJpeg(raw, width, height);
                }
                default -> throw unsupportedEncoding();
            }
            if (!image) contentSizes.put(stream, counter.streamBytes);
        }
    }

    private String filter(COSStream stream) {
        if (stream.containsKey(COSName.F)) throw unsupportedEncoding();
        COSBase raw = stream.getFilters();
        if (raw == null) return "";
        if (raw instanceof COSName name) return name.getName();
        if (raw instanceof COSArray array && array.size() == 1 && array.get(0) instanceof COSName name) {
            return name.getName();
        }
        throw unsupportedEncoding();
    }

    private void inspectFlate(COSStream stream, InputStream raw, int width, int height, DecodeCounter counter)
            throws IOException {
        COSBase decoder = stream.getDictionaryObject(COSName.DP, COSName.DECODE_PARMS);
        if (stream.getFilters() instanceof COSArray && decoder instanceof COSArray array && array.size() == 1) {
            decoder = array.getObject(0);
        }
        long expected = -1;
        if (decoder instanceof COSDictionary params) {
            int predictor = params.getInt(COSName.PREDICTOR, 1);
            if (predictor != 1) {
                int columns = params.getInt(COSName.COLUMNS, 1);
                int colors = params.getInt(COSName.COLORS, 1);
                int bits = params.getInt(COSName.BITS_PER_COMPONENT, 8);
                if (height == 0 || columns != width || colors < 1 || colors > 4
                        || !Set.of(1, 2, 4, 8, 16).contains(bits)
                        || !(predictor == 2 || (predictor >= 10 && predictor <= 15))) {
                    throw reject("PDF image predictor parameters exceed the supported bounds.");
                }
                expected = (((long) columns * colors * bits + 7) / 8 + (predictor >= 10 ? 1 : 0)) * height;
            }
        } else if (decoder != null && !(decoder instanceof COSNull)) {
            throw reject("The PDF contains unsupported filter parameters.");
        }
        try (var inflater = new InflaterInputStream(raw)) {
            inflater.transferTo(counter);
            if (expected >= 0 && counter.streamBytes != expected) {
                throw reject("A PDF image has incomplete or inconsistent predictor data.");
            }
        }
    }

    private void inspectJpeg(InputStream input, int width, int height) throws IOException {
        try (var source = new MemoryCacheImageInputStream(input)) {
            var readers = ImageIO.getImageReaders(source);
            if (!readers.hasNext()) throw reject("The PDF contains an unreadable JPEG image.");
            var reader = readers.next();
            try {
                if (!"JPEG".equalsIgnoreCase(reader.getFormatName())) throw unsupportedEncoding();
                reader.setInput(source, true, true);
                reader.addIIOReadWarningListener((ignored, warning) -> {
                    throw reject("The PDF contains an incomplete or malformed JPEG image.");
                });
                if (reader.getWidth(0) != width || reader.getHeight(0) != height) {
                    throw reject("A PDF JPEG image does not match its declared dimensions.");
                }
                // Reserve the largest supported JPEG raster before allocating it.
                var counter = new DecodeCounter(true);
                counter.count((long) width * height * 4);
                reader.readRaster(0, null);
            } finally {
                reader.dispose();
            }
        }
    }

    private static void active() {
        throw reject("Remove unsupported PDF actions, active features or embedded files.");
    }

    private static DocumentInspector.Rejected unsupportedEncoding() {
        return reject("The PDF uses an image or stream encoding that cannot be inspected within the resource limits.");
    }

    private final class DecodeCounter extends OutputStream {
        private final boolean image;
        private long streamBytes;

        DecodeCounter(boolean image) {
            this.image = image;
        }

        @Override
        public void write(int value) {
            count(1);
        }

        @Override
        public void write(byte @NonNull [] buffer, int offset, int length) {
            count(length);
        }

        void count(long length) {
            budget.charge(length);
            streamBytes += length;
            if (image) {
                if (streamBytes > STREAM_LIMIT) throw reject("A PDF image exceeds the 40 MiB decoded size limit.");
                imageBytes += length;
                if (imageBytes > IMAGE_TOTAL_LIMIT)
                    throw reject("PDF images exceed the 1 GiB total decoded size limit.");
            } else {
                ordinaryBytes += length;
                if (ordinaryBytes > STREAM_LIMIT) throw reject("PDF content exceeds the 40 MiB decoded size limit.");
            }
        }
    }
}

package cn.jualn.miniapp.common.document;

import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.checkerframework.checker.nullness.qual.NonNull;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.Semaphore;

/**
 * Passive inspection of a local, immutable document snapshot. No business permissions or network access.
 */
public final class DocumentInspector {
    public static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    static final int MAX_TEXT = 200_000;
    private static final Semaphore PARSERS = new Semaphore(2);

    public record Result(String text, List<String> linkTargets) {
        public Result {
            linkTargets = List.copyOf(linkTargets);
        }
    }

    public static final class Rejected extends RuntimeException {
        Rejected(String detail) {
            super(detail);
        }
    }

    public static final class Busy extends RuntimeException {
    }

    /**
     * Share across documents in one publication to bound total work without an unbounded wait.
     */
    public static final class Budget {
        private final long started = System.nanoTime();
        private long remainingDecodedBytes = 2L * 1024 * 1024 * 1024;

        void checkTime() {
            if (Thread.currentThread().isInterrupted()
                    || System.nanoTime() - started >= Duration.ofSeconds(20).toNanos()) {
                throw new Busy();
            }
        }

        void charge(long bytes) {
            checkTime();
            remainingDecodedBytes -= bytes;
            if (remainingDecodedBytes < 0) {
                throw reject("Documents exceed the combined decoded size limit.");
            }
        }
    }

    public Result inspect(Path file, String type, Budget budget) {
        budget.checkTime();
        if (!PARSERS.tryAcquire()) throw new Busy();
        try {
            long size = Files.size(file);
            if (size == 0) throw reject("The document is empty.");
            if (size > MAX_FILE_BYTES) throw reject("The document exceeds the 10 MiB file size limit.");

            var output = new InspectionText(budget);
            switch (type == null ? "" : type) {
                case "application/pdf" -> new PdfDocumentInspection(output, budget).inspect(file);
                case DOCX -> new WordDocumentInspection(output, budget).inspectDocx(file);
                case "application/msword" -> new WordDocumentInspection(output, budget).inspectDoc(file);
                default -> throw reject("The declared document format must be PDF, DOC or DOCX.");
            }
            budget.checkTime();
            return output.result();
        } catch (Rejected | Busy failure) {
            throw failure;
        } catch (InvalidPasswordException failure) {
            throw reject("Remove PDF encryption or password protection before uploading.");
        } catch (IOException | RuntimeException failure) {
            throw reject("The document could not be validated. Check its format and re-export a complete, unencrypted PDF, DOC or DOCX.");
        } finally {
            PARSERS.release();
        }
    }

    static Rejected reject(String detail) {
        return new Rejected(detail);
    }

    static final class InspectionText extends Writer {
        private final Budget budget;
        private final StringBuilder text = new StringBuilder();
        private final LinkedHashSet<String> links = new LinkedHashSet<>();
        private int linkLength;

        InspectionText(Budget budget) {
            this.budget = budget;
        }

        @Override
        public void write(char @NonNull [] chars, int offset, int length) {
            checkLength(length);
            text.append(chars, offset, length);
        }

        @Override
        public void write(@NonNull String value, int offset, int length) {
            checkLength(length);
            text.append(value, offset, offset + length);
        }

        void link(String target) {
            String checked = DocumentLinks.checked(target);
            if (!checked.startsWith("#") && links.add(checked)) {
                checkLength(checked.length() + 1);
                linkLength += checked.length() + 1;
            }
        }

        private void checkLength(int additional) {
            budget.checkTime();
            if ((long) text.length() + linkLength + additional > MAX_TEXT) {
                throw reject("The document exceeds the 200,000 character extraction limit. Split the document.");
            }
        }

        Result result() {
            return new Result(text.toString().trim(), List.copyOf(links));
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }
}

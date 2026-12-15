package cn.jualn.miniapp.module.documentimport.web;

import cn.jualn.miniapp.module.documentimport.DocumentImportProperties;
import cn.jualn.miniapp.module.documentimport.model.DocumentImportTarget;
import cn.jualn.miniapp.module.documentimport.service.DocumentImportService;
import cn.jualn.miniapp.module.documentimport.service.DocumentImportSuggestionValidator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** The SSE connection owns the execution lifetime, event numbering and public wire representation. */
@Component
public class DocumentImportStream {
    private final DocumentImportService service;
    private final DocumentImportFileReader fileReader;
    private final ObjectMapper objectMapper;
    private final DocumentImportEmitterFactory emitterFactory;
    private final AsyncTaskExecutor executor;
    private final long streamTimeoutMillis;

    public DocumentImportStream(DocumentImportService service, DocumentImportFileReader fileReader,
                                @Qualifier("objectMapper") ObjectMapper objectMapper,
                                DocumentImportEmitterFactory emitterFactory,
                                @Qualifier("aiTaskExecutor") AsyncTaskExecutor executor,
                                DocumentImportProperties properties) {
        this.service = service;
        this.fileReader = fileReader;
        this.objectMapper = objectMapper;
        this.emitterFactory = emitterFactory;
        this.executor = executor;
        this.streamTimeoutMillis = properties.getStreamTimeout().toMillis();
    }

    public SseEmitter importDocument(MultipartFile file, DocumentImportTarget target, String baseRevision) {
        var attempt = service.prepare(target, file == null ? null : file.getOriginalFilename(), () -> fileReader.read(file));
        Session session = new Session(attempt, baseRevision, emitterFactory.create(streamTimeoutMillis));
        session.emitter.onTimeout(() -> {
            session.failed("TIMEOUT", "GENERATION", true, "建议生成超时，可重新上传开始新尝试。");
            session.cancel();
        });
        session.emitter.onCompletion(session::cancel);
        session.emitter.onError(error -> session.cancel());
        Future<?> future = executor.submit(() -> attempt.generate(session));
        session.future.set(future);
        if (session.cancelled.get()) future.cancel(true);
        return session.emitter;
    }

    private record Frame(String importId, String targetType, String baseRevision, int sequence, String type,
                         @JsonUnwrapped Payload payload) {}
    private sealed interface Payload permits Started, Suggestion, Warning, Completed, Failed {}
    private record Started(String extractionScope) implements Payload {}
    private record Source(List<String> excerpts) {}
    private record Field(String target, JsonNode value) {}
    private record Suggestion(String suggestionId, Source source, Field suggestion) implements Payload {}
    private record Warning(String code, @JsonInclude(JsonInclude.Include.NON_NULL) String target,
                           String message) implements Payload {}
    private record Completed(int suggestionCount, int warningCount) implements Payload {}
    private record Failed(String code, String stage, boolean retryable, String message) implements Payload {}

    private final class Session implements DocumentImportService.Progress {
        private final long startedNanos = System.nanoTime();
        private final DocumentImportService.Attempt attempt;
        private final String baseRevision;
        private final SseEmitter emitter;
        private final AtomicInteger sequence = new AtomicInteger();
        private final AtomicInteger suggestionCount = new AtomicInteger();
        private final AtomicInteger warningCount = new AtomicInteger();
        private final AtomicBoolean terminal = new AtomicBoolean();
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final AtomicReference<Future<?>> future = new AtomicReference<>();

        private Session(DocumentImportService.Attempt attempt, String baseRevision, SseEmitter emitter) {
            this.attempt = attempt;
            this.baseRevision = baseRevision;
            this.emitter = emitter;
        }

        @Override public long startedNanos() { return startedNanos; }

        @Override public boolean stopped() {
            return terminal.get() || cancelled.get() || Thread.currentThread().isInterrupted();
        }

        @Override public void started(String extractionScope) {
            send("started", new Started(extractionScope));
        }

        @Override public void suggestion(DocumentImportSuggestionValidator.Candidate candidate) {
            send("suggestion", new Suggestion("s" + (suggestionCount.get() + 1),
                    new Source(candidate.excerpts()), new Field(candidate.target(), candidate.value())));
            suggestionCount.incrementAndGet();
        }

        @Override public void warning(String code, String targetPointer, String message) {
            send("warning", new Warning(code, targetPointer, message));
            warningCount.incrementAndGet();
        }

        @Override public void completed() {
            if (!terminal.compareAndSet(false, true)) return;
            emit("completed", sequence.incrementAndGet(), new Completed(suggestionCount.get(), warningCount.get()), true);
        }

        @Override public void failed(String code, String stage, boolean retryable, String message) {
            if (!terminal.compareAndSet(false, true)) return;
            emit("failed", sequence.incrementAndGet(), new Failed(code, stage, retryable, message), true);
        }

        private void send(String type, Payload payload) {
            if (stopped()) return;
            attempt.requireEdit();
            emit(type, sequence.incrementAndGet(), payload, false);
        }

        private synchronized void emit(String type, int eventSequence, Payload payload, boolean finish) {
            if (cancelled.get()) return;
            var event = new Frame(attempt.importId(), attempt.target().name(), baseRevision, eventSequence, type, payload);
            try {
                emitter.send(SseEmitter.event()
                        .id(attempt.importId() + ":" + eventSequence)
                        .name(type)
                        .data(objectMapper.valueToTree(event), MediaType.APPLICATION_JSON));
                if (finish) emitter.complete();
            } catch (IOException exception) {
                cancelled.set(true);
                Future<?> task = future.get();
                if (task != null) task.cancel(true);
            }
        }

        private void cancel() {
            cancelled.set(true);
            Future<?> task = future.get();
            if (task != null && !task.isDone()) task.cancel(true);
        }
    }
}

package cn.jualn.miniapp.module.learningtask.service.receipt;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.learningtask.entity.LearningPreview;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.PreviewMember;
import cn.jualn.miniapp.module.learningtask.model.SubmissionContext;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

/** Preserve microseconds in durable replay snapshots; accept the previous global second-only format. */
@Service
public final class LearningTaskStorageJson {
    private final ObjectMapper json;

    public LearningTaskStorageJson(ObjectMapper applicationMapper) {
        this.json = copyOf(applicationMapper);
    }

    public static ObjectMapper copyOf(ObjectMapper applicationMapper) {
        var module = new SimpleModule("learning-task-storage-time");
        module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(DateTimeFormatter.ISO_LOCAL_DATE_TIME) {
            @Override public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws IOException {
                if (parser.hasToken(com.fasterxml.jackson.core.JsonToken.VALUE_STRING)) {
                    String value = parser.getText();
                    try {
                        return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                    } catch (DateTimeParseException previousFormat) {
                        return LocalDateTime.parse(value, PlatformTime.FORMAT_LEGACY);
                    }
                }
                return super.deserialize(parser, context);
            }
        });
        return applicationMapper.copy().registerModule(module)
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private static final TypeReference<List<Long>> IDS =
            new TypeReference<>() {
            };

    public List<PreviewMember> decodeMembers(LearningPreview preview) {
        try {
            return json.readValue(preview.getRecipients(), new TypeReference<List<PreviewMember>>() {
            });
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw unavailable(Dependency.PERSON_RESOLVER);
        }
    }

    public CreditSelection credit(LearningTask task) {
        return read(task.getCreditSelection(), CreditSelection.class);
    }

    public String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("LearningTask serialization failed", e);
        }
    }

    public <T> T read(String value, Class<T> type) {
        if (value == null) {
            return null;
        }
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored LearningTask data", e);
        }
    }

    public TaskDetail readTaskReceipt(String value) {
        return read(value, TaskReceiptPayload.class).task();
    }

    public SubmissionContext readSubmissionReceipt(String value) {
        return read(value, TaskReceiptPayload.class).submissionView();
    }

    public String writeTaskReceipt(TaskDetail task) {
        return write(TaskReceiptPayload.task(task, null));
    }

    /** Decode the untyped optional details section of a legacy receipt with its storage mapper. */
    public <T> T convert(Object value, TypeReference<T> type) {
        return json.convertValue(value, type);
    }

    public List<Long> ids(String value) {
        try {
            return json.readValue(value, IDS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored LearningTask IDs", e);
        }
    }
}

package cn.jualn.miniapp.module.content.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Fixed QA relation in historical review evidence and its current readable context. */
public final class AdminQaProjection {
    private AdminQaProjection() {}

    public record Relation(Long question, Long answerRoot, Long replyTo, String questionVersion) {
        public Relation(Long question, Long answerRoot, Long replyTo) {
            this(question, answerRoot, replyTo, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Node(String availability, String id, String type, String contentPreview) {
        public static Node unavailable() {
            return new Node("UNAVAILABLE", null, null, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record QaContext(Node question, Node answerRoot, Node replyTo,
                            String evaluatedAt, String questionVersion) {
        public QaContext(Node question, Node answerRoot, Node replyTo, String evaluatedAt) {
            this(question, answerRoot, replyTo, evaluatedAt, null);
        }
    }
}

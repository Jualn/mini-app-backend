package cn.jualn.miniapp.module.learningtask.model;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssignmentSubject(String type, String personId, String userId) {
    public String key() {
        return type + ":" + ("PERSON".equals(type) ? personId : userId);
    }

    public static AssignmentSubject person(String id) {
        return new AssignmentSubject("PERSON", id, null);
    }

    public static AssignmentSubject account(long id) {
        return new AssignmentSubject("ACCOUNT", null, Long.toString(id));
    }
}

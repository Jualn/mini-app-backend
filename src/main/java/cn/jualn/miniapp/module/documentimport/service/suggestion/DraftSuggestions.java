package cn.jualn.miniapp.module.documentimport.service.suggestion;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/** Reviewed draft fields and their evidence. The value shape depends on the target JSON Pointer. */
public record DraftSuggestions(List<Candidate> suggestions, List<Warning> warnings) {
    public record Candidate(String target, JsonNode value, List<String> excerpts) {}
    public record Warning(String code, String target, String message) {}
}

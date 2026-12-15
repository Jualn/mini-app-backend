package cn.jualn.miniapp.module.learningtask.model;

import com.fasterxml.jackson.annotation.JsonInclude;

public record SubmissionWindow(String kind, java.time.OffsetDateTime endsAt,
                     @JsonInclude(JsonInclude.Include.NON_NULL) Boolean creditEligible, String reason) {}

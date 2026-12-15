package cn.jualn.miniapp.module.learningtask.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CreditSelection(String planId, String revisionId, CreditPeriod period, String project,
                              LocalDate creditedOn) {
    public CreditSelection(String planId, String revisionId, CreditPeriod period) {
        this(planId, revisionId, period, null, null);
    }
}

package cn.jualn.miniapp.module.learningtask.model;

@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
public record CreditSelection(String planId, String revisionId, CreditPeriod period, String project, java.time.LocalDate creditedOn) {
    public CreditSelection(String planId, String revisionId, CreditPeriod period) {
        this(planId,revisionId,period,null,null);
    }
}

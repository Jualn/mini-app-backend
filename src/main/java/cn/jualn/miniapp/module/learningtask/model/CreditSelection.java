package cn.jualn.miniapp.module.learningtask.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CreditSelection(String planId, String revisionId, CreditPeriod period, String project,
                              LocalDate creditedOn) {
    public CreditSelection {
        if (!validDay(creditedOn)) throw new IllegalArgumentException("Learning credit requires a business date");
        if (period != null && (!validDay(period.from()) || !validDay(period.through())
                || period.through().isBefore(period.from()) || creditedOn.isBefore(period.from())
                || creditedOn.isAfter(period.through())))
            throw new IllegalArgumentException("Learning credit date is outside the declared business period");
    }

    private static boolean validDay(LocalDate value) {
        return value != null && value.getYear() >= 1000 && value.getYear() <= 9999;
    }
}

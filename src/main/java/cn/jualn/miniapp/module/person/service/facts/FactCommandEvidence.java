package cn.jualn.miniapp.module.person.service.facts;

import java.time.LocalDateTime;

import static cn.jualn.miniapp.module.person.PersonProblems.invalid;

/** Character and temporal constraints for Person fact commands and recorded evidence. */
public final class FactCommandEvidence {
    private FactCommandEvidence() {}

    public static void text(String value, int max, String field, boolean empty) {
        if (value == null || value.codePointCount(0, value.length()) > max || !empty && value.replaceAll("[\\s\\p{Z}\\uFEFF]", "").isEmpty())
            throw invalid(field);
    }

    public static void reason(String reason, String reference) {
        text(reason, 2000, "reason", false);
        text(reference, 256, "verificationReference", false);
    }

    public static void future(LocalDateTime until, LocalDateTime now) {
        if (until != null && (!until.isAfter(now) || until.getNano() % 1000 != 0)) throw invalid("validUntil");
    }

}

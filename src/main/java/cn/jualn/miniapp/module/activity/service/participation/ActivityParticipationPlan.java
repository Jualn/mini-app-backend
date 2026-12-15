package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.AttendanceMode;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.CreditRevisionReference;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.CreditSelection;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.SessionArrangement;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.activity.service.participation.ActivityManagementDocument.*;

/** Parsed publication plan; persisted management JSON remains the original caller document. */
record ActivityParticipationPlan(String category, CreditSelection credit, List<Session> sessions) {
    record Session(String key, Integer capacity, SessionArrangement arrangement) {}

    static ActivityParticipationPlan validated(JsonNode document, String organizationId,
                                               ActivityServiceParticipation serviceHours) {
        fields(document, "category", "allocation", "responsiblePersonId", "credit", "sessions");
        var allocation = choice(document, "allocation", Set.of("AUTO_SINGLE", "SELF_SELECT", "ASSIGN"));
        var category = choice(document, "category", Set.of("VOLUNTEERING", "SOCIAL_PRACTICE"));
        var sessions = document.path("sessions");
        if (!sessions.isArray() || sessions.isEmpty() || sessions.size() > 100
                || "AUTO_SINGLE".equals(allocation) && sessions.size() != 1) throw invalid("sessions");

        var credit = credit(document.path("credit"), organizationId, category, serviceHours);
        var seen = new HashSet<String>();
        var definitions = new ArrayList<Session>(sessions.size());
        for (var session : sessions) {
            fields(session, "sessionKey", "arrangement", "capacity");
            var key = text(session, "sessionKey", 64);
            if (!seen.add(key)) throw invalid("sessionKey");
            Integer capacity = session.has("capacity") ? positiveInteger(session, "capacity") : null;
            var arrangement = arrangement(session.path("arrangement"));
            serviceHours.validateCreditDate(credit, arrangement.date());
            definitions.add(new Session(key, capacity, arrangement));
        }
        if (document.has("responsiblePersonId"))
            serviceHours.validateResponsible(organizationId, category, id(document, "responsiblePersonId"));
        return new ActivityParticipationPlan(category, credit, List.copyOf(definitions));
    }

    private static CreditSelection credit(JsonNode document, String organizationId, String category,
                                          ActivityServiceParticipation serviceHours) {
        if (!document.path("enabled").isBoolean()) throw invalid("credit");
        if (!document.path("enabled").booleanValue()) {
            fields(document, "enabled");
            return new CreditSelection(false, List.of());
        }

        fields(document, "enabled", "revisions");
        var revisions = document.path("revisions");
        if (!revisions.isArray() || revisions.isEmpty()) throw invalid("revisions");
        var plans = new HashSet<String>();
        var references = new ArrayList<CreditRevisionReference>(revisions.size());
        for (var revision : revisions) {
            fields(revision, "planId", "revisionId", "project");
            var plan = id(revision, "planId");
            var revisionId = id(revision, "revisionId");
            if (!plans.add(plan)) throw invalid("planId");
            var reference = new CreditRevisionReference(plan, revisionId,
                    revision.has("project") ? text(revision, "project", 55) : null);
            serviceHours.validateCreditRevision(organizationId, category, reference);
            references.add(reference);
        }
        return new CreditSelection(true, references);
    }

    private static SessionArrangement arrangement(JsonNode body) {
        fields(body, "title", "date", "attendanceRule");
        var title = text(body, "title", 200);
        var date = date(text(body, "date", 10));
        var rule = body.path("attendanceRule");
        var mode = choice(rule, "mode", Set.of("MANUAL", "FIXED", "CHECK_IN_OUT"));
        Integer fixed = null;
        LocalDateTime starts = null;
        LocalDateTime ends = null;
        switch (mode) {
            case "FIXED" -> {
                fields(rule, "mode", "minutes");
                fixed = integer(rule, "minutes");
            }
            case "CHECK_IN_OUT" -> {
                fields(rule, "mode", "startsAt", "endsAt");
                starts = instant(rule, "startsAt");
                ends = instant(rule, "endsAt");
            }
            default -> fields(rule, "mode");
        }
        return new SessionArrangement(title, date, AttendanceMode.valueOf(mode), fixed, starts, ends);
    }

    private static int positiveInteger(JsonNode body, String field) {
        int value = integer(body, field);
        if (value <= 0) throw invalid(field);
        return value;
    }

    private static int integer(JsonNode body, String field) {
        var value = body.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt()) throw invalid(field);
        return value.intValue();
    }

    private static LocalDate date(String value) {
        try {
            var date = LocalDate.parse(value);
            if (date.getYear() < 1000 || date.getYear() > 9999) throw invalid("date");
            return date;
        } catch (DateTimeParseException failure) {
            throw invalid("date");
        }
    }

    private static LocalDateTime instant(JsonNode body, String field) {
        try {
            return PlatformTime.fromApiToUtc(OffsetDateTime.parse(text(body, field, 60)))
                    .truncatedTo(ChronoUnit.MICROS);
        } catch (DateTimeParseException failure) {
            throw invalid(field);
        }
    }
}

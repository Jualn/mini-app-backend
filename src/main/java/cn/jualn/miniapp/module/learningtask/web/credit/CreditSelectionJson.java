package cn.jualn.miniapp.module.learningtask.web.credit;

import cn.jualn.miniapp.module.learningtask.model.CreditPeriod;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.web.TaskRequestJson.*;

public final class CreditSelectionJson {
    private CreditSelectionJson() {}

    public static CreditSelection credit(JsonNode node) {
        object(node, "credit", Set.of("planId", "revisionId", "period", "project", "creditedOn"));
        var day = date(node.get("creditedOn"), "credit/creditedOn");
        CreditPeriod period = null;
        if (node.has("period")) {
            var defined = node.get("period");
            object(defined, "credit/period", Set.of("from", "through"));
            var from = date(defined.get("from"), "credit/period/from");
            var through = date(defined.get("through"), "credit/period/through");
            if (through.isBefore(from)) throw invalid("credit/period/through");
            if (day.isBefore(from) || day.isAfter(through)) throw invalid("credit/creditedOn");
            period = new CreditPeriod(from, through);
        }
        var project = node.has("project") ? id(node.get("project"), "credit/project") : null;
        if (project != null && !"LEARNING_TASK".equals(project) && !project.matches("CUSTOM_[A-Z0-9_]{1,48}"))
            throw invalid("credit/project");
        return new CreditSelection(id(node.get("planId"), "credit/planId"),
                id(node.get("revisionId"), "credit/revisionId"), period, project, day);
    }

    private static LocalDate date(JsonNode node, String field) {
        String value = text(node, field, 10, 10, true);
        if (!value.matches("[1-9][0-9]{3}-[0-9]{2}-[0-9]{2}")) throw invalid(field);
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException failure) {
            throw invalid(field);
        }
    }
}

package cn.jualn.miniapp.module.learningtask.web.credit;

import cn.jualn.miniapp.module.learningtask.model.CreditPeriod;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.format.DateTimeParseException;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.web.TaskRequestJson.*;

public final class CreditSelectionJson {
    private CreditSelectionJson() {}

    public static CreditSelection credit(JsonNode node) {
        object(node, "credit", Set.of("planId", "revisionId", "period", "project", "creditedOn"));
        var period = node.path("period");
        object(period, "credit/period", Set.of("from", "through"));
        try {
            var from = java.time.LocalDate.parse(text(period.get("from"), "credit/period/from", 10, 10, true));
            var through = java.time.LocalDate.parse(text(period.get("through"), "credit/period/through", 10, 10, true));
            if (from.getYear() < 1000 || through.getYear() > 9999 || through.isBefore(from)) throw invalid("credit/period");
            var day = node.has("creditedOn") ? java.time.LocalDate.parse(text(node.get("creditedOn"),"credit/creditedOn",10,10,true)) : null;
            if (day != null ? day.isBefore(from) || day.isAfter(through)
                    : from.getYear()!=through.getYear() || (from.getMonthValue()-1)/3!=(through.getMonthValue()-1)/3)
                throw invalid("credit/creditedOn");
            var project = node.has("project") ? id(node.get("project"),"credit/project") : null;
            if (project != null && !"LEARNING_TASK".equals(project) && !project.matches("CUSTOM_[A-Z0-9_]{1,48}"))
                throw invalid("credit/project");
            return new CreditSelection(
                    id(node.get("planId"), "credit/planId"), id(node.get("revisionId"), "credit/revisionId"),
                    new CreditPeriod(from, through), project, day);
        } catch (DateTimeParseException failure) {
            throw invalid("credit/period");
        }
    }
}

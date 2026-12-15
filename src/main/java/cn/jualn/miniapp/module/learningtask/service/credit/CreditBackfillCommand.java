package cn.jualn.miniapp.module.learningtask.service.credit;

import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import java.util.List;

public record CreditBackfillCommand(List<Long> assignmentIds, CreditSelection credit, String reason) {}

package cn.jualn.miniapp.module.learningtask.service.credit;

import cn.jualn.miniapp.module.learningtask.model.CreditSelection;

public record CreditChangeCommand(CreditSelection credit, String reason) {}

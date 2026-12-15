package cn.jualn.miniapp.module.points.model.acceptance;

import java.time.LocalDateTime;
import java.util.List;

public record AcceptingOrganizations(LocalDateTime evaluatedAt,List<AcceptingOrganization> items) {}

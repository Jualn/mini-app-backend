package cn.jualn.miniapp.module.activity.model;

import java.util.List;

/** The current person and organizations relevant to Activity visibility. */
public record ParticipationAudience(String person, List<String> organizations) {}

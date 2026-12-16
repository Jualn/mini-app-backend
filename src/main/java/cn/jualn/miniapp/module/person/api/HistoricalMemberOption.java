package cn.jualn.miniapp.module.person.api;

/** A directory option at the requested historical interval, not current eligibility. */
public record HistoricalMemberOption(String personId, String displayName, String majorClass) {}

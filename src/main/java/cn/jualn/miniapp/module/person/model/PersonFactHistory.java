package cn.jualn.miniapp.module.person.model;

import java.time.LocalDateTime;

/** Before/after evidence for identity and membership facts. */
public record PersonFactHistory<T>(String changeId, String personId, String operation, T before, T after,
                                   String operatorUserId, LocalDateTime recordedAt, String reason,
                                   String verificationReference, String source) {}

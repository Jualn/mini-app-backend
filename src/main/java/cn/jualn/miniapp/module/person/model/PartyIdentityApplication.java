package cn.jualn.miniapp.module.person.model;

import java.time.Instant;

@com.fasterxml.jackson.annotation.JsonIgnoreProperties({"organizationId"})
public record PartyIdentityApplication(String applicationId,String applicantUserId,String status,Instant submittedAt,
                          String version,String verificationMethod,Instant decidedAt,String personId,String bindingId) {}

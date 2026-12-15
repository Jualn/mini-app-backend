package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.module.points.model.acceptance.AcceptingOrganizations;
import cn.jualn.miniapp.module.points.model.acceptance.ApplicationAcceptance;
import cn.jualn.miniapp.module.points.model.acceptance.PointsEligibility;
import cn.jualn.miniapp.module.points.model.application.ApplicationAction;
import cn.jualn.miniapp.module.points.model.application.ApplicationManagement;
import cn.jualn.miniapp.module.points.model.application.PointApplicationDetail;
import cn.jualn.miniapp.module.points.model.application.PointsApplicationQuery;
import cn.jualn.miniapp.module.points.model.application.PointsSubject;
import cn.jualn.miniapp.module.points.model.ledger.LedgerCorrection;
import cn.jualn.miniapp.module.points.model.ledger.LedgerEntry;

import cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy;

import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;


import java.util.List;

/** Owner boundaries, not alternative identity, storage or notification systems. */
public interface PointsDependencies {
    default PointsSubject subject(long user) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.PERSON_RESOLVER);}
    default boolean self(long user,String person) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.PERSON_RESOLVER);}
    default boolean approvalEligiblePerson(String person) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.PERSON_RESOLVER);}
    default void requirePersonManage(long actor,String person,ApplicationAction action) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.AUTHORIZATION);}
    default void finishPerson(ApplicationAction action,long actor,String person) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.AUTHORIZATION);}
    default ApplicationManagement management(long actor,PointApplicationDetail application) {return null;}
    default String organizationName(String organization) {return null;}
    default PointsAcceptancePolicy.Plan organizationPlan(long actor,String view) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.AUTHORIZATION);}
    long actor(ApplicationAction action);
    /** First local transaction operation: person gate, then stable User/RBAC owner locks. */
    default void begin(ApplicationAction action,long actor,long... targets) {}
    /** Recheck time-sensitive authority immediately before committing a new business effect. */
    default void finish(ApplicationAction action,long actor,long userId,boolean eligibilityRequired) {}
    default void audit(ApplicationAction action,long actor,long userId,long applicationId,Long ledgerId,String key) {}
    default java.time.LocalDateTime evaluatedAt(java.time.LocalDateTime fallback) { return fallback; }
    default cn.jualn.miniapp.module.person.service.facts.PersonFactReaders.PointsQuery query(long actor,String personId,String organizationId) {
        throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.PERSON_RESOLVER);
    }
    boolean eligible(long userId);
    default void finishAdmission(long user) {finish(ApplicationAction.CREATE,user,user,true);if(!eligible(user)) throw cn.jualn.miniapp.module.points.model.PointsProblems.forbidden("ineligible");}
    default PointsEligibility eligibility(long user,java.time.LocalDateTime at) {return new PointsEligibility(eligible(user),at);}
    default AcceptingOrganizations acceptingOrganizations(long user) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.PERSON_RESOLVER);}
    default ApplicationAcceptance acceptance(long user,String organization) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.BUSINESS_ELIGIBILITY);}
    default void requireApplication(long actor,PointApplicationDetail application,ApplicationAction action) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.AUTHORIZATION);}
    default void finishApplication(ApplicationAction action,long actor,PointApplicationDetail application,boolean eligibilityRequired) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.AUTHORIZATION);}
    default void recheckAcceptance(PointApplicationDetail application) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.BUSINESS_ELIGIBILITY);}
    default PointsAcceptancePolicy.Plan applicationPlan(long actor,String person,String organization,PointsApplicationQuery query) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.AUTHORIZATION);}
    default PointsAcceptancePolicy.Plan personPlan(long actor,String person,String organization) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.AUTHORIZATION);}
    default PointsAcceptancePolicy.Plan statisticsPlan(long actor,String organization,boolean accepting) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.AUTHORIZATION);}
    /** Local DB retention/binding must join the application transaction; no remote IO here. */
    void bindFiles(long userId,long applicationId,List<String> fileIds);
    /** Validate currently retained, safe and controlled evidence, without public URL fallback. */
    void requireFiles(PointApplicationDetail application);
    /** Accept a durable local notification intent in the SAME transaction. Never deliver remotely here. */
    void acceptResult(PointApplicationDetail application,LedgerEntry reversal);
    default void acceptCorrection(PointApplicationDetail application,LedgerCorrection correction) {throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.NOTIFICATION_ACCEPTANCE);}
}

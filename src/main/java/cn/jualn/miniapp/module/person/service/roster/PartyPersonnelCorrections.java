package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.person.service.facts.PersonIdentityFacts;

import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PartyMemberPageMapper;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonAccess;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.invalid;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.problem;

@Service
@RequiredArgsConstructor
class PartyPersonnelCorrections {
    private final RosterAccess access;
    private final cn.jualn.miniapp.module.person.mapper.PersonMapper facts;

    private static boolean training(Map<String, String> values) {
        return values.containsKey("stageId") || values.containsKey("stageEffectiveOn") || values.containsKey("cohortId");
    }

    static java.time.LocalDate today(PersonReadContext context) {
        return PlatformTime.fromUtc(context.evaluatedAt()).toLocalDate();
    }

    private static java.time.LocalDate date(Map<String, String> values, PersonReadContext context) {
        if (!values.containsKey("stageEffectiveOn")) return null;
        try {
            var date = java.time.LocalDate.parse(Objects.toString(values.get("stageEffectiveOn"), ""));
            if (date.isAfter(today(context)) || date.getYear() < 1000) throw invalid("stageEffectiveOn");
            return date;
        } catch (java.time.format.DateTimeParseException e) {
            throw invalid("stageEffectiveOn");
        }
    }

    private static RuntimeException conflict() {
        return problem(HttpStatus.CONFLICT, "party-personnel-conflict");
    }

    void validateStage(String stage) {
        if (!catalog.confirmed(stage)) throw invalid("stageId");
    }

    void validate(String org, String stage, String cohortId, java.time.LocalDate start, PersonReadContext context) {
        if (stage == null || !catalog.confirmed(stage)) throw invalid("stageId");
        if (start != null && (start.isAfter(today(context)) || start.getYear() < 1000)) throw invalid("stageEffectiveOn");
        if (cohortId != null) {
            var cohort = facts.cohort(cohortId);
            if (cohort == null || !org.equals(cohort.organizationId()) || !stage.equals(cohort.stageId())) throw conflict();
        }
    }

    private String snapshot(String person) {
        return cn.jualn.miniapp.module.person.service.support.PersonnelValues.encode(
                java.util.Arrays.asList(facts.admissionYear(person), facts.experiences(person)));
    }

    void supplement(long actor, String org, String person, Integer year, boolean setYear, String cohort,
                    boolean setCohort, java.time.LocalDate start, PersonReadContext context, String before) {
        if (!setYear && !setCohort && start == null && before == null) return;
        var original = before == null ? snapshot(person) : before;
        if (setYear) facts.setAdmissionYear(person, year);
        if (setCohort || start != null) {
            var rows = facts.experiences(person);
            if (rows.isEmpty() || rows.get(0).endedBefore() != null) throw conflict();
            var row = rows.get(0);
            validate(org, row.stageId(), cohort, start, context);
            if (start != null && rows.size() > 1 && start.isBefore(rows.get(1).endedBefore())) throw conflict();
            if (setCohort && row.cohortId() != null && !org.equals(facts.cohort(row.cohortId()).organizationId()))
                throw problem(HttpStatus.FORBIDDEN, "forbidden");
            facts.editExperience(new cn.jualn.miniapp.module.person.mapper.PersonMapper.Experience(
                    row.id(), person, row.stageId(), setCohort ? cohort : row.cohortId(),
                    start == null ? row.effectiveOn() : start, null));
        }
        var after = snapshot(person);
        if (!original.equals(after)) facts.trainingChange(java.util.UUID.randomUUID().toString(), person, actor,
                context.evaluatedAt(), original, after);
    }
    private final ManagedPersonAccess personAccess;
    private final PersonFactReaders readers;
    private final ManagedPersonMapper persons;
    private final ManagedPersonService profiles;
    private final ManagedPersonIdentifierService identifiers;
    private final PersonIdentityFacts personIdentityFacts;
    private final PersonCatalog catalog;
    private final PersonPrivateData secrets;

    List<String> editable(long actor, String organization, String person, PersonReadContext context) {
        if (!canCorrect(actor, organization, person, context, false)) return List.of();
        var identity = readers.identity(person, context);
        boolean initial = unverifiedIdentity(identity) && personIdentityFacts.initialStageUnrecorded(person, context);
        return editableFields(canSupplement(person), identity, initial);
    }

    List<String> editableForList(long actor, String organization, PartyMemberPageMapper.Facts facts,
                                 boolean mayMaintain, boolean hasActiveRosterIdentifier,
                                 PersonFactReaders.IdentityFact identity, PersonReadContext context) {
        if (!"ACTIVE".equals(facts.profileStatus()) || facts.everBoundToActor() || !mayMaintain
                || !withinCorrectionScope(actor, organization, facts.personId(), context, false, context.evaluatedAt()))
            return List.of();
        return editableFields(!facts.currentlyBound() && !hasActiveRosterIdentifier, identity,
                unverifiedIdentity(identity) && facts.initialStageUnrecorded());
    }

    private static boolean unverifiedIdentity(PersonFactReaders.IdentityFact identity) {
        return identity.outcome() == PersonFactReaders.Outcome.INDETERMINATE && "UNVERIFIED".equals(identity.reason());
    }

    private static List<String> editableFields(boolean canSupplement, PersonFactReaders.IdentityFact identity, boolean initial) {
        var fields = new ArrayList<>(List.of("realName", "majorClass", "admissionYear"));
        if (canSupplement) fields.add("studentNumber");
        if (initial || (identity.outcome() == PersonFactReaders.Outcome.KNOWN
                && ("ACTIVE".equals(identity.status()) || "NONE".equals(identity.presence())))) fields.addAll(List.of("stageId", "stageEffectiveOn", "cohortId"));
        return fields;
    }

    private boolean canCorrect(long actor, String organization, String person, PersonReadContext context, boolean finalCheck) {
        var profile = persons.profile(person);
        if (profile == null || !"ACTIVE".equals(profile.getStatus()) || persons.everBound(person, actor)) return false;
        LocalDateTime at = finalCheck ? context.finalEvaluatedAt() : context.evaluatedAt();
        if (!access.allows(actor, organization, "MAINTAIN_PROFILE", at)) return false;
        return withinCorrectionScope(actor, organization, person, context, finalCheck, at);
    }

    private boolean withinCorrectionScope(long actor, String organization, String person, PersonReadContext context,
                                          boolean finalCheck, LocalDateTime at) {
        var local = finalCheck ? readers.localMembershipFinal(person, organization, context)
                : readers.localMembership(person, organization, context);
        if (local.outcome() != PersonFactReaders.Outcome.KNOWN || !"PRESENT".equals(local.fact().presence())) return false;
        if (personAccess.optionalWrite(actor, person, at)) return true;
        if(access.coversRecordedPersonnel(actor,person,at)) return true;
        var membership = finalCheck ? readers.membershipsFinal(person, context) : readers.memberships(person, context);
        return membership.outcome() == PersonFactReaders.Outcome.KNOWN && membership.organizationIds().contains(organization)
                && access.coversSharedPersonnel(actor, membership.organizationIds(), at);
    }

    private boolean canSupplement(String person) {
        return persons.personBinding(person) == null && persons.identifiers(person).stream().noneMatch(identifier ->
                identifiers.rosterNamespace().equals(identifier.getNamespace()) && "ACTIVE".equals(identifier.getStatus()));
    }

    Map<String, String> prepare(long actor, String organization, String person, Map<String, Object> input,
                                PersonReadContext context) {
        if (input == null || input.isEmpty()) throw invalid("fields");
        if (input.containsKey("stageEffectiveOn") && !input.containsKey("stageId")) throw invalid("stageEffectiveOn");
        var allowed = editable(actor, organization, person, context);
        var values = new LinkedHashMap<String, String>();
        for (var field : input.keySet().stream().sorted().toList()) {
            if (!allowed.contains(field)) throw problem(HttpStatus.FORBIDDEN, "forbidden");
            var object = input.get(field);
            if ("admissionYear".equals(field)) {
                if (object != null && (!(object instanceof Integer year) || year < 1000 || year > 9999))
                    throw invalid(field);
                if (!Objects.equals(object, facts.admissionYear(person))) values.put(field, Objects.toString(object, null));
                continue;
            }
            if (object != null && !(object instanceof String)) throw invalid(field);
            var raw = (String) object;
            switch (field) {
                case "realName" -> {
                    var value = ManagedPersonService.text(raw, 100, field);
                    if (!value.equals(persons.profile(person).getRealName())) values.put(field, value);
                }
                case "majorClass" -> {
                    var value = ManagedPersonService.nullable(raw, 200, field);
                    var registration = persons.registration(person);
                    if (!Objects.equals(value, registration == null ? null : registration.getMajorClass())) values.put(field, value);
                }
                case "cohortId", "stageEffectiveOn" -> values.put(field, raw);
                case "stageId" -> {
                    var value = ManagedPersonService.text(raw, 64, field);
                    if (!catalog.confirmed(value)) throw problem(HttpStatus.CONFLICT, "person-stage-unconfirmed");
                    if (!value.equals(readers.identity(person, context).stageId())) values.put(field, value);
                }
                case "studentNumber" -> {
                    var value = ManagedPersonService.text(raw, 100, field);
                    if (identifiers.rosterPerson(value) != null) throw problem(HttpStatus.CONFLICT, "person-identifier-conflict");
                    values.put(field, value);
                }
                default -> throw invalid("fields");
            }
        }
        if (training(values)) {
            var stage = (String) input.getOrDefault("stageId", readers.identity(person, context).stageId());
            var date = date(values, context);
            validate(organization, stage, values.get("cohortId"), date, context);
            var history = facts.experiences(person);
            if (!history.isEmpty()) {
                var prior = history.get(0);
                if (prior.endedBefore() == null && !prior.stageId().equals(stage)
                        && prior.effectiveOn() != null && !(date == null ? today(context) : date).isAfter(prior.effectiveOn()))
                    throw conflict();
                if (date != null && prior.stageId().equals(stage) && history.size() > 1
                        && date.isBefore(history.get(1).endedBefore())) throw conflict();
            }
        }
        if (values.isEmpty()) throw invalid("fields");
        return values;
    }

    void apply(long actor, String organization, String person, Map<String, String> values, String reason,
               String reference, String key, PersonReadContext context) {
        if (!canCorrect(actor, organization, person, context, false)) throw problem(HttpStatus.FORBIDDEN, "forbidden");
        var before = training(values) || values.containsKey("admissionYear") ? snapshot(person) : null;
        var effective = date(values, context);
        for (var entry : values.entrySet()) {
            var childKey = secrets.digest("party-correction-field", key + ":" + entry.getKey());
            switch (entry.getKey()) {
                case "realName" -> profiles.correctNameFromPartyPlan(actor, person, entry.getValue(), reason, reference, childKey, context);
                case "majorClass" -> profiles.correctClassFromPartyPlan(actor, person, entry.getValue(), reason, reference, childKey, context);
                case "stageId" -> personIdentityFacts.correctStageFromPartyPlan(actor, person, entry.getValue(), reason, reference, childKey, context, effective);
                case "admissionYear", "cohortId", "stageEffectiveOn" -> { /* applied together below */ }
                case "studentNumber" -> {
                    if (!canSupplement(person)) throw problem(HttpStatus.CONFLICT, "person-identifier-conflict");
                    identifiers.supplementFromPartyPlan(actor, person, entry.getValue(), reason, reference, childKey, context);
                }
                default -> throw invalid("fields");
            }
        }
        supplement(actor, organization, person, values.get("admissionYear") == null ? null : Integer.valueOf(values.get("admissionYear")),
                values.containsKey("admissionYear"), values.get("cohortId"), values.containsKey("cohortId"), effective, context, before);
        ManagedPersonService.recheckBeforeCommit(() -> {
            readers.beginFinalCheck(context);
            if (!canCorrect(actor, organization, person, context, true)) throw problem(HttpStatus.FORBIDDEN, "forbidden");
        });
    }
}

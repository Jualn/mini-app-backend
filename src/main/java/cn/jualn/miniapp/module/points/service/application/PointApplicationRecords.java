package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.module.points.model.application.ApplicationStatus;
import cn.jualn.miniapp.module.points.model.application.PointApplicationDetail;
import cn.jualn.miniapp.module.points.model.application.PointsSubject;
import cn.jualn.miniapp.module.points.model.ledger.ApplicationAccounting;
import cn.jualn.miniapp.module.points.model.ledger.LedgerEntry;
import cn.jualn.miniapp.module.points.model.ledger.LedgerEntryKind;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.points.entity.PointApplication;
import cn.jualn.miniapp.module.points.entity.PointLedger;
import cn.jualn.miniapp.module.points.mapper.PointsMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.http.HttpStatus;

import static cn.jualn.miniapp.module.points.model.PointsProblems.missing;

final class PointApplicationRecords {
    private final PointsMapper db;
    private final PointsDependencies dependencies;
    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    PointApplicationRecords(PointsMapper db, PointsDependencies dependencies) {
        this.db = db;
        this.dependencies = dependencies;
    }

    PointApplication requiredApplication(long id) {
        var row = db.application(id);
        if (row == null) throw missing();
        return row;
    }

    PointsSubject ownSubject(long actor) {
        try {
            return dependencies.subject(actor);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.FORBIDDEN) throw missing();
            throw failure;
        }
    }

    void requireOwn(long actor, PointApplicationDetail application) {
        if (!ownSubject(actor).personId().equals(application.personId())) throw missing();
    }

    PointApplicationDetail application(PointApplication row) {
        List<String> files;
        try {
            files = JSON.readValue(row.getFileIds(), new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Invalid persisted Points files", failure);
        }
        return new PointApplicationDetail(row.getId(), row.getApplicantUserId(), row.getTitle(), row.getDescription(), List.copyOf(files), ApplicationStatus.valueOf(row.getStatus()),
                row.getCreatedAt(), row.getReviewerUserId(), row.getReviewedAt(), row.getReviewNote(), row.getAwardedPoints(), row.getGrantLedgerId(),
                row.getAcceptingOrganizationId(), row.getMembershipId(), row.getClosedAt(), row.getClosedByUserId(), row.getClosureReason(), row.getPersonId(), row.getSubmittedBindingId(), row.getPersonName(), row.getAcceptingOrganizationName(),
                new ApplicationAccounting(!"APPROVED".equals(row.getStatus()) ? "NONE" : row.getEffectiveLedgerId() == null ? "REVOKED" : "EFFECTIVE", row.getEffectivePoints() == null ? 0 : row.getEffectivePoints(), row.getEffectiveLedgerId()));
    }

    LedgerEntry ledger(PointLedger row) {
        return new LedgerEntry(row.getId(), row.getApplicantUserId(), row.getApplicationId(), LedgerEntryKind.valueOf(row.getKind()), row.getPointsDelta(), row.getOperatorUserId(), row.getReason(), row.getOriginalLedgerId(), row.getCreatedAt(), row.getAcceptingOrganizationId(), row.getMembershipId(), row.getPersonId(), row.getSubmittedBindingId(), row.getCorrectionId(), row.getBasis());
    }

}

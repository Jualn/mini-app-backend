package cn.jualn.miniapp.module.activity.web.registration;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationRecords;
import cn.jualn.miniapp.module.activity.web.registration.PersonalRegistrationConverter;
import cn.jualn.miniapp.module.activity.web.registration.WriteRegistrationRequest;
import cn.jualn.miniapp.module.activity.web.registration.PersonalRegistrationVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Objects;

/**
 * HTTP adapter for the canonical personal registration resource.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/activities/{activityId}/registrations")
public class CanonicalActivityRegistrationController {
    private final ActivityRegistrationService service;
    private final ActivityRegistrationRecords records;
    private final PersonalRegistrationConverter converter;

    @PostMapping
    public ResponseEntity<PersonalRegistrationVO> create(
            @PathVariable Long activityId,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody WriteRegistrationRequest request) {
        var result = service.submitContract(activityId, request.formVersion(), request.answers(), converter.versionCondition(ifMatch), request.sessionId(),request.availableSessionIds(),request.maxSessions());
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return response(result.registration(), status,
                result.created() ? URI.create("/v1/activities/" + activityId + "/registrations/me") : null);
    }

    @GetMapping("/me")
    public ResponseEntity<PersonalRegistrationVO> mine(@PathVariable Long activityId) {
        ActivityRegistrationDetails value = records.getMine(activityId);
        if (value == null) {
            throw ContractProblemException.notFound("registration not found");
        }
        return response(value, HttpStatus.OK, null);
    }

    @PutMapping("/me")
    public ResponseEntity<PersonalRegistrationVO> replace(
            @PathVariable Long activityId,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody WriteRegistrationRequest request) {
        return response(service.replaceMineContract(activityId, request.formVersion(), request.answers(), converter.versionCondition(ifMatch), request.sessionId(),request.availableSessionIds(),request.maxSessions()),
                HttpStatus.OK, null);
    }

    @PutMapping("/me/availability")
    public ResponseEntity<PersonalRegistrationVO> availability(
            @PathVariable Long activityId,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestBody com.fasterxml.jackson.databind.JsonNode request) {
        return response(service.replaceAvailability(activityId, converter.versionCondition(ifMatch), request),
                HttpStatus.OK, null);
    }

    @PostMapping("/me:cancel")
    public ResponseEntity<PersonalRegistrationVO> cancel(
            @PathVariable Long activityId,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return response(service.cancelMineContract(activityId, converter.versionCondition(ifMatch)), HttpStatus.OK, null);
    }

    private ResponseEntity<PersonalRegistrationVO> response(ActivityRegistrationDetails value, HttpStatus status, URI location) {
        var builder = ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .eTag(StrongEtag.of("activity-registration", value.getId(), version(value)));
        if (location != null) {
            builder.location(location);
        }
        return builder.body(converter.toVO(value));
    }

    private long version(ActivityRegistrationDetails value) {
        return Objects.requireNonNull(value.getContractVersion(), "registration version");
    }
}

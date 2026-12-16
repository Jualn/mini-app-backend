package cn.jualn.miniapp.module.publicevent.web.management;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.media.api.MediaAccess;
import cn.jualn.miniapp.module.media.api.attachment.AdminAttachmentQueryResponse;
import cn.jualn.miniapp.module.media.api.attachment.AttachmentConverter;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.service.management.PublicEventAdminQueries;
import cn.jualn.miniapp.module.publicevent.service.management.PublicEventDraftService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Thin HTTP boundary for the canonical PublicEvent management resource. */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/public-events")
public class AdminPublicEventController {
    private final PublicEventDraftService publicEventDraftService;
    private final PublicEventAdminQueries publicEventAdminQueries;
    private final AdminPublicEventConverter converter;
    private final MediaAccess media;
    private final AttachmentConverter attachmentConverter;

    @GetMapping
    public ResponseEntity<AdminPublicEventPageResponse> list(@Valid AdminPublicEventPageQuery query) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.PUBLIC_EVENT_READ);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(converter.page(publicEventAdminQueries.pageAdminPublicEvents(converter.query(query))));
    }

    @PostMapping
    public ResponseEntity<AdminPublicEventDetailResponse> create(
            @RequestBody @Valid AdminPublicEventSaveRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.PUBLIC_EVENT_EDIT);
        var value = publicEventDraftService.createAdminPublicEvent(converter.command(
                request, null, AdminStpUtil.STP_LOGIC.getLoginIdAsLong()));
        return ResponseEntity.created(URI.create("/v1/admin/public-events/" + value.getId()))
                .cacheControl(CacheControl.noStore()).eTag(etag(value)).body(detail(value));
    }

    @GetMapping("/{publicEventId}")
    public ResponseEntity<AdminPublicEventDetailResponse> get(
            @PathVariable @Positive Long publicEventId) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.PUBLIC_EVENT_READ);
        var value = publicEventAdminQueries.getAdminPublicEvent(publicEventId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .eTag(etag(value)).body(detail(value));
    }

    @PutMapping("/{publicEventId}")
    public ResponseEntity<AdminPublicEventDetailResponse> replace(
            @PathVariable @Positive Long publicEventId,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestBody @Valid AdminPublicEventSaveRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.PUBLIC_EVENT_EDIT);
        var value = publicEventDraftService.replaceAdminPublicEvent(converter.command(
                request, publicEventId, AdminStpUtil.STP_LOGIC.getLoginIdAsLong()), ifMatch);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .eTag(etag(value)).body(detail(value));
    }

    private AdminPublicEventDetailResponse detail(PublicEventDetail value) {
        var response = converter.detail(value);
        var references = response.draft().getAttachments();
        var ids = references == null ? List.<Long>of() : references.stream()
                .sorted(Comparator.comparingInt(AdminPublicEventDraftResponse.AttachmentLink::displayOrder)
                        .thenComparing(link -> Long.valueOf(link.attachmentId())))
                .map(link -> Long.valueOf(link.attachmentId())).distinct().toList();
        var items = media.readAdminAttachments(ids, AdminStpUtil.STP_LOGIC.getLoginIdAsLong());
        return response.withAttachmentDetails(new AdminAttachmentQueryResponse.Projection(
                items.stream().map(attachmentConverter::toReadVO).toList()));
    }

    private String etag(PublicEventDetail value) {
        return StrongEtag.of("public-event", value.getId(),
                value.getContractVersion() == null ? 1L : value.getContractVersion());
    }
}

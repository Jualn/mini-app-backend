package cn.jualn.miniapp.module.officialcontent.web.management;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentDetail;
import cn.jualn.miniapp.module.officialcontent.service.management.OfficialContentManagement;
import cn.jualn.miniapp.module.officialcontent.service.management.OfficialPublication;
import cn.jualn.miniapp.module.officialcontent.service.management.OfficialPublicationAction;
import cn.jualn.miniapp.module.officialcontent.service.query.OfficialContentQueries;
import cn.jualn.miniapp.module.officialcontent.web.OfficialContentConverter;
import cn.jualn.miniapp.module.officialcontent.web.OfficialContentDetailResponse;
import cn.jualn.miniapp.module.officialcontent.web.OfficialContentPageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Validated @RestController @RequiredArgsConstructor
@RequestMapping("/v1/admin/official-contents")
public class AdminOfficialContentController {
    private final OfficialContentManagement management;
    private final OfficialContentQueries queries;
    private final OfficialContentConverter converter;
    private final OfficialPublication publication;

    @GetMapping
    public ResponseEntity<OfficialContentPageResponse> list(@Valid AdminOfficialContentPageQuery query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.page(
                queries.listManaged(query.getCategory(), query.getPublishStatus(), query.getCursor(), query.getPageSize())));
    }

    @GetMapping("/{contentId}")
    public ResponseEntity<OfficialContentDetailResponse> get(@PathVariable @Positive long contentId) {
        return response(queries.getManaged(contentId));
    }

    @PostMapping
    public ResponseEntity<OfficialContentDetailResponse> create(@Valid @RequestBody OfficialContentSaveRequest request) {
        var value = management.create(request.toCommand());
        return ResponseEntity.created(URI.create("/v1/admin/official-contents/" + value.id())).cacheControl(CacheControl.noStore())
                .eTag(StrongEtag.of("official-content", value.id(), value.revision())).body(converter.detail(value));
    }

    @PutMapping("/{contentId}")
    public ResponseEntity<OfficialContentDetailResponse> replace(@PathVariable @Positive long contentId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody OfficialContentSaveRequest request) {
        return response(management.replace(contentId, request.toCommand(), ifMatch));
    }

    @PostMapping("/{contentId}:publish")
    public ResponseEntity<OfficialContentDetailResponse> publish(@PathVariable @Positive long contentId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestBody(required = false) String body) {
        requireEmptyBody(body);
        return response(publication.changeState(contentId, OfficialPublicationAction.PUBLISH, ifMatch));
    }

    @PostMapping("/{contentId}:unpublish")
    public ResponseEntity<OfficialContentDetailResponse> unpublish(@PathVariable @Positive long contentId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestBody(required = false) String body) {
        requireEmptyBody(body);
        return response(publication.changeState(contentId, OfficialPublicationAction.UNPUBLISH, ifMatch));
    }

    private static void requireEmptyBody(String body) {
        if (body != null && !body.isBlank())
            throw ContractProblemException.validation(new ContractProblemException.Violation(
                    "body", "#", "INVALID_VALUE", "Publication commands do not accept a body"));
    }

    private ResponseEntity<OfficialContentDetailResponse> response(OfficialContentDetail value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(StrongEtag.of("official-content", value.id(), value.revision()))
                .body(converter.detail(value));
    }
}

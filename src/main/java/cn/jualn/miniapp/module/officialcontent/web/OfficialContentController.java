package cn.jualn.miniapp.module.officialcontent.web;

import cn.jualn.miniapp.module.officialcontent.service.query.OfficialContentQueries;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Validated @RestController @RequiredArgsConstructor
@RequestMapping("/v1/official-contents")
public class OfficialContentController {
    private final OfficialContentQueries queries;
    private final OfficialContentConverter converter;

    @GetMapping
    public ResponseEntity<OfficialContentPageResponse> list(@Valid OfficialContentPageQuery query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.page(
                queries.listPublished(query.getCategory(), query.getCursor(), query.getPageSize())));
    }

    @GetMapping("/{contentId}")
    public ResponseEntity<OfficialContentDetailResponse> get(@PathVariable @Positive long contentId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.detail(queries.getPublished(contentId)));
    }
}

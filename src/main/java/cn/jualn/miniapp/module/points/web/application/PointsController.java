package cn.jualn.miniapp.module.points.web.application;

import cn.jualn.miniapp.module.points.service.application.PointsDependencies;
import cn.jualn.miniapp.module.points.service.application.PointApplicationQueries;
import cn.jualn.miniapp.module.points.web.application.PointsVO;


import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequiredArgsConstructor
public class PointsController {
    private final PointApplicationQueries points;
    private final PointsDependencies dependencies;

    @GetMapping("/v1/users/me/points/eligibility")
    public ResponseEntity<PointsVO.Eligibility> eligibility() {
        var value = points.eligibility();
        return ok(new PointsVO.Eligibility(value.eligible(), PointsVO.time(value.evaluatedAt()), value.reason()));
    }

    @GetMapping("/v1/users/me/points/accepting-organizations")
    public ResponseEntity<PointsVO.AcceptingOrganizations> acceptingOrganizations() {
        var result = points.acceptingOrganizations();
        return ok(new PointsVO.AcceptingOrganizations(PointsVO.time(result.evaluatedAt()), result.items().stream()
                .map(o -> new PointsVO.AcceptingOrganization(o.organizationId(), o.name(), o.membershipId())).toList()));
    }

    private static <T> ResponseEntity<T> ok(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}

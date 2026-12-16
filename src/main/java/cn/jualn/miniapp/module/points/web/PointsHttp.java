package cn.jualn.miniapp.module.points.web;

import cn.jualn.miniapp.module.admin.auth.service.AdminRequestAccess;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import java.net.URI;
import org.springframework.http.ResponseEntity;

/** Shared Points HTTP authentication and response headers. */
public final class PointsHttp {
    public static final String ADMIN_POINTS = "/v1/admin/points";
    public static final String MY_POINTS = "/v1/users/me/points";
    public static final String KEY = "Idempotency-Key";

    private PointsHttp() {}

    public static long admin() {
        Long actor = AdminRequestAccess.actor();
        if (actor == null || !actor.equals(UserContext.getUserId()))
            throw ContractProblemException.unauthorized("管理端登录状态未确认");
        return actor;
    }

    public static long user() {
        Long user = UserContext.getUserId();
        if (user == null) throw ContractProblemException.unauthorized("未登录或Token已过期");
        return user;
    }

    public static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).cacheControl(CacheControl.noStore()).body(body);
    }

    public static <T> ResponseEntity<T> created(String location, T body) {
        return ResponseEntity.created(URI.create(location)).contentType(MediaType.APPLICATION_JSON)
                .cacheControl(CacheControl.noStore()).body(body);
    }

    public static ResponseEntity<byte[]> workbook(String filename, byte[] body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .headers(headers -> headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build()))
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(body);
    }
}

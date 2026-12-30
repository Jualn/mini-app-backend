package cn.jualn.miniapp.module.points.service.access;

import cn.jualn.miniapp.module.points.model.PointsProblems;

import cn.jualn.miniapp.module.admin.auth.service.AdminRequestAccess;

import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.module.admin.auth.service.AdminTokenService;
import cn.dev33.satoken.exception.NotLoginException;
import cn.jualn.miniapp.common.exception.ContractProblemException;
/** Authenticate the real admin User without interpreting absence of Points grants as logout. */
public final class PointsHttpAccess {
    private PointsHttpAccess() {}
    public static boolean resource(String path) {
        return path.equals("/v1/admin/participation/options") || path.startsWith("/v1/admin/points/") || path.equals("/v1/admin/service-items")
                || path.startsWith("/v1/admin/service-items/") || path.startsWith("/v1/admin/service-sessions/")
                || path.equals("/v1/admin/duty-plans") || path.startsWith("/v1/admin/duty-plans/")
                || path.equals("/v1/admin/duty-plan-person-options") || path.equals("/v1/admin/duty-occurrences")
                || path.equals("/v1/admin/duty-schedule-conflicts:check");
    }
    public static long authenticate(AdminTokenService tokens) {
        Long actor = AdminRequestAccess.actor();
        return actor != null ? actor : authenticate(tokens::requireAuthenticatedSession);
    }
    /** The rich POST declares the shared 503 problem; preserve the existing GET error vocabulary. */
    public static long authenticate(AdminTokenService tokens, String path, String method) {
        try {
            return authenticate(tokens);
        } catch (ContractProblemException failure) {
            if ("POST".equals(method) && "/v1/admin/participation/options".equals(path)
                    && failure.getStatus() == HttpStatus.SERVICE_UNAVAILABLE)
                throw ContractProblemException.serviceUnavailable("Participation person selection authentication unavailable");
            throw failure;
        }
    }

    /** Caller already holds current User/RBAC owner locks and checks current account eligibility. */
    public static long authenticateLocked(AdminTokenService tokens) {
        return authenticate(tokens::requireAuthenticatedSessionIdentity);
    }
    private static long authenticate(java.util.function.LongSupplier session) {
        try { return session.getAsLong(); }
        catch(NotLoginException failure) { throw failure; }
        catch (ContractProblemException failure) {
            if(failure.getStatus()==HttpStatus.UNAUTHORIZED) throw failure;
            throw unavailable(failure);
        } catch(RuntimeException failure) { throw unavailable(failure); }
    }
    private static RuntimeException unavailable(RuntimeException cause) {
        var failure=PointsProblems.unavailable(PointsProblems.Dependency.AUTHORIZATION);failure.initCause(cause);return failure;
    }
}

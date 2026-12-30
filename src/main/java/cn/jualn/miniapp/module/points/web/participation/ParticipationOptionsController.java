package cn.jualn.miniapp.module.points.web.participation;

import com.fasterxml.jackson.databind.JsonNode;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.http.HttpStatus;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@Slf4j
@RestController
@RequiredArgsConstructor
public class ParticipationOptionsController {
    private final cn.jualn.miniapp.module.points.service.participation.ParticipationOptions options;

    @GetMapping("/v1/admin/participation/options")
    ResponseEntity<Map<String,Object>> options(@RequestParam String dutyCode, @RequestParam String purpose,
            @RequestParam(required = false) String organizationId, @RequestParam(required = false) String activityId,
            @RequestParam(required = false) String category, @RequestParam(required = false) String q,
            @RequestParam(required = false) java.util.List<String> personIds,
            @RequestParam(required = false) String sessionId,
            @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(options.list(admin(), dutyCode, purpose, organizationId, activityId, category, q, sessionId, limit, cursor, personIds));
    }
    @PostMapping("/v1/admin/participation/options")
    ResponseEntity<Map<String,Object>> searchPersons(@RequestBody JsonNode body) {
        // No q, body content, or raw unexpected exception retained in logs for identifier searches.
        long actor = admin();
        try {
            return ok(options.searchPersons(actor, body));
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.SERVICE_UNAVAILABLE) {
                log.warn("result=failure errorCategory=internal operation=searchParticipationPersonOptions dependencyUnavailable=true");
                throw ContractProblemException.serviceUnavailable("Participation person selection unavailable");
            }
            throw failure;
        } catch (DataAccessException | TransactionException failure) {
            log.warn("result=failure errorCategory=database operation=searchParticipationPersonOptions exceptionType={}",
                    failure.getClass().getSimpleName());
            throw ContractProblemException.serviceUnavailable("Participation person selection unavailable");
        } catch (RuntimeException failure) {
            log.error("result=failure errorCategory=internal operation=searchParticipationPersonOptions exceptionType={}",
                    failure.getClass().getSimpleName());
            throw new ContractProblemException(HttpStatus.INTERNAL_SERVER_ERROR, "/problems/internal-error",
                    "Participation person selection failed");
        }
    }
}

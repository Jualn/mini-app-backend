package cn.jualn.miniapp.module.points.service.receipt;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Command;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.function.Supplier;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.canonical;

public final class PointsCommandReceipts {
    private PointsCommandReceipts() {}

    public static JsonNode execute(ServiceHoursMapper store, ObjectMapper json, long actor, String type, String operation,
                            String target, String key, JsonNode body, Supplier<Map<String,Object>> write,
                            boolean points) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{1,128}")) throw invalid("Idempotency-Key");
        if (target.length() > 128) throw invalid("target");
        String fingerprint = hash(canonical(body).toString());
        Command claim;
        try {
            store.claim(actor, type, operation, target, key, fingerprint);
            claim = store.lockReceipt(actor, type, operation, target, key);
        } catch (org.springframework.dao.PessimisticLockingFailureException failure) {
            throw conflict(points ? "points-state-conflict" : "service-operation-in-progress", "同一请求仍在处理");
        }
        if (!fingerprint.equals(claim.fingerprint()))
            throw conflict(points ? "points-idempotency-conflict" : "service-idempotency-conflict",
                    "同一幂等键已用于不同请求");
        if (claim.response() != null) {
            try {
                return json.readTree(claim.response());
            } catch (JsonProcessingException failure) {
                throw new IllegalStateException("Unreadable service receipt", failure);
            }
        }
        JsonNode response = json.valueToTree(write.get());
        store.receipt(actor, type, operation, target, key, response.toString());
        return response;
    }

}

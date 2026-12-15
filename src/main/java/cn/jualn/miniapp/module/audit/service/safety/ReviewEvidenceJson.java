package cn.jualn.miniapp.module.audit.service.safety;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Historical snapshot and provider facts share the application JSON settings and failure contract. */
final class ReviewEvidenceJson {
    private ReviewEvidenceJson() {}

    static String encode(ObjectMapper json, Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw unavailable();
        }
    }

    static <T> T decode(ObjectMapper json, String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException failure) {
            throw unavailable();
        }
    }

    static ContractProblemException unavailable() {
        return ContractProblemException.serviceUnavailable("Content safety evidence unavailable");
    }
}

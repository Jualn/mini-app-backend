package cn.jualn.miniapp.module.person.web;

import java.util.Set;

import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.type.LogicalType;
import jakarta.servlet.http.HttpServletRequest;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Strict personnel request decoding, shared by roster, claim and mentor HTTP endpoints.
 */
public final class PersonnelRequestBody {
    private PersonnelRequestBody() {
    }

    private static final ObjectMapper REQUESTS = JsonMapper.builder(
                    JsonFactory.builder()
                            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                            .build())
            .findAndAddModules()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .withCoercionConfig(LogicalType.Textual, config -> {
                config.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail);
                config.setCoercion(CoercionInputShape.Float, CoercionAction.Fail);
                config.setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
            })
            .build();

    public static <T> T body(byte[] bytes, Class<T> type) {
        return body(bytes, type, 65536);
    }

    public static <T> T body(byte[] bytes, Class<T> type, int maxBytes) {
        try {
            if (bytes == null || bytes.length > maxBytes) throw new IllegalArgumentException();
            return REQUESTS.readValue(bytes, type);
        } catch (Exception e) {
            throw ContractProblemException.validation(new ContractProblemException.Violation("body", "/", "INVALID_VALUE", "Invalid personnel request"));
        }
    }


    public static void query(HttpServletRequest request, Set<String> allowed) {
        if (!allowed.containsAll(request.getParameterMap().keySet()))
            throw ContractProblemException.validation(new ContractProblemException.Violation("query", "", "INVALID_VALUE", "Unexpected query parameter"));
    }
}

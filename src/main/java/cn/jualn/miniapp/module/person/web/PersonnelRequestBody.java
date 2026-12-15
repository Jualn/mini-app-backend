package cn.jualn.miniapp.module.person.web;

import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Strict personnel request decoding, shared by roster, claim and mentor HTTP endpoints. */
public final class PersonnelRequestBody {
    private PersonnelRequestBody() {}

    private static final ObjectMapper REQUESTS = new ObjectMapper(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .findAndRegisterModules().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    static {
        REQUESTS.disable(com.fasterxml.jackson.databind.MapperFeature.ALLOW_COERCION_OF_SCALARS);
        REQUESTS.disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        REQUESTS.enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
        var textual=REQUESTS.coercionConfigFor(com.fasterxml.jackson.databind.type.LogicalType.Textual);
        for(var shape:java.util.List.of(com.fasterxml.jackson.databind.cfg.CoercionInputShape.Integer,com.fasterxml.jackson.databind.cfg.CoercionInputShape.Float,com.fasterxml.jackson.databind.cfg.CoercionInputShape.Boolean)) textual.setCoercion(shape,com.fasterxml.jackson.databind.cfg.CoercionAction.Fail);
    }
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

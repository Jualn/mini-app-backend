package cn.jualn.miniapp.module.points.web;

import cn.jualn.miniapp.module.points.service.application.PointsService;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

import static cn.jualn.miniapp.module.points.model.PointsProblems.invalid;

/** Strict request decoding without global JSON coercion or open properties. */
public final class PointsRequestJson {
    private PointsRequestJson() {}

    public static void closed(JsonNode root,Set<String> fields) {
        if(root==null || !root.isObject()) throw invalid("");
        root.fieldNames().forEachRemaining(name->{if(!fields.contains(name)) throw invalid(name);});
    }
    public static String string(JsonNode value,String field,int max) {
        if(value==null || !value.isTextual()) throw invalid(field);
        String text=value.textValue();PointsService.text(text,max,field);return text;
    }
    public static int integer(JsonNode value,String field,int min,int max) {
        if(value==null || !value.isIntegralNumber() || !value.canConvertToInt() || value.intValue()<min || value.intValue()>max) throw invalid(field);
        return value.intValue();
    }
}

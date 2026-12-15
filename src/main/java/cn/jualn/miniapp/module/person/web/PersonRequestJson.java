package cn.jualn.miniapp.module.person.web;

import cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence;

import cn.jualn.miniapp.common.time.PlatformTime;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Set;

import static cn.jualn.miniapp.module.person.PersonProblems.invalid;

/** Strict Person command JSON field parsing shared only by HTTP requests. */
public final class PersonRequestJson {
    private PersonRequestJson() {}

    public static void closed(JsonNode n,String... fields) {
        if(n==null || !n.isObject()) throw invalid("");Set<String> names=Set.of(fields);n.fieldNames().forEachRemaining(name->{if(!names.contains(name)) throw invalid(name);});
    }
    public static String string(JsonNode n,String name,int max) {
        if(n==null || !n.isObject() || !n.has(name) || !n.get(name).isTextual()) throw invalid(name);
        var value=n.get(name).textValue();FactCommandEvidence.text(value,max,name,false);return value;
    }
    public static String optional(JsonNode n,String name,int max) { return n.has(name)?string(n,name,max):null; }
    // This records absence of material honestly; it is not an evidence identifier.
    public static String manualReference(JsonNode n) { return n.has("verificationReference")?string(n,"verificationReference",256):"MANUAL_CONFIRMATION_NO_MATERIAL"; }
    public static String description(JsonNode n) { if(!n.has("description") || !n.get("description").isTextual()) throw invalid("description");String s=n.get("description").textValue();FactCommandEvidence.text(s,2000,"description",true);return s; }
    public static <T extends Enum<T>> T enumeration(JsonNode n,String name,Class<T> type) { try { return Enum.valueOf(type,string(n,name,64)); } catch(IllegalArgumentException e) { throw invalid(name); } }
    public static LocalDateTime time(JsonNode n,String name) {
        if(!n.has(name)) return null;String value=string(n,name,40);
        if(!value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,6})?(?:Z|[+-]\\d{2}:\\d{2})")) throw invalid(name);
        try { return PlatformTime.fromApiToUtc(OffsetDateTime.parse(value)); } catch(java.time.DateTimeException failure) { throw invalid(name); }
    }
}

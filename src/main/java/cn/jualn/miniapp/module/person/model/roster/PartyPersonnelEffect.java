package cn.jualn.miniapp.module.person.model.roster;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A proposed change shared by manual and workbook plans; not an executed import result. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PartyPersonnelEffect(int sequence, String organizationId, String targetOrganizationId, String displayName,
                                   List<String> actions, List<String> correctedFields, Map<String, String> changes) {
    public PartyPersonnelEffect(int sequence, String organizationId, String targetOrganizationId, String displayName,
                                List<String> actions) {
        this(sequence, organizationId, targetOrganizationId, displayName, actions, null, null);
    }

    // The signed plan and the wire projection both use a numeric year. Keep explicit field clearing as null.
    @JsonGetter("changes")
    public Map<String, Object> evidenceChanges() {
        if (changes == null) return null;
        Map<String, Object> values = new LinkedHashMap<>(changes);
        if (changes.get("admissionYear") != null) {
            values.put("admissionYear", Integer.valueOf(changes.get("admissionYear")));
        }
        return values;
    }
}

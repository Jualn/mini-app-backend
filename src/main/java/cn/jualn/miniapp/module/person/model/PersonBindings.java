package cn.jualn.miniapp.module.person.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.List;

public final class PersonBindings {
    private PersonBindings() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Binding(String bindingId, String userId, String personId, String status, String version,
                          LocalDateTime startedAt, String verificationMethod, String sourceReference,
                          String startedByUserId, LocalDateTime endedAt, String endedByUserId, String endReason) {
    }

    public record BindingVersion(String bindingId, String version) {
    }

    public record Bind(String personId, String userId, String personVersion, String personBindingVersion,
                       String userBindingVersion, String reason, String verificationReference) {
    }

    public record Reassociate(List<BindingVersion> endedBindings, String personId, String userId,
                              String personVersion, String personBindingVersion, String userBindingVersion,
                              String reason, String verificationReference) {
        public Reassociate {
            endedBindings = List.copyOf(endedBindings);
        }
    }

    public record End(String reason, String verificationReference) {
    }

    public record BindingChange(List<String> endedBindingIds, Binding binding) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PersonSlot(String state, String personId, Binding binding, String version) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AccountSlot(String state, String userId, String personId, String bindingId, String version) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MyBinding(String state, String userId, String personId, String bindingId, String personStatus,
                            String version, LocalDateTime evaluatedAt) {
    }
}

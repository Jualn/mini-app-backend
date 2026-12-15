package cn.jualn.miniapp.module.authorization.service.governance;

import cn.jualn.miniapp.module.authorization.service.governance.EffectiveDuties.EffectiveDuty;

import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;

import static cn.jualn.miniapp.module.authorization.support.UnifiedProblems.*;

import cn.jualn.miniapp.module.authorization.support.RbacProblems;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Source;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Authority;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Binding;
import cn.jualn.miniapp.module.authorization.mapper.AuthorityRow;
import cn.jualn.miniapp.module.authorization.mapper.CursorRow;

/** Duty and delegation projections with unchanged durable page cursor binding. */
record UnifiedDutyViews(UnifiedMapper mapper, UnifiedDutyReader reader) {
    record Page<T>(List<T> items, String next) {
    }

    Source source(cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope s) {
        var selection = reader.decode(s.selection(), Selection.class);
        var member = reader.list(s.memberBindings(), Binding.class).stream()
                .filter(b -> b.userId() == s.granteeUserId() && Objects.equals(b.organizationId(), selection.target().organizationId())).findFirst().orElse(null);
        return new Source(List.of(s.assignmentId()), List.of(s.id()), s.authorityId(), member == null ? null : member.membershipId(), Long.toString(s.grantedBy()), RbacTime.wire(s.grantedAt()), s.changeId(), member == null ? null : member.personId(), member == null ? null : member.bindingId());
    }

    Authority authority(AuthorityRow a, LocalDateTime at) {
        return authorityWithoutProof(a, reader.authorityStatus(a, at));
    }

    Authority authorityWithoutProof(AuthorityRow a, String status) {
        var holder = reader.list(a.getMemberBindings(), Binding.class).stream().filter(b -> b.userId() == a.getGranteeUserId()).toList();
        return new Authority(a.getId(), Long.toString(a.getGranteeUserId()), Long.toString(a.getGrantedBy()), a.getRootAssignmentId(), reader.list(a.getCeilings(), Selection.class), a.getRecipientRule(),
                holder.size() == 1 ? holder.get(0).membershipId() : null, false, status, RbacTime.wire(a.getExpiresAt()), Long.toString(a.getRevision()), RbacTime.wire(a.getGrantedAt()), a.getReason(),
                RbacTime.wire(a.getRevokedAt()), a.getRevokedBy() == null ? null : Long.toString(a.getRevokedBy()), a.getRevocationReason(), holder.size() == 1 ? holder.get(0).personId() : null, holder.size() == 1 ? holder.get(0).bindingId() : null);
    }

    <T> Page<T> page(long actor, String resource, List<T> items, int size, String cursor, LocalDateTime at, String version) {
        if (size < 1 || size > 100) throw RbacProblems.invalidQuery("pageSize");
        String binding = UnifiedCommandReceipts.fingerprint(reader, List.of(resource, version, items));
        long offset = 0;
        if (cursor != null) {
            var c = mapper.cursor(cursor);
            if (c == null || c.actor() != actor || !binding.equals(c.binding()) || !c.expiresAt().isAfter(at))
                throw RbacProblems.invalidQuery("cursor");
            offset = c.itemOffset();
        }
        if (offset > items.size()) throw RbacProblems.invalidQuery("cursor");
        int end = (int) Math.min(items.size(), offset + size);
        String next = null;
        if (end < items.size()) {
            next = id();
            one(mapper.insertCursor(new CursorRow(next, actor, binding, end, at.plusMinutes(5))));
        }
        return new Page<>(List.copyOf(items.subList((int) offset, end)), next);
    }

    EffectiveDuty effective(cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope s, LocalDateTime at) {
        var selection = reader.decode(s.selection(), Selection.class);
        String reason = reader.reason(s, at);
        return new EffectiveDuty(s.dutyCode(), selection.target(), "EFFECTIVE".equals(reason), reason, source(s), selection.expiresAt(), selection.audienceTargets());
    }

    private static void one(int count) { if (count != 1) throw unavailable(); }
    private static String id() { return UUID.randomUUID().toString(); }
}

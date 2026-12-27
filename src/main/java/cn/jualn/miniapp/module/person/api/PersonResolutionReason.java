package cn.jualn.miniapp.module.person.api;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;

/**
 * Public Person-owned facts that can explain a strict roster resolution failure.
 * Carries no member, organization or proof details; business owners keep their own problem types.
 */
public enum PersonResolutionReason {
    ROSTER_UNCONFIRMED,
    ROSTER_REVOKED,
    ROSTER_CHANGED,
    ROSTER_EVIDENCE_INVALID,
    MEMBER_FACTS_UNAVAILABLE;

    public RuntimeException evidenceCause() {
        return new EvidenceCause(this);
    }

    public static Optional<PersonResolutionReason> findIn(Throwable failure) {
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause())
            if (cause instanceof EvidenceCause evidence) return Optional.of(evidence.reason);
        return Optional.empty();
    }

    private static final class EvidenceCause extends RuntimeException {
        private final PersonResolutionReason reason;

        private EvidenceCause(PersonResolutionReason reason) {
            super(reason.name());
            this.reason = reason;
        }
    }
}

package cn.jualn.miniapp.infrastructure.async.job;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JobFailureClassifierTest {
    private final JobFailureClassifier classifier = new JobFailureClassifier();

    @Test
    void unknownOutcomeIsTerminalEvenWhenWrapped() {
        var result = classifier.classify(new RuntimeException(
                new UnknownOutcomeException("uncertain", new IllegalStateException("timeout"))));

        assertEquals(JobFailureClassifier.Kind.UNKNOWN, result.kind());
        assertEquals("remote", result.category());
    }

    @Test
    void malformedJobIsPermanentEvenWhenWrapped() {
        var result = classifier.classify(new RuntimeException(
                new IllegalArgumentException("Invalid job input")));

        assertEquals(JobFailureClassifier.Kind.PERMANENT, result.kind());
    }

    @Test
    void publicProblemDoesNotClassifyAJobAsPoison() {
        var result = classifier.classify(ContractProblemException.serviceUnavailable("Dependency unavailable"));
        assertEquals(JobFailureClassifier.Kind.RETRYABLE, result.kind());
    }

    @Test
    void authoritativeRetryableRemoteFailureKeepsRemoteCategory() {
        var result = classifier.classify(new RetryableRemoteException("busy", null));

        assertEquals(JobFailureClassifier.Kind.RETRYABLE, result.kind());
        assertEquals("remote", result.category());
    }
}

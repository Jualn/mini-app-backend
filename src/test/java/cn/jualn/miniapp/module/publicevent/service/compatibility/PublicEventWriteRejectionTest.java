package cn.jualn.miniapp.module.publicevent.service.compatibility;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PublicEventWriteRejectionTest {
    @Test void ordinaryWritesRemainRetiredEvenForLegacyInputs() {
        var writes = new PublicEventService();
        assertEquals("/problems/conflict", assertThrows(ContractProblemException.class,
                () -> writes.createExam(new LegacyEventCreation())).getType());
        assertEquals("/problems/conflict", assertThrows(ContractProblemException.class,
                () -> writes.updateExam(LegacyEventUpdate.builder().id(7L).build())).getType());
        assertEquals("/problems/conflict", assertThrows(ContractProblemException.class,
                () -> writes.removeExam(7L)).getType());
    }
}

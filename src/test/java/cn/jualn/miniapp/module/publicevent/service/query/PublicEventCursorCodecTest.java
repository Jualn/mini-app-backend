package cn.jualn.miniapp.module.publicevent.service.query;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PublicEventCursorCodecTest {
    @Test
    void roundTripsWhenFiltersMatch() {
        PublicEventListQuery query = query("robot", 2, 0);
        query.setCursor(PublicEventCursorCodec.encode(query, 42L));
        assertEquals(42L, PublicEventCursorCodec.decode(query));
    }

    @Test
    void rejectsCursorWhenAnyFilterChanges() {
        PublicEventListQuery first = query("robot", 2, 0);
        String cursor = PublicEventCursorCodec.encode(first, 42L);
        PublicEventListQuery changed = query("robot", 3, 0);
        changed.setCursor(cursor);
        assertThrows(ContractProblemException.class, () -> PublicEventCursorCodec.decode(changed));
    }

    @Test
    void rejectsTransparentLegacyIdCursor() {
        PublicEventListQuery query = query(null, null, null);
        query.setCursor("42");
        assertThrows(ContractProblemException.class, () -> PublicEventCursorCodec.decode(query));
    }

    private PublicEventListQuery query(String keyword, Integer type, Integer lifecycle) {
        return PublicEventListQuery.builder().keyword(keyword).eventType(type).lifecycleStatus(lifecycle).build();
    }
}

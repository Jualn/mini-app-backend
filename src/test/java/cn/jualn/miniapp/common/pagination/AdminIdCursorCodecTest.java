package cn.jualn.miniapp.common.pagination;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AdminIdCursorCodecTest {

    @Test
    void shouldRoundTripOpaqueCursor() {
        String cursor = AdminIdCursorCodec.encode("latest", 123L);

        assertEquals(123L, AdminIdCursorCodec.decode(cursor, "latest"));
    }

    @Test
    void shouldReturnNullWhenCursorIsAbsent() {
        assertNull(AdminIdCursorCodec.decode(null, "latest"));
        assertNull(AdminIdCursorCodec.decode(" ", "latest"));
    }

    @Test
    void shouldRejectCursorFromDifferentSort() {
        String cursor = AdminIdCursorCodec.encode("latest", 123L);

        ContractProblemException exception = assertThrows(
                ContractProblemException.class,
                () -> AdminIdCursorCodec.decode(cursor, "soonest"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("/problems/validation-error", exception.getType());
    }

    @Test
    void shouldRejectMalformedCursor() {
        ContractProblemException exception = assertThrows(
                ContractProblemException.class,
                () -> AdminIdCursorCodec.decode("not-a-cursor", "latest"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("/problems/validation-error", exception.getType());
    }
}
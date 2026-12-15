package cn.jualn.miniapp.module.points.service.entry;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PointsValueTest {
    @Test
    void totalRoundsOnceAfterAddingFractions() {
        var volunteer = PointsValue.fraction(1, 120);
        var duty = PointsValue.fraction(1, 180);
        assertEquals("0.01", volunteer.wire());
        assertEquals("0.01", duty.wire());
        assertEquals("0.01", volunteer.add(duty).wire());
    }
}

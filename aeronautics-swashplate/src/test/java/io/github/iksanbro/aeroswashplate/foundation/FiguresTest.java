package io.github.iksanbro.aeroswashplate.foundation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FiguresTest {
    @Test
    void nothingIsNeverNegative() {
        assertEquals("0", Figures.figure(-2.8e-24, 0));
        assertEquals("0", Figures.figure(-0.49, 0));
        assertEquals("0.0°", Figures.degrees(-0.04));
        assertEquals("0.0°", Figures.degrees(0.04));
        assertEquals("0", Figures.signed(-0.2));
        assertEquals("0", Figures.signed(0.2));
    }

    @Test
    void theRestKeepsItsSign() {
        assertEquals("-1", Figures.figure(-0.51, 0));
        assertEquals("-1809", Figures.figure(-1809.4, 0));
        assertEquals("12.94", Figures.figure(12.936, 2));
        assertEquals("-0.1°", Figures.degrees(-0.06));
        assertEquals("-10.0°", Figures.degrees(-10.0));
        assertEquals("+256", Figures.signed(255.9));
        assertEquals("-256", Figures.signed(-256.0));
    }
}

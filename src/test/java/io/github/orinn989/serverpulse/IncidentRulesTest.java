package io.github.orinn989.serverpulse;

import org.junit.jupiter.api.Test;

import static io.github.orinn989.serverpulse.IncidentRules.Signal.MSPT;
import static org.junit.jupiter.api.Assertions.*;

class IncidentRulesTest {
    private final IncidentRules rules = new IncidentRules(new IncidentRules.Threshold(50, 40),
            new IncidentRules.Threshold(90, 80), new IncidentRules.Threshold(250, 180), 2, 2);

    @Test
    void opensAndClosesAtDifferentThresholdsWithStableId() {
        var first = rules.evaluate(MSPT, IncidentRules.State.CLEAR, 51, 1, false);
        assertNull(first.change());
        var opened = rules.evaluate(MSPT, first.state(), 50, 2, true);
        assertTrue(opened.change().opened());
        var inBand = rules.evaluate(MSPT, opened.state(), 45, 3, true);
        assertNull(inBand.change());
        var recovering = rules.evaluate(MSPT, inBand.state(), 39, 4, true);
        assertNull(recovering.change());
        var closed = rules.evaluate(MSPT, recovering.state(), 40, 5, true);
        assertFalse(closed.change().opened());
        assertEquals(opened.change().id(), closed.change().id());
        assertEquals(IncidentRules.State.CLEAR, closed.state());
    }

    @Test
    void gapsAndInvalidValuesBreakTheConsecutiveWindow() {
        var first = rules.evaluate(MSPT, IncidentRules.State.CLEAR, 70, 1, false);
        var afterGap = rules.evaluate(MSPT, first.state(), 70, 5000, false);
        assertNull(afterGap.change());
        var invalid = rules.evaluate(MSPT, afterGap.state(), Double.NaN, 5001, true);
        assertEquals(IncidentRules.State.CLEAR, invalid.state());
    }
}

package io.github.orinn989.serverpulse.watchdog;

import org.junit.jupiter.api.Test;

import static io.github.orinn989.serverpulse.watchdog.WatchdogMain.*;
import static org.junit.jupiter.api.Assertions.*;

class WatchdogMainTest {
    @Test
    void carriesAnOutageAcrossProcessGenerationsAndSuppressesDuplicateTransitions() {
        var old = new Heartbeat(10, 100, 150, false);
        var initial = evaluate(State.INITIAL, old, ProcessState.LIVE, 160, 30);
        assertEquals(Status.READY, initial.status());
        var stale = evaluate(initial, old, ProcessState.LIVE, 210, 30);
        var dead = evaluate(stale, old, ProcessState.DEAD, 230, 30);
        assertEquals(Status.STALE, stale.status());
        assertEquals(Status.DOWN, dead.status());
        assertEquals(150, dead.outageStarted());
        assertEquals(dead, evaluate(dead, old, ProcessState.DEAD, 240, 30));
        var replacement = new Heartbeat(10, 250, 260, false);
        var restored = evaluate(dead, replacement, ProcessState.LIVE, 265, 30);
        assertEquals(Status.READY, restored.status());
        assertEquals(250, restored.generation());
        assertEquals(0, restored.outageStarted());
    }

    @Test
    void keepsPlannedShutdownAndUnobservableProcessDistinctFromFailure() {
        var heartbeat = new Heartbeat(10, 100, 150, true);
        assertEquals(Status.SHUTDOWN, evaluate(State.INITIAL, heartbeat, ProcessState.DEAD, 180, 30).status());
        assertEquals(Status.UNKNOWN, evaluate(State.INITIAL, heartbeat, ProcessState.UNKNOWN, 180, 30).status());
    }
}

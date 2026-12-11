package io.github.orinn989.serverpulse;

import java.util.UUID;

record IncidentRules(Threshold tick, Threshold heap, Threshold ping, int openSamples, int closeSamples) {
    enum Signal { MSPT, HEAP_PERCENT, LATENCY_P95 }

    record Threshold(double open, double close) {
        Threshold {
            if (close >= open) {
                throw new IllegalArgumentException("Incident close threshold must be below the open threshold");
            }
        }
    }

    record State(String openId, int consecutive) {
        static final State CLEAR = new State(null, 0);
    }

    record Change(Signal signal, String id, boolean opened, long time, double value) {}
    record Decision(State state, Change change) {}

    Decision evaluate(Signal signal, State previous, double value, long time, boolean continuous) {
        Threshold threshold = switch (signal) {
            case MSPT -> tick;
            case HEAP_PERCENT -> heap;
            case LATENCY_P95 -> ping;
        };
        boolean open = previous.openId() != null;
        boolean qualifies = Double.isFinite(value) && (open ? value <= threshold.close() : value >= threshold.open());
        int count = qualifies ? (continuous ? previous.consecutive() : 0) + 1 : 0;
        if (count < (open ? closeSamples : openSamples)) {
            return new Decision(new State(previous.openId(), count), null);
        }
        if (open) {
            return new Decision(State.CLEAR, new Change(signal, previous.openId(), false, time, value));
        }
        String id = UUID.randomUUID().toString();
        return new Decision(new State(id, 0), new Change(signal, id, true, time, value));
    }
}

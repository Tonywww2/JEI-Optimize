package com.tonywww.jeioptimize.core.runtime.client;

import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;

/** Client-thread queue intervals. Each step includes its inline continuations exactly once. */
final class QueueProfile {
    static final boolean ENABLED = Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile");

    private QueueProfile() {}

    @Name("jet.QueueDrain")
    @StackTrace(false)
    static final class Drain extends Event implements AutoCloseable {
        public long generation = JeiOptRuntimeState.currentGeneration();
        public long frameId;
        public boolean extra;
        public int fps;
        public long budgetNs;
        public long childNs;
        public int steps;
        public int items;
        public String outcome;
        public String head;
        public boolean scheduling;
        public boolean outer;
        public long elapsedBeforeNs;

        Drain(long frame, boolean extra, int fps, boolean outer, boolean scheduling) {
            frameId = frame;
            this.extra = extra;
            this.fps = fps;
            this.outer = outer;
            this.scheduling = scheduling;
            outcome = "error";
            begin();
        }

        @Override public void close() {
            end();
            commit();
        }
    }

    @Name("jet.QueueStep")
    @StackTrace(false)
    static final class Step extends Event {
        public long generation;
        public long frameId;
        public boolean extra;
        public String kind;
        public boolean complete;
        public boolean failed;
        public int items;
        private final transient long start;

        Step(Drain parent, String kind) {
            this.kind = kind;
            generation = parent.generation;
            frameId = parent.frameId;
            extra = parent.extra;
            failed = true;
            begin();
            start = System.nanoTime();
        }

        void finish(Drain parent) {
            parent.childNs += System.nanoTime() - start;
            end();
            parent.steps++;
            parent.items += items;
            commit();
        }
    }
}

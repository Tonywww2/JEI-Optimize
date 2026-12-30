package com.tonywww.jeioptimize.core.runtime;

import java.util.concurrent.atomic.AtomicLong;

/** Resource reloads can invalidate an index without changing the connection or startup generation. */
public final class ResourceRevision {
    private static final AtomicLong CURRENT = new AtomicLong();

    private ResourceRevision() {}

    public static long current() {
        return CURRENT.get();
    }

    public static void advance() {
        CURRENT.incrementAndGet();
    }
}

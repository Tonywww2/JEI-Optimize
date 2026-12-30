package com.tonywww.jeioptimize.core.index;

import com.tonywww.jeioptimize.core.snapshot.TooltipSearchSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;

public final class TooltipSnapshotProducer {
    private final TooltipIndexPipeline pipeline;
    private final int total;
    private final List<TooltipSearchSnapshot> chunk = new ArrayList<>();
    private TooltipIndexPipeline.Batch pending;
    private int cursor;
    private long chunkBytes;
    private long chunkCharacters;
    private long peakBytes;
    private long peakCharacters;
    private boolean finished;

    public TooltipSnapshotProducer(TooltipIndexPipeline pipeline, int total) {
        this.pipeline = pipeline;
        this.total = total;
    }

    public Step pump(BooleanSupplier hasTime, IntFunction<TooltipSearchSnapshot> extract) {
        return pump(hasTime, extract, 128);
    }

    public Step pump(BooleanSupplier hasTime, IntFunction<TooltipSearchSnapshot> extract, int targetSize) {
        int limit = Math.max(1, Math.min(128, targetSize));
        if (finished) {
            return new Step(0, false);
        }
        int processed = 0;
        if (!flushPending()) {
            return new Step(0, true);
        }
        while (cursor < total && (processed == 0 || hasTime.getAsBoolean())) {
            if (!pipeline.hasCapacity(chunkBytes)) {
                flush();
                return new Step(processed, true);
            }
            TooltipSearchSnapshot snapshot = extract.apply(cursor);
            if (snapshot.elementOrdinal() != cursor) {
                throw new IllegalStateException("Tooltip ordinal changed during extraction");
            }
            chunk.add(snapshot);
            long characters = 0;
            for (String text : snapshot.tooltipStrings()) {
                characters += text.length();
            }
            chunkCharacters += characters;
            chunkBytes += TooltipIndexPipeline.estimatedBytes(snapshot.tooltipStrings().size(), characters);
            TooltipIndexPipeline.Metrics metrics = pipeline.metrics();
            peakBytes = Math.max(peakBytes, metrics.bytes() + chunkBytes + 64);
            peakCharacters = Math.max(peakCharacters, metrics.characters() + chunkCharacters);
            cursor++;
            processed++;
            if (chunk.size() >= limit || chunkCharacters >= 262144 || chunkBytes >= 1024 * 1024) {
                if (!flush()) {
                    return new Step(processed, true);
                }
            }
        }
        if (!flush()) {
            return new Step(processed, true);
        }
        if (cursor == total) {
            finished = true;
            pipeline.closeInput();
        }
        return new Step(processed, false);
    }

    private boolean flush() {
        if (!chunk.isEmpty()) {
            pending = new TooltipIndexPipeline.Batch(chunk, chunkBytes + 64, chunkCharacters);
            chunk.clear();
            chunkBytes = 0;
            chunkCharacters = 0;
        }
        return flushPending();
    }

    private boolean flushPending() {
        if (pending != null) {
            if (!pipeline.offer(pending)) {
                return false;
            }
            pending = null;
        }
        return true;
    }

    public boolean finished() {
        return finished;
    }

    public long peakBytes() {
        return peakBytes;
    }

    public long peakCharacters() {
        return peakCharacters;
    }

    public void clear() {
        finished = true;
        chunk.clear();
        pending = null;
        chunkBytes = 0;
        chunkCharacters = 0;
    }

    public record Step(int processed, boolean backpressured) {}
}
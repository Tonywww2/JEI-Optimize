package com.tonywww.jeioptimize.platform.ui.client;

import mezz.jei.api.gui.drawable.IDrawable;
import net.minecraft.client.gui.GuiGraphics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Stands in for a recipe bookmark's category icon while the JEI runtime is unpublished.
 *
 * <p>JEI creates that icon while it lays out the bookmark list, and creating it reads the published
 * runtime. With asynchronous startup another mod can trigger that layout before publication, for example
 * by refreshing the bookmark list from a container screen right after the player rejoins a world. This
 * placeholder has the icon's size, draws nothing until the runtime is published, and then creates JEI's
 * own icon once.
 */
public final class JeiOptDeferredBookmarkIcon implements IDrawable {
    /** JEI draws every recipe bookmark icon in a 16 x 16 slot. */
    private static final int SIZE = 16;
    private static final Logger LOGGER = LoggerFactory.getLogger(JeiOptDeferredBookmarkIcon.class);
    private static final AtomicBoolean REPORTED = new AtomicBoolean();

    private final Supplier<IDrawable> factory;
    private final BooleanSupplier runtimePublished;
    private IDrawable icon;

    public JeiOptDeferredBookmarkIcon(Supplier<IDrawable> factory, BooleanSupplier runtimePublished) {
        this.factory = factory;
        this.runtimePublished = runtimePublished;
        if (REPORTED.compareAndSet(false, true)) {
            LOGGER.info("JEI laid out a recipe bookmark before its runtime was published; the bookmark icon is created on its first draw");
        }
    }

    @Override
    public int getWidth() {
        IDrawable resolved = icon;
        return resolved == null ? SIZE : resolved.getWidth();
    }

    @Override
    public int getHeight() {
        IDrawable resolved = icon;
        return resolved == null ? SIZE : resolved.getHeight();
    }

    @Override
    public void draw(GuiGraphics guiGraphics, int xOffset, int yOffset) {
        IDrawable resolved = resolve();
        if (resolved != null) {
            resolved.draw(guiGraphics, xOffset, yOffset);
        }
    }

    /** Returns JEI's icon once the runtime is published, creating it on the first call; {@code null} before that. */
    public IDrawable resolve() {
        IDrawable resolved = icon;
        if (resolved == null && runtimePublished.getAsBoolean()) {
            IDrawable created = factory.get();
            if (created != null && !(created instanceof JeiOptDeferredBookmarkIcon)) {
                icon = created;
                resolved = created;
            }
        }
        return resolved;
    }
}

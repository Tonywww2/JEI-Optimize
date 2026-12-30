package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.platform.mixin.accessor.JeiRuntimeAccessor;
import com.tonywww.jeioptimize.platform.ui.client.JeiOptDeferredBookmarkIcon;
import mezz.jei.api.gui.drawable.IDrawable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * JEI creates a recipe bookmark's category icon while it lays out the bookmark list, and creating the
 * icon reads the published runtime. During asynchronous startup another mod can trigger that layout
 * before publication, so the icon waits for the runtime instead of failing the layout.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.overlay.elements.RecipeBookmarkElement", remap = false)
public abstract class JeiRecipeBookmarkIconGuardMixin {
    @Shadow(remap = false)
    public abstract IDrawable createRenderOverlay();

    @Inject(
        method = "createRenderOverlay()Lmezz/jei/api/gui/drawable/IDrawable;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void jeiopt$deferIconUntilRuntimePublished(CallbackInfoReturnable<IDrawable> callback) {
        if (JeiRuntimeAccessor.jeiopt$getNullableRuntime() == null) {
            callback.setReturnValue(new JeiOptDeferredBookmarkIcon(
                this::createRenderOverlay,
                () -> JeiRuntimeAccessor.jeiopt$getNullableRuntime() != null
            ));
        }
    }
}

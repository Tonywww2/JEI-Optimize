package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.platform.index.client.JecSearchBuild;
import com.tonywww.jeioptimize.platform.index.client.JecTreeWriter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

import java.util.List;

/** Only the private tree is staged. Both JEC methods and JEI's removal wrapper run normally. */
@Pseudo
@Mixin(targets = "me.towdium.jecharacters.JechSearchStorage", remap = false)
public abstract class JecSearchStorageMixin implements JecSearchBuild.Target {
    @Unique private volatile JecTreeWriter.Route jet$treeRoute;

    @Override
    public boolean jet$attachSearchRoute(JecTreeWriter.Route route) {
        if (jet$treeRoute != null) return false;
        jet$treeRoute = route;
        return true;
    }

    @WrapOperation(method = "put(Ljava/lang/String;Ljava/lang/Object;)V", at = @At(value = "INVOKE",
        target = "Ldev/vfyjxf/phonin/search/TreeSearcher;put(Ljava/lang/String;Ljava/lang/Object;)V"),
        require = 1, allow = 1)
    private void jet$insert(@Coerce Object tree, String key, Object value, Operation<Void> original) {
        JecTreeWriter.Route route = jet$treeRoute;
        Object destination = route == null ? tree : route.write(key, value);
        if (destination != null) original.call(destination, key, value);
    }

    @WrapOperation(method = {
        "getSearchResults(Ljava/lang/String;Ljava/util/function/Consumer;)V",
        "getAllElements(Ljava/util/function/Consumer;)V"
    }, at = @At(value = "INVOKE",
        target = "Ldev/vfyjxf/phonin/search/TreeSearcher;search(Ljava/lang/String;)Ljava/util/List;"),
        require = 2, allow = 2)
    private List<?> jet$search(@Coerce Object tree, String query, Operation<List<?>> original) {
        JecTreeWriter.Route route = jet$treeRoute;
        return original.call(route == null ? tree : route.read(), query);
    }
}

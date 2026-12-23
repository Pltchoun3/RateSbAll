package fr.rate.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import fr.rate.MobWatch;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ne dessine pas les sea creatures que le joueur a choisi de cacher (elles restent là : on peut toujours les frapper). */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void rate$hideMob(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) Entity entity) {
        if (MobWatch.isHidden(entity)) cir.setReturnValue(false);
    }
}

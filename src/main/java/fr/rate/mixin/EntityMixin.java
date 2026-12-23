package fr.rate.mixin;

import fr.rate.MobWatch;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Un mob « brillant » prend la couleur de son équipe, blanche par défaut : ici, toujours celle du lootshare. */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true, require = 0)
    private void rate$color(CallbackInfoReturnable<Integer> cir) {
        int color = MobWatch.outline((Entity) (Object) this);
        if (color != 0) cir.setReturnValue(color & 0xFFFFFF);
    }
}

package fr.rate.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import fr.rate.MobWatch;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Couleur du contour lootshare, collé au modèle du mob. Priorité haute : passe après les autres mods qui colorent les mêmes mobs. */
@Mixin(value = EntityRenderer.class, priority = 2000)
public abstract class EntityRendererMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void rate$outline(CallbackInfo ci, @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) EntityRenderState state) {
        int color = MobWatch.outline(entity);
        if (color != 0) state.outlineColor = color;
        fr.rate.MobTint.mark(state, MobWatch.starred(entity));
        String count = MobWatch.counter(entity);
        if (count != null) fr.rate.NameTags.append(state, count);
    }
}

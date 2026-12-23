package fr.rate.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import fr.rate.MobWatch;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Note chaque clic du joueur (attaque ou capacité), même très court, pour le calcul du lootshare ; et allume le contour des mobs. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), require = 0)
    private void rate$attack(CallbackInfoReturnable<Boolean> cir) {
        MobWatch.clicked(false);
    }

    /** Le jeu ne dessine les contours que s'il y a au moins une entité « brillante » : celles de Rate en font partie. */
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true, require = 0)
    private void rate$glow(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) Entity entity) {
        if (MobWatch.outline(entity) != 0) cir.setReturnValue(true);
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), require = 0)
    private void rate$use(CallbackInfo ci) {
        MobWatch.clicked(true);
    }
}

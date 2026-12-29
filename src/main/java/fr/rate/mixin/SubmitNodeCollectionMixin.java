package fr.rate.mixin;

import fr.rate.MobTint;
import net.minecraft.client.renderer.SubmitNodeCollection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Les nombres de submitModel sont, dans l'ordre : lumière, superposition, teinte, contour. Seule la teinte change, jamais le contour. */
@Mixin(SubmitNodeCollection.class)
public abstract class SubmitNodeCollectionMixin {
    @ModifyVariable(method = "submitModel", at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private int rate$tint(int tint) {
        return MobTint.apply(tint);
    }
}

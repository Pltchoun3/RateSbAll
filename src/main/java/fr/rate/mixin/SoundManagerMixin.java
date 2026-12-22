package fr.rate.mixin;

import fr.rate.Sounds;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Tous les sons du jeu passent par SoundManager.play / playDelayed : Rate les note et peut les couper
 * ou les remplacer. On ne modifie que l'argument (le son), donc ça marche quel que soit le type de retour.
 */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {
    @ModifyVariable(method = {"play", "playDelayed"}, at = @At("HEAD"), argsOnly = true, require = 0)
    private SoundInstance rate$filterSound(SoundInstance sound) {
        return Sounds.filter(sound);
    }
}

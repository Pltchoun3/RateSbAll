package fr.rate.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import fr.rate.RateMod;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cache les messages de capture choisis, juste avant leur affichage : Rate et les autres mods les ont déjà lus,
 * donc rien n'est perdu dans les compteurs. Couvre les messages du serveur et ceux ajoutés par un autre mod.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Inject(method = {"addClientSystemMessage", "addServerSystemMessage"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void rate$hideCatch(CallbackInfo ci, @Local(argsOnly = true) Component message) {
        if (RateMod.hideInChat(message)) ci.cancel();
    }
}

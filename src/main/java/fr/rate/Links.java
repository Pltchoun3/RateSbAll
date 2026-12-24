package fr.rate;

import java.net.URI;

/** Ouvre une page dans le navigateur, seulement après un clic sur un bouton de Rate. */
public final class Links {
    static final String GITHUB = "https://github.com/Pltchoun3/RateSbAll", RELEASES = GITHUB + "/releases/latest", DISCORD = "https://discord.gg/Rrt2JNSypP";

    private Links() {}

    static void open(String url) {
        for (String name : new String[]{"net.minecraft.util.Util", "net.minecraft.Util"}) { // la classe a changé de place selon les versions
            try {
                Object platform = Class.forName(name).getMethod("getPlatform").invoke(null);
                platform.getClass().getMethod("openUri", URI.class).invoke(platform, URI.create(url));
                return;
            } catch (ReflectiveOperationException | RuntimeException e) {
                // essaie l'autre nom
            }
        }
        System.err.println("[Rate] Impossible d'ouvrir " + url);
    }
}

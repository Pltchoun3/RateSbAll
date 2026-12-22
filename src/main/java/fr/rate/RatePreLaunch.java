package fr.rate;

import fr.rate.core.OtherMods;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/** Avant l'initialisation de tous les mods : coupe les animations de drop des autres mods dans leurs réglages. */
public class RatePreLaunch implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        try {
            for (String l : OtherMods.apply(FabricLoader.getInstance().getConfigDir())) System.out.println("[Rate] " + l);
        } catch (Throwable t) {
            System.out.println("[Rate] animations des autres mods non modifiées : " + t); // ne doit jamais empêcher le jeu de démarrer
        }
    }
}

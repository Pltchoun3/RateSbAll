package fr.rate.core;

import java.util.List;

/** Sons de base de la pêche (sons de Minecraft dont on connaît le rôle). Les sons des sea creatures sont appris en jeu. */
public final class FishingSounds {
    private FishingSounds() {}

    public record Known(String id, String label) {}

    public static final List<Known> BASICS = List.of(
            new Known("minecraft:entity.fishing_bobber.throw", "Lancer de la canne"),
            new Known("minecraft:entity.fishing_bobber.splash", "Ça mord : le bouchon plonge"),
            new Known("minecraft:entity.fishing_bobber.retrieve", "Remonter la ligne"),
            new Known("minecraft:entity.generic.splash", "Éclaboussure"),
            new Known("minecraft:entity.experience_orb.pickup", "XP ramassée"),
            new Known("minecraft:entity.item.pickup", "Objet ramassé"),
            new Known("minecraft:block.lava.pop", "Bulles de lave"),
            new Known("minecraft:block.lava.ambient", "Lave (ambiance)"));

    public static String labelOf(String id) {
        for (Known k : BASICS) if (k.id().equals(id)) return k.label();
        return null;
    }
}

package fr.rate.core;

import java.util.List;

/**
 * Range un son dans une « action » lisible (lancer de la canne, attaques, dégâts, cri…),
 * d'après son id Minecraft. Sert à afficher les sons de ta canne, les tiens et ceux des créatures par action.
 */
public final class SoundActions {
    private SoundActions() {}

    /** Ordre d'affichage des actions. */
    public static final List<String> ORDER = List.of(
            "Lancer de la canne", "Ça mord", "Remonter la ligne", "Eau et éclaboussures",
            "XP ramassée", "Objet ramassé", "Attaques", "Dégâts", "Cri", "Mort", "Pas",
            "Récompenses", "Capacités et effets", "Blocs cassés et posés", "Interface et notifications", "Autres");

    /** @param creature vrai si la source est une créature (pas toi ni ta canne) */
    public static String actionOf(String id, boolean creature) {
        String s = id.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("fishing_bobber.throw")) return "Lancer de la canne";
        if (s.contains("fishing_bobber.splash")) return "Ça mord";
        if (s.contains("fishing_bobber.retrieve")) return "Remonter la ligne";
        if (s.contains("splash") || s.contains("swim") || s.contains("bubble")) return "Eau et éclaboussures";
        if (s.contains("experience_orb")) return "XP ramassée";
        if (s.contains("item.pickup")) return "Objet ramassé";
        if (s.contains(".attack") || s.contains(".shoot") || s.contains("arrow") || s.contains(".sweep") || s.contains("crit")) return "Attaques";
        if (s.contains(".hurt") || s.contains(".damage")) return "Dégâts";
        if (s.contains(".death")) return "Mort";
        if (creature && (s.contains(".ambient") || s.contains(".growl") || s.contains(".roar") || s.contains(".idle"))) return "Cri";
        if (s.contains(".step")) return "Pas";
        if (s.contains("block.") && (s.endsWith(".break") || s.endsWith(".hit") || s.endsWith(".place"))) return "Blocs cassés et posés";
        if (s.contains("levelup") || s.contains("toast") || s.contains("challenge")) return "Récompenses";
        if (s.contains("explode") || s.contains("firework") || s.contains("lightning") || s.contains("item.") || s.contains("totem")
                || s.contains("teleport") || s.contains("beacon")) return "Capacités et effets";
        if (s.contains("ui.") || s.contains("note_block") || s.contains("chest") || s.contains("villager") || s.contains("anvil")) {
            return "Interface et notifications";
        }
        return "Autres";
    }

    /** Nom court d'un son sous son action : "entity.player.attack.strong" → "player.attack.strong". */
    public static String shortName(String id) {
        String s = id.startsWith("minecraft:") ? id.substring(10) : id;
        return s.startsWith("entity.") ? s.substring(7) : s;
    }
}

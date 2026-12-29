package fr.rate.core;

import java.util.List;

/**
 * Alertes sonores de Rate : un son joué quand il se passe quelque chose (sea creature, double hook,
 * loot share, boss…). Chaque alerte a son son, son volume et sa hauteur, modifiables dans l'écran des sons.
 */
public final class Alerts {
    private Alerts() {}

    /** @param defaultSound son Minecraft par défaut (id) */
    public record Def(String key, String group, String label, String defaultSound, boolean defaultOn) {}

    public static final List<Def> ALL = List.of(
            new Def("fishing.cast", "Pêche", "Lancer de la canne", "minecraft:entity.fishing_bobber.throw", false),
            new Def("fishing.bite", "Pêche", "Ça mord (!!! au-dessus du bouchon)", "minecraft:block.note_block.pling", false),
            new Def("fishing.reel", "Pêche", "Remonter la ligne", "minecraft:entity.fishing_bobber.retrieve", false),
            new Def("fishing.sc.COMMON", "Pêche", "Sea creature commune", "minecraft:entity.fishing_bobber.splash", false),
            new Def("fishing.sc.UNCOMMON", "Pêche", "Sea creature peu commune", "minecraft:block.note_block.hat", false),
            new Def("fishing.sc.RARE", "Pêche", "Sea creature rare", "minecraft:block.note_block.bell", false),
            new Def("fishing.sc.EPIC", "Pêche", "Sea creature épique", "minecraft:block.note_block.chime", false),
            new Def("fishing.sc.LEGENDARY", "Pêche", "Sea creature légendaire", "minecraft:ui.toast.challenge_complete", true),
            new Def("fishing.sc.MYTHIC", "Pêche", "Sea creature mythique", "minecraft:entity.ender_dragon.growl", true),
            new Def("fishing.double_hook", "Pêche", "Double hook", "minecraft:block.note_block.pling", false),
            new Def("fishing.treasure.GOOD", "Pêche", "Good catch", "minecraft:entity.experience_orb.pickup", false),
            new Def("fishing.treasure.GREAT", "Pêche", "Great catch", "minecraft:entity.player.levelup", false),
            new Def("fishing.treasure.OUTSTANDING", "Pêche", "Outstanding catch", "minecraft:ui.toast.challenge_complete", true),
            new Def("fishing.trophy", "Pêche", "Trophy fish", "minecraft:block.amethyst_block.chime", false),
            new Def("fishing.party", "Pêche", "Sea creature de ta party", "minecraft:block.note_block.bell", true),
            new Def("cocoon", "Général", "Cocon (mob cocooned)", "minecraft:entity.silverfish.ambient", false),
            new Def("loot_share", "Général", "Loot share", "minecraft:entity.experience_orb.pickup", false),
            new Def("aura_lost", "Général", "Blaze armor : plus de lootshare", "minecraft:block.note_block.bass", true),
            new Def("rare_drop", "Général", "Drop rare (animation)", "minecraft:ui.toast.challenge_complete", true),
            new Def("dye_drop", "Général", "Drop de dye (animation)", "minecraft:item.totem.use", true),
            new Def("dye_firework", "Général", "Dye : feux d'artifice", "minecraft:entity.firework_rocket.blast", true),
            new Def("roulette_tick", "Slayer", "Roulette : chaque case qui passe", "minecraft:block.note_block.hat", true),
            new Def("mining", "Minage", "Alerte de minage (mineshaft, goblin, cold…)", "minecraft:block.note_block.pling", true),
            new Def("slayer.help", "Slayer", "Aide pendant le boss (laser, pilier, steak…)", "minecraft:block.note_block.pling", true),
            new Def("slayer.boss", "Slayer", "Boss tué", "minecraft:entity.player.levelup", false),
            new Def("slayer.fail", "Slayer", "Quête ratée", "minecraft:entity.villager.no", false),
            new Def("diana.Minos Inquisitor", "Diana", "Minos Inquisitor", "minecraft:entity.wither.spawn", false),
            new Def("diana.Manticore", "Diana", "Manticore", "minecraft:entity.ender_dragon.growl", false),
            new Def("diana.King Minos", "Diana", "King Minos", "minecraft:entity.ender_dragon.growl", false),
            new Def("diana.Sphinx", "Diana", "Sphinx", "minecraft:block.note_block.bell", false));

    public static Def def(String key) {
        for (Def d : ALL) if (d.key().equals(key)) return d;
        return null;
    }

    /** Réglage d'une alerte (créé avec les valeurs par défaut s'il n'existe pas). */
    public static RateConfig.Alert of(RateConfig cfg, String key) {
        RateConfig.Alert a = cfg.alerts.get(key);
        if (a != null) return a;
        Def d = def(key);
        a = new RateConfig.Alert();
        if (d != null) {
            a.enabled = d.defaultOn();
            a.sound = d.defaultSound();
            if (key.equals("roulette_tick") || key.equals("dye_firework")) a.volume = 60;
            if (key.equals("dye_drop")) a.volume = 70;
        }
        cfg.alerts.put(key, a);
        return a;
    }

    /** Sons Minecraft proposés pour les alertes et les remplacements. */
    public static final List<String> PRESETS = List.of(
            "minecraft:block.note_block.pling", "minecraft:block.note_block.bell", "minecraft:block.note_block.chime",
            "minecraft:block.note_block.harp", "minecraft:block.note_block.xylophone", "minecraft:block.note_block.hat",
            "minecraft:block.note_block.bit", "minecraft:block.note_block.banjo", "minecraft:block.note_block.flute",
            "minecraft:block.amethyst_block.chime", "minecraft:block.bell.use", "minecraft:block.anvil.land",
            "minecraft:entity.experience_orb.pickup", "minecraft:entity.player.levelup", "minecraft:ui.toast.challenge_complete",
            "minecraft:ui.button.click", "minecraft:entity.arrow.hit_player", "minecraft:entity.fishing_bobber.splash",
            "minecraft:entity.firework_rocket.blast", "minecraft:entity.firework_rocket.twinkle", "minecraft:item.totem.use",
            "minecraft:entity.ender_dragon.growl", "minecraft:entity.wither.spawn", "minecraft:entity.lightning_bolt.thunder",
            "minecraft:entity.villager.yes", "minecraft:entity.villager.no", "minecraft:entity.cat.ambient",
            "minecraft:entity.goat.screaming.ambient", "minecraft:block.beacon.activate", "minecraft:block.end_portal.spawn");
}

package fr.rate.core;

import java.util.Map;

/** Nom lisible d'un son du jeu : « entity.zombie_horse.hurt » → « Zombie Horse · blessé ». */
public final class SoundNames {
    private SoundNames() {}

    /** Familles de l'écran des sons. */
    public static final String MOB = "MOB", BLOCK = "BLOCK", YOU = "YOU", OTHER = "OTHER";

    private static final Map<String, String> WHO = Map.ofEntries(
            Map.entry("player", "Joueur"), Map.entry("generic", "Tout le monde"), Map.entry("hostile", "Monstre"), Map.entry("experience_orb", "XP"),
            Map.entry("item", "Objet"), Map.entry("arrow", "Flèche"), Map.entry("fishing_bobber", "Canne à pêche"), Map.entry("note_block", "Note de musique"),
            Map.entry("firework_rocket", "Feu d'artifice"), Map.entry("lightning_bolt", "Éclair"), Map.entry("chest", "Coffre"), Map.entry("anvil", "Enclume"),
            Map.entry("water", "Eau"), Map.entry("lava", "Lave"), Map.entry("portal", "Portail"), Map.entry("button", "Bouton"));

    private static final Map<String, String> DOES = Map.ofEntries(
            Map.entry("ambient", "cri au repos"), Map.entry("hurt", "blessé"), Map.entry("death", "meurt"), Map.entry("step", "pas"),
            Map.entry("splash", "plonge dans l'eau"), Map.entry("swim", "nage"), Map.entry("shoot", "tire"), Map.entry("burn", "brûle"),
            Map.entry("attack", "attaque"), Map.entry("weak", "coup faible"), Map.entry("strong", "coup fort"), Map.entry("crit", "coup critique"),
            Map.entry("sweep", "coup en balayant"), Map.entry("knockback", "coup qui repousse"), Map.entry("nodamage", "coup sans dégâts"),
            Map.entry("hit", "touché"), Map.entry("hit_player", "touche un joueur"), Map.entry("break", "cassé"), Map.entry("place", "posé"),
            Map.entry("fall", "chute"), Map.entry("small_fall", "petite chute"), Map.entry("big_fall", "grosse chute"), Map.entry("pickup", "ramassé"),
            Map.entry("throw", "lancé"), Map.entry("retrieve", "ramené"), Map.entry("open", "ouvert"), Map.entry("close", "fermé"),
            Map.entry("explode", "explosion"), Map.entry("teleport", "téléportation"), Map.entry("levelup", "niveau gagné"), Map.entry("burp", "rot"),
            Map.entry("eat", "mange"), Map.entry("drink", "boit"), Map.entry("growl", "grogne"), Map.entry("roar", "rugit"), Map.entry("flap", "bat des ailes"),
            Map.entry("jump", "saute"), Map.entry("squish", "rebondit"), Map.entry("click", "clic"), Map.entry("pop", "bulle"), Map.entry("extinguish", "s'éteint"),
            Map.entry("extinguish_fire", "s'éteint"), Map.entry("launch", "décolle"), Map.entry("blast", "éclate"), Map.entry("thunder", "tonnerre"),
            Map.entry("impact", "impact"), Map.entry("use", "utilisé"), Map.entry("land", "tombe au sol"), Map.entry("scream", "hurle"), Map.entry("angry", "en colère"),
            Map.entry("cast_spell", "lance un sort"), Map.entry("converted", "se transforme"), Map.entry("infect", "infecte"), Map.entry("equip", "équipé"),
            Map.entry("spawn", "apparaît"), Map.entry("activate", "activé"), Map.entry("deactivate", "désactivé"), Map.entry("fire", "feu"));

    public static String family(String id) {
        String s = bare(id);
        if (s.startsWith("entity.player.") || s.startsWith("entity.fishing_bobber.")) return YOU;
        if (s.startsWith("entity.experience_orb") || s.startsWith("entity.item.") || s.startsWith("entity.firework") || s.startsWith("entity.lightning")) return OTHER;
        return s.startsWith("entity.") ? MOB : s.startsWith("block.") && !s.contains("note_block") ? BLOCK : OTHER;
    }

    private static String bare(String id) {
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    private static String nice(String word) {
        StringBuilder b = new StringBuilder();
        for (String w : word.split("_")) if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }

    /** Nom lisible dans la langue de Rate. */
    public static String label(String id) {
        if (id == null) return "—";
        if (id.startsWith("file:")) return "♪ " + id.substring(5);
        String[] p = bare(id).split("\\.");
        if (p.length < 2) return nice(bare(id));
        int from = p[0].equals("entity") || p[0].equals("block") || p[0].equals("item") || p[0].equals("ui") ? 1 : 0;
        if (p.length - from < 2) return nice(p[from]);
        StringBuilder b = new StringBuilder(WHO.containsKey(p[from]) ? Lang.t(WHO.get(p[from])) : nice(p[from])).append(" · ");
        String last = p[p.length - 1];
        if (DOES.containsKey(last)) {
            // « attack.weak » : le dernier mot suffit ; les autres précisions sont gardées (« Cat · Purreow »)
            b.append(Lang.t(DOES.get(last)));
            for (int i = from + 1; i < p.length - 1; i++) if (!p[i].equals("attack")) b.append(" (").append(nice(p[i])).append(')');
        } else {
            for (int i = from + 1; i < p.length; i++) b.append(i > from + 1 ? " " : "").append(DOES.containsKey(p[i]) ? Lang.t(DOES.get(p[i])) : nice(p[i]).toLowerCase(java.util.Locale.ROOT));
        }
        return b.toString();
    }
}

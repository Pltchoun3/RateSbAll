package fr.rate.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sons qu'un mob peut faire, même s'il n'a encore rien dit devant toi : un « Sea Walker » est un zombie du jeu, donc il a les sons
 * du zombie. Le type de quelques mobs est connu d'avance, les autres sont appris quand tu les vois ({@link RateConfig#mobTypes}).
 */
public final class MobSounds {
    private MobSounds() {}

    private static final Map<String, String> KNOWN = Map.ofEntries(
            Map.entry("Sea Walker", "zombie"), Map.entry("Sea Archer", "skeleton"), Map.entry("Sea Leech", "silverfish"), Map.entry("Outpost Protector", "iron_golem"),
            Map.entry("Hub Guardian", "elder_guardian"), Map.entry("Water Hydra", "zombie"), Map.entry("Frog Man", "player"), Map.entry("Inkling", "glow_squid"),
            Map.entry("Scarecrow", "player"), Map.entry("Nightmare", "zombie_horse"), Map.entry("Werewolf", "player"), Map.entry("Phantom Fisher", "player"),
            Map.entry("Grim Reaper", "player"), Map.entry("Jumpin' Jack", "magma_cube"), Map.entry("Squid", "squid"), Map.entry("Sea Guardian", "guardian"),
            Map.entry("Rider of the Deep", "chicken"), Map.entry("Sea Witch", "witch"), Map.entry("Catfish", "cat"), Map.entry("Agarimoo", "cow"),
            Map.entry("Carrot King", "rabbit"), Map.entry("Oasis Sheep", "sheep"), Map.entry("Oasis Rabbit", "rabbit"), Map.entry("Banshee", "player"),
            Map.entry("Alligator", "player"), Map.entry("Dumpster Diver", "zombie"), Map.entry("Moogma", "cow"), Map.entry("Magma Slug", "magma_cube"),
            Map.entry("Pyroclastic Worm", "magma_cube"), Map.entry("Lava Flame", "blaze"), Map.entry("Fire Eel", "zombie"), Map.entry("Lava Leech", "silverfish"),
            Map.entry("Taurus", "pig"), Map.entry("Ragnarok", "horse"), Map.entry("Fireproof Witch", "witch"), Map.entry("Fried Chicken", "chicken"),
            Map.entry("Magma Pillar", "magma_cube"), Map.entry("Lava Blaze", "blaze"), Map.entry("Lava Pigman", "piglin"), Map.entry("Abyssal Miner", "player"),
            Map.entry("Frozen Steve", "player"), Map.entry("Grinch", "player"), Map.entry("Nutcracker", "zombie"), Map.entry("Yeti", "player"),
            Map.entry("Nurse Shark", "player"), Map.entry("Blue Shark", "player"), Map.entry("Tiger Shark", "player"), Map.entry("Great White Shark", "player"),
            Map.entry("Frog Prince", "slime"), Map.entry("Wetwing", "chicken"), Map.entry("Ent", "player"), Map.entry("Bogged", "bogged"), Map.entry("Stridersurfer", "strider"));

    /** Mobs qui parlent avec les sons d'un autre. */
    private static final Map<String, String> VOICE = Map.of("mooshroom", "cow", "cave_spider", "spider", "trader_llama", "llama");
    private static final List<String> PLAYER = List.of("hurt", "death", "attack.strong", "attack.weak", "attack.crit", "attack.sweep", "attack.knockback", "attack.nodamage", "splash", "swim");
    private static final List<String> USUAL = List.of("ambient", "hurt", "death", "step");

    /** « mooshroom » → « cow » : le type dont le mob a la voix. */
    public static String voice(String type) {
        return VOICE.getOrDefault(type, type);
    }

    /** Type de mob d'un son (« minecraft:entity.zombie.hurt » → « zombie »), ou null. */
    public static String typeOf(String id) {
        String s = id.startsWith("minecraft:") ? id.substring(10) : id;
        String[] p = s.split("\\.");
        return p.length >= 3 && p[0].equals("entity") ? p[1] : null;
    }

    /** @return true si on ne connaissait pas ce type */
    public static boolean learn(RateConfig cfg, String mob, String type) {
        if (mob == null || type == null || type.equals("armor_stand") || type.equals("fishing_bobber") || type.equals("item")) return false;
        if (type.equals(KNOWN.get(mob)) || type.equals(cfg.mobTypes.get(mob))) return false;
        cfg.mobTypes.put(mob, type);
        return true;
    }

    /** @param registry tous les sons du jeu, ou vide si on ne peut pas les lire */
    public static List<String> of(RateConfig cfg, String mob, Collection<String> registry) {
        Set<String> types = new LinkedHashSet<>(), out = new LinkedHashSet<>();
        if (cfg.mobTypes.get(mob) != null) types.add(voice(cfg.mobTypes.get(mob)));
        if (KNOWN.get(mob) != null) types.add(KNOWN.get(mob));
        for (String t : types) {
            String prefix = "minecraft:entity." + t + ".";
            if (t.equals("player")) {
                for (String s : PLAYER) out.add(prefix + s);
                continue;
            }
            int before = out.size();
            for (String id : registry) if (id.startsWith(prefix)) out.add(id);
            if (out.size() == before) for (String s : USUAL) out.add(prefix + s);
        }
        return new ArrayList<>(out);
    }
}

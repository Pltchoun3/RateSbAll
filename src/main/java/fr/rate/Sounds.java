package fr.rate;

import fr.rate.core.Alerts;
import fr.rate.core.RateConfig;
import fr.rate.core.SoundBook;
import fr.rate.core.SoundPlace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Gestionnaire de sons de Rate.
 * <ul>
 *   <li>Chaque son joué par le jeu passe par {@link #filter} (mixin sur SoundManager) : il est noté dans le
 *       {@link SoundBook} avec l'endroit où il a été entendu, puis coupé, remplacé ou réglé selon sa règle.</li>
 *   <li>Les alertes de Rate (sea creature, double hook, loot share…) jouent le son choisi par le joueur.</li>
 *   <li>Les sons importés (.ogg ou .wav dans config/rate/sounds) sont joués par {@link FilePlayer}.</li>
 * </ul>
 * Tout est client : rien n'est envoyé au serveur.
 */
public final class Sounds {
    static SoundBook book;
    /** Vrai pendant qu'on joue nos propres sons : ils ne passent pas par les règles. */
    private static boolean ours;
    static volatile String lastError;

    private Sounds() {}

    static void init() {
        book = new SoundBook(RateMod.dir.resolve("sounds_seen.json"));
        book.load();
        try {
            Files.createDirectories(folder());
        } catch (Exception ignored) {
            // dossier créé plus tard
        }
    }

    static Path folder() {
        return RateMod.dir.resolve("sounds");
    }

    private static RateConfig cfg() {
        return RateMod.config;
    }

    // ------------------------------------------------------------------ filtre (appelé par le mixin)

    /** @return le son à jouer à la place (le même s'il n'y a rien à changer) */
    public static SoundInstance filter(SoundInstance sound) {
        if (ours || sound == null || book == null || RateMod.config == null) return sound;
        try {
            String id = idOf(sound);
            if (id == null) return sound;
            boolean capture = cfg().soundCapture;
            boolean scoped = !cfg().mutedSources.isEmpty() || !cfg().sourceRules.isEmpty();
            String place = capture || scoped ? where() : "";
            boolean fishing = place.startsWith(SoundPlace.FISHING);
            String family = fr.rate.core.SoundNames.family(id);
            // chercher la source (scan des entités) seulement si utile : jamais pour un bloc hors de la pêche
            String source = (capture || scoped) && (fishing || !family.equals(fr.rate.core.SoundNames.BLOCK)) ? sourceNear(sound, fishing, fr.rate.core.MobSounds.typeOf(id)) : null;
            // clic, pièces, enclume… pendant qu'un menu est ouvert ; les mobs autour gardent leur lieu
            boolean menuSound = menu && (source == null || source.equals(YOU)) && (family.equals(fr.rate.core.SoundNames.OTHER) || family.equals(fr.rate.core.SoundNames.BLOCK));
            String shown = menuSound ? SoundPlace.MENUS : place;
            RateConfig.SoundRule r = cfg().ruleFor(id, source, fishing, shown);
            boolean locked = isTickable(sound); // sons qui suivent une entité (musique, élytres…) : on ne les touche pas
            boolean change = r != null && !r.isDefault() && !locked;
            if (capture) {
                book.record(id, category(sound), shown, fishing ? source : null, System.currentTimeMillis(), change);
                book.recordZone(shown, source, id);
            }
            if (!change) return sound;
            switch (r.mode) {
                case "MUTE" -> {
                    SoundInstance silent = instance(id, 1f, 0f);
                    return silent != null ? silent : sound;
                }
                case "REPLACE" -> {
                    String with = r.sound == null || r.sound.isEmpty() ? id : r.sound;
                    play(with, r.volume, r.pitch);
                    SoundInstance silent = instance(id, 1f, 0f);
                    return silent != null ? silent : sound;
                }
                default -> { // volume / hauteur modifiés
                    SoundInstance adjusted = instance(id, r.pitch / 100f, Math.min(1f, r.volume / 100f));
                    return adjusted != null ? adjusted : sound;
                }
            }
        } catch (Throwable t) {
            lastError = t.toString();
            return sound;
        }
    }

    /** Dernière chose faite et quand : la plus récente donne l'activité. */
    private static String did = null;
    private static long didAt;
    private static final long REMEMBER_MS = 90_000;
    private static volatile String current = SoundPlace.OTHER;
    private static volatile boolean menu;
    private static String lastIsland;
    private static long islandAt;

    /** Tu viens de pêcher, miner, récolter, couper du bois… */
    static void did(String activity) {
        did = activity;
        didAt = System.currentTimeMillis();
    }

    /** Deux fois par seconde : où tu es et ce que tu fais. */
    static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        menu = RateHud.inChest(mc);
        if (mc.player == null) return;
        String here = RateMod.tracker.area.get();
        if (here != null && !here.equals(lastIsland)) { // autre île : ce que tu faisais avant ne compte plus
            lastIsland = here;
            islandAt = now;
            did = null;
        }
        String act = RateMod.tracker.recentActivity(now, Math.min(15_000L, now - islandAt));
        RateConfig.Activity a = act == null ? null : cfg().activity(act);
        if (CastDetector.currentHook() != null) did(SoundPlace.FISHING);
        else if (a != null && a.id.equals("diana")) did(SoundPlace.DIANA);
        else if (a != null && "slayer".equals(a.group)) did(SoundPlace.SLAYER);
        String zone = SoundPlace.zone(ScoreboardReader.area), island = here, usual = SoundPlace.usual(zone, island);
        if (SoundPlace.DUNGEONS.equals(usual)) {
            current = SoundPlace.key(usual, zone);
            return;
        }
        String doing = did != null && now - didAt < REMEMBER_MS ? did : usual;
        // frapper un mob au Garden (un pest) ou dans une mine reste du farming ou du minage
        if (SoundPlace.COMBAT.equals(doing) && usual != null) doing = usual;
        if (doing == null) doing = SoundPlace.OTHER;
        // la pêche et les slayers gardent le nom de leur tracker : « Fishing · Hub », « Slayer · Sven »
        String last = RateMod.tracker.recentActivity(now, REMEMBER_MS);
        RateConfig.Activity t = last == null ? null : cfg().activity(last);
        if (t != null && (doing.equals(SoundPlace.FISHING) && "fishing".equals(t.group) || doing.equals(SoundPlace.SLAYER) && "slayer".equals(t.group))) zone = t.name;
        else if (zone.isEmpty() && island != null) zone = island;
        current = SoundPlace.key(doing, zone);
    }

    /** Île lue dans le Tab, ou null. */
    static String island() {
        return lastIsland;
    }

    /** Clé du lieu : « Farming · The Garden ». */
    static String where() {
        return current;
    }

    private static List<String> creatureNames;

    /** Source des sons du bouchon de ta canne. */
    public static final String ROD = "Ta canne";
    public static final String OTHERS = "Autres joueurs";
    /** Nom d'un mob au-dessus de sa tête : « [Lv15] Goblin 500/500❤ ». */
    private static final java.util.regex.Pattern MOB_TAG = java.util.regex.Pattern.compile("\\[Lv\\d+] (?:[^\\w\\s]+ )?(.+?) [\\d.,]+[kMB]?(?:/[\\d.,]+[kMB]?)?❤");
    /** Source des sons faits par toi (pas, dégâts…). */
    public static final String YOU = "Toi";

    /**
     * Qui a fait ce son : l'entité la plus proche de la position du son. Ton bouchon → {@link #ROD}, toi → {@link #YOU},
     * une sea creature → son nom, lu au-dessus du mob (« [Lv25] Sea Guardian 1,800❤ »). Null si on ne sait pas.
     */
    private static String sourceNear(SoundInstance sound, boolean fishing, String voice) {
        try {
            Object rel = getter(sound, "isRelative").invoke(sound);
            if (rel instanceof Boolean b && b) return null;
            double[] sp = {(double) getter(sound, "getX").invoke(sound),
                    (double) getter(sound, "getY").invoke(sound), (double) getter(sound, "getZ").invoke(sound)};
            if (creatureNames == null) {
                List<String> names = new ArrayList<>();
                for (fr.rate.core.FishingData.Location l : fr.rate.core.FishingData.get().locations) {
                    for (fr.rate.core.FishingData.Creature c : l.creatures) if (!names.contains(c.name)) names.add(c.name);
                }
                names.sort((a, b) -> b.length() - a.length()); // "Sea Emperor" avant "Sea"…
                creatureNames = names;
            }
            List<Object> all = EntityScan.entities(Minecraft.getInstance());
            Object best = null;
            double bestD = 2.5 * 2.5;
            Object same = null; // un mob qui a cette voix passe avant un autre plus proche
            double sameD = 4 * 4;
            for (Object e : all) {
                if (EntityScan.isArmorStand(e) || EntityScan.item(e) != null) continue;
                double[] p = EntityScan.pos(e);
                if (p == null) continue;
                double d = EntityScan.dist2(p, sp);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
                if (voice != null && d < sameD && voice.equals(fr.rate.core.MobSounds.voice(type(e)))) {
                    sameD = d;
                    same = e;
                }
            }
            if (same != null) best = same;
            if (best == null) return tagged(all, sp, fishing);
            String cls = best.getClass().getSimpleName();
            if (cls.contains("FishingHook") || cls.contains("Bobber")) return ROD;
            if (best == Minecraft.getInstance().player) return YOU;
            double[] bp = EntityScan.pos(best);
            List<String> candidates = new ArrayList<>();
            String own = EntityScan.name(best);
            if (own != null) candidates.add(own);
            for (Object e : all) { // nom porté par un armor stand juste au-dessus du mob
                if (!EntityScan.isArmorStand(e)) continue;
                double[] p = EntityScan.pos(e);
                if (p == null || Math.abs(p[0] - bp[0]) > 1.2 || Math.abs(p[2] - bp[2]) > 1.2 || p[1] < bp[1] - 0.5 || p[1] > bp[1] + 4) continue;
                String n = EntityScan.name(e);
                if (n != null) candidates.add(n);
            }
            for (String n : candidates) for (String c : creatureNames) if (n.contains(c)) {
                learn(c, best);
                return c;
            }
            if (fishing) return tagged(all, sp, true);
            for (String n : candidates) {
                java.util.regex.Matcher m = MOB_TAG.matcher(n);
                if (m.find()) {
                    learn(m.group(1), best);
                    return m.group(1);
                }
            }
            if (cls.contains("Player")) return OTHERS;
        } catch (Throwable ignored) {
            // pas de position : son d'interface
        }
        return null;
    }

    /** Mob fait d'armor stands, ou trop gros pour que le son parte de lui : le nom affiché le plus proche du son. */
    private static String tagged(List<Object> all, double[] at, boolean fishing) {
        String best = null;
        double bestD = Double.MAX_VALUE;
        for (Object e : all) {
            if (!EntityScan.isArmorStand(e)) continue;
            double[] p = EntityScan.pos(e);
            if (p == null || Math.abs(p[0] - at[0]) > 3 || Math.abs(p[2] - at[2]) > 3 || p[1] < at[1] - 1 || p[1] > at[1] + 6) continue;
            String n = EntityScan.name(e);
            if (n == null) continue;
            String who = null;
            for (String c : creatureNames) if (who == null && n.contains(c)) who = c;
            if (who == null && !fishing) {
                java.util.regex.Matcher m = MOB_TAG.matcher(n);
                if (m.find()) who = m.group(1);
            }
            double d = Math.hypot(p[0] - at[0], p[2] - at[2]);
            if (who != null && d < bestD) {
                bestD = d;
                best = who;
            }
        }
        return best;
    }

    /** « zombie », « iron_golem »… */
    static String type(Object entity) {
        try {
            Object t = getter(entity, "getType").invoke(entity);
            String d = String.valueOf(getter(t, "getDescriptionId").invoke(t));
            return d.substring(d.lastIndexOf('.') + 1);
        } catch (Throwable e) {
            return "";
        }
    }

    /** Retient quel mob du jeu se cache derrière ce nom. */
    static void learn(String mob, Object body) {
        String t = type(body);
        if (!t.isEmpty()) fr.rate.core.MobSounds.learn(cfg(), mob, t);
    }

    private static List<String> registry;

    /** Tous les sons du jeu, ou vide si on ne peut pas les lire. */
    static List<String> registry() {
        if (registry != null) return registry;
        List<String> out = new ArrayList<>();
        try {
            Object reg = Class.forName("net.minecraft.core.registries.BuiltInRegistries").getField("SOUND_EVENT").get(null);
            for (Object id : (java.util.Set<?>) Class.forName("net.minecraft.core.Registry").getMethod("keySet").invoke(reg)) out.add(id.toString());
            java.util.Collections.sort(out);
        } catch (Throwable t) {
            // liste courte : cri, blessé, mort, pas
        }
        return registry = out;
    }

    // ------------------------------------------------------------------ alertes

    /** Joue le son d'une alerte de Rate si elle est activée. */
    public static void alert(String key) {
        alert(key, 1);
    }

    /** @param pitch multiplie la hauteur réglée (le tic de la roulette monte vers la fin) */
    static void alert(String key, double pitch) {
        RateConfig.Alert a = Alerts.of(cfg(), key);
        if (!a.enabled || a.sound == null) return;
        int p = (int) Math.max(50, Math.min(200, Math.round(a.pitch * pitch)));
        Minecraft.getInstance().execute(() -> play(a.sound, a.volume, p));
    }

    // ------------------------------------------------------------------ lecture

    /** Joue un son : id Minecraft ("minecraft:block.note_block.pling") ou fichier ("file:alerte.ogg"). */
    public static void play(String sound, int volumePct, int pitchPct) {
        if (sound == null) return;
        if (sound.startsWith("file:")) {
            FilePlayer.play(folder().resolve(sound.substring(5)), volumePct / 100f, pitchPct / 100f);
            return;
        }
        SoundInstance inst = instance(sound, pitchPct / 100f, Math.min(1f, volumePct / 100f));
        if (inst == null) return;
        boolean was = ours;
        ours = true;
        try {
            Minecraft.getInstance().getSoundManager().play(inst);
        } catch (Throwable t) {
            lastError = t.toString();
        } finally {
            ours = was;
        }
    }

    /** Son non positionné (comme un son d'interface) pour cet id, ou null. */
    private static SoundInstance instance(String id, float pitch, float volume) {
        try {
            Class<?> evC = Class.forName("net.minecraft.sounds.SoundEvent");
            Class<?> idC = Class.forName("net.minecraft.resources.Identifier");
            Object rl = idC.getMethod("parse", String.class).invoke(null, id);
            Object ev = evC.getMethod("createVariableRangeEvent", idC).invoke(null, rl);
            Class<?> ssi = Class.forName("net.minecraft.client.resources.sounds.SimpleSoundInstance");
            for (Method m : ssi.getMethods()) {
                if (!m.getName().equals("forUI") || m.getParameterCount() != 3) continue;
                if (!m.getParameterTypes()[0].isInstance(ev)) continue;
                return (SoundInstance) m.invoke(null, ev, pitch, volume);
            }
        } catch (Throwable t) {
            lastError = t.toString();
        }
        return null;
    }

    // ------------------------------------------------------------------ infos sur un son

    private static final java.util.Map<String, Method> GETTERS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Méthode sans argument, mise en cache par classe (le filtre est appelé pour chaque son joué). */
    private static Method getter(Object o, String name) throws NoSuchMethodException {
        String key = o.getClass().getName() + "#" + name;
        Method m = GETTERS.get(key);
        if (m == null) {
            m = o.getClass().getMethod(name);
            GETTERS.put(key, m);
        }
        return m;
    }

    static String idOf(SoundInstance s) {
        for (String g : new String[]{"getIdentifier", "getLocation", "getId"}) {
            try {
                Object v = getter(s, g).invoke(s);
                if (v != null) return v.toString();
            } catch (Throwable ignored) {
                // suivant
            }
        }
        return null;
    }

    private static String category(SoundInstance s) {
        try {
            Object src = getter(s, "getSource").invoke(s);
            return src == null ? null : src.toString().toLowerCase(Locale.ROOT);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Class<?> tickable;

    private static boolean isTickable(SoundInstance s) {
        try {
            if (tickable == null) tickable = Class.forName("net.minecraft.client.resources.sounds.TickableSoundInstance");
            return tickable.isInstance(s);
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------ fichiers importés

    /** Fichiers .ogg / .wav du dossier config/rate/sounds, sous la forme "file:nom.ogg". */
    static List<String> files() {
        List<String> out = new ArrayList<>();
        try (var stream = Files.list(folder())) {
            stream.filter(p -> {
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                return n.endsWith(".ogg") || n.endsWith(".wav");
            }).sorted().forEach(p -> out.add("file:" + p.getFileName()));
        } catch (Exception ignored) {
            // dossier absent
        }
        return out;
    }

    /** Ouvre le dossier des sons dans l'explorateur. */
    static boolean openFolder() {
        Path dir = folder();
        try {
            Files.createDirectories(dir);
        } catch (Exception ignored) {
            // tant pis
        }
        try { // 26.3
            Class.forName("com.mojang.blaze3d.Blaze3D").getMethod("openPath", Path.class).invoke(null, dir);
            return true;
        } catch (Throwable ignored) {
            // 26.2 : ancienne méthode
        }
        try {
            Class<?> util = Class.forName("net.minecraft.util.Util");
            Object platform = util.getMethod("getPlatform").invoke(null);
            for (Method m : platform.getClass().getMethods()) {
                if (m.getParameterCount() != 1) continue;
                if (m.getName().equals("openPath") && m.getParameterTypes()[0] == Path.class) {
                    m.invoke(platform, dir);
                    return true;
                }
                if (m.getName().equals("openFile") && m.getParameterTypes()[0] == java.io.File.class) {
                    m.invoke(platform, dir.toFile());
                    return true;
                }
            }
        } catch (Throwable ignored) {
            // méthode suivante
        }
        try {
            java.awt.Desktop.getDesktop().open(dir.toFile());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Nom lisible : "block.note_block.pling", "alerte.ogg". */
    static String label(String sound) {
        if (sound == null) return "—";
        if (sound.startsWith("file:")) return "♪ " + sound.substring(5);
        return sound.startsWith("minecraft:") ? sound.substring(10) : sound;
    }
}

package fr.rate;

import net.minecraft.client.Minecraft;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lit les lignes du scoreboard (à droite de l'écran) pour connaître le tier du boss de slayer en cours,
 * ex. "Sven Packmaster IV". Tout passe par la réflexion : si l'API du scoreboard change, on ne lit rien
 * et le tier estimé avec l'XP de la quête reste utilisé.
 */
final class ScoreboardReader {
    private static final Pattern BOSS = Pattern.compile(
            "(Revenant Horror|Atoned Horror|Tarantula Broodfather|Sven Packmaster|Voidgloom Seraph|Inferno Demonlord|Riftstalker Bloodfiend|Bloodfiend)\\s+([IVX]+)\\b");
    private static final Map<String, String> ACTIVITY = Map.of(
            "Revenant Horror", "revenant", "Atoned Horror", "revenant", "Tarantula Broodfather", "tarantula",
            "Sven Packmaster", "sven", "Voidgloom Seraph", "voidgloom", "Inferno Demonlord", "inferno",
            "Riftstalker Bloodfiend", "riftstalker", "Bloodfiend", "riftstalker");

    private ScoreboardReader() {}

    /** Zone actuelle lue dans le scoreboard (ligne "⏣ Village"), ou null. */
    static volatile String area;
    /** Toutes les lignes du scoreboard (sans couleurs), lues à la dernière seconde. */
    static volatile List<String> lastLines = List.of();

    /** Appelé une fois par seconde. */
    static void scan(Minecraft mc) {
        String found = null;
        List<String> clean = new ArrayList<>();
        for (String line : lines(mc)) {
            // le pack de ressources d'Hypixel remplace parfois ⏣ par son propre symbole : clean() l'effacerait
            String c = fr.rate.core.Tracker.clean(line.replace('\uE067', '⏣'));
            clean.add(c);
            int i = c.indexOf('⏣');
            if (i < 0) i = c.indexOf('ф'); // zone du Rift
            if (i >= 0 && found == null) found = c.substring(i + 1).trim();
        }
        area = found;
        lastLines = clean;
        for (String line : lines(mc)) {
            Matcher m = BOSS.matcher(fr.rate.core.Tracker.clean(line));
            if (m.find()) {
                RateMod.tracker.setTier(ACTIVITY.get(m.group(1)), m.group(2));
                return;
            }
        }
    }

    /** Lignes du scoreboard de droite (préfixe + nom + suffixe de chaque équipe). */
    static List<String> lines(Minecraft mc) {
        List<String> out = new ArrayList<>();
        try {
            Object level = mc.getClass().getField("level").get(mc);
            if (level == null) return out;
            Object sb = level.getClass().getMethod("getScoreboard").invoke(level);
            Class<?> slotC = Class.forName("net.minecraft.world.scores.DisplaySlot");
            Object sidebar = slotC.getField("SIDEBAR").get(null);
            Object objective = call(sb, "getDisplayObjective", sidebar);
            if (objective == null) return out;
            Object entries = call(sb, "listPlayerScores", objective);
            if (!(entries instanceof Collection<?> list)) return out;
            for (Object e : list) {
                String owner = String.valueOf(e.getClass().getMethod("owner").invoke(e));
                Object team = call(sb, "getPlayersTeam", owner);
                String text = owner;
                if (team != null) {
                    Object prefix = team.getClass().getMethod("getPlayerPrefix").invoke(team);
                    Object suffix = team.getClass().getMethod("getPlayerSuffix").invoke(team);
                    text = str(prefix) + owner + str(suffix);
                }
                out.add(text);
            }
        } catch (Throwable ignored) {
            // API différente : pas de lecture du scoreboard
        }
        return out;
    }

    private static Object call(Object target, String name, Object arg) throws Exception {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(arg)) {
                return m.invoke(target, arg);
            }
        }
        return null;
    }

    private static String str(Object component) {
        if (component == null) return "";
        try {
            return String.valueOf(component.getClass().getMethod("getString").invoke(component));
        } catch (Throwable t) {
            return "";
        }
    }
}

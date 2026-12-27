package fr.rate.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compte dans le chat les tentatives des dyes qui ne viennent pas d'un tracker : dés, visiteurs, pests, arbres,
 * Superpairs, Kuudra, Bedrock Chests et animaux de Trevor. Compteurs gardés dans {@link RateConfig#dyeCounts}.
 */
public final class DyeChat {
    private DyeChat() {}

    private static final Pattern DICE = Pattern.compile("^Your (High Class )?Archfiend Dice rolled a \\d");
    private static final Pattern VISITOR = Pattern.compile("^OFFER ACCEPTED with .+ \\((UNCOMMON|RARE|LEGENDARY|MYTHIC|SPECIAL)\\)$");
    private static final Pattern PEST = Pattern.compile("^You received [\\d,]+x .+ for killing an? (.+?)!$");
    private static final Pattern TREE = Pattern.compile("^You helped cut [\\d.]+% of the (Fig|Mangrove|Helix) Tree\\.$");
    private static final Pattern TREVOR = Pattern.compile("^\\[NPC] Trevor: You can find your (\\w+) animal");
    private static final Pattern PAIRS = Pattern.compile("Superpairs \\((\\w+)\\)");
    private static final Pattern FLOOR = Pattern.compile("The Catacombs \\((M\\d)\\)"), CROESUS = Pattern.compile("^Master .*Floor (V|VII)$");
    private static final Pattern KUUDRA = Pattern.compile("Kuudra's Hollow \\(T(\\d)\\)");

    private static final Pattern BLOOM = Pattern.compile("RARE (?:CROP|DROP)! .+ \\(\\+([\\d.,]+)([^)]*)\\)");

    private static String animal, pairs, floor, kuudra;
    private static long pairsAt, floorAt;

    /** Étage du donjon en cours (« M7 »), ou null. */
    public static String floor(long now) {
        return now - floorAt < 60_000 ? floor : null;
    }

    /** Titre du menu ouvert : palier des Superpairs, étage chez Croesus. */
    public static void onTitle(String title, long now) {
        String t = Tracker.clean(title);
        Matcher m = PAIRS.matcher(t);
        if (m.find()) {
            pairs = m.group(1);
            pairsAt = now;
        }
        m = CROESUS.matcher(t);
        if (m.find()) {
            floor = "V".equals(m.group(1)) ? "M5" : "M7";
            floorAt = now;
        }
    }

    /** Lignes du scoreboard : étage du donjon et tier de Kuudra en cours. */
    public static void onBoard(List<String> lines, long now) {
        for (String l : lines) {
            Matcher m = FLOOR.matcher(l);
            if (m.find()) {
                floor = m.group(1);
                floorAt = now;
            }
            m = KUUDRA.matcher(l);
            if (m.find()) kuudra = m.group(1);
        }
    }

    /** @return le compteur augmenté, ou null */
    public static String onMessage(String raw, RateConfig cfg, long now) {
        String msg = Tracker.clean(raw), key = null;
        Matcher m = BLOOM.matcher(msg);
        if (m.find() && !m.group(2).contains("Magic Find") && (msg.contains("RARE CROP!") || m.group(2).indexOf(0xE02B) >= 0)) {
            cfg.overbloom = DyeCalc.overbloom = Double.parseDouble(m.group(1).replace(",", ""));
        }
        m = DICE.matcher(msg);
        if (m.find()) key = m.group(1) == null ? "dice:ARCHFIEND" : "dice:HIGH";
        else if ((m = VISITOR.matcher(msg)).find()) key = "visitor:" + m.group(1);
        else if ((m = PEST.matcher(msg)).find()) key = "mob:" + m.group(1);
        else if ((m = TREE.matcher(msg)).find()) key = "tree:" + m.group(1);
        else if ((m = TREVOR.matcher(msg)).find()) animal = m.group(1).toUpperCase(java.util.Locale.ROOT);
        else if (msg.startsWith("Killing the animal rewarded you") && animal != null) {
            key = "trapper:" + animal;
            animal = null;
        } else if (msg.equals("You claimed the Superpairs rewards!") && pairs != null && now - pairsAt < 180_000) {
            key = "pairs:" + pairs;
            pairs = null;
        } else if (msg.startsWith("BEDROCK CHEST REWARDS") && floor != null && now - floorAt < 60_000) key = "chest:" + floor;
        else if (msg.startsWith("PAID CHEST REWARDS") && kuudra != null) key = "kuudra:" + kuudra;
        if (key == null || !known(key)) return null;
        cfg.dyeCounts.merge(key, 1L, Long::sum);
        return key;
    }

    private static List<String> keys;

    /** Seules les tentatives qui servent à une dye sont gardées. */
    private static boolean known(String key) {
        if (keys == null) {
            List<String> k = new ArrayList<>();
            for (DyeCalc.Dye d : DyeCalc.dyes()) for (DyeCalc.Source s : d.sources()) k.add(s.counterKey());
            keys = k;
        }
        return keys.contains(key);
    }
}

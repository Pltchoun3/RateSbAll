package fr.rate.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** « Party > [MVP+] Hescong: I caught a Hub Guardian! » : une sea creature annoncée par quelqu'un de ta party (tous les mods). */
public final class SpawnCalls {
    private SpawnCalls() {}

    /** @param rarity COMMON… MYTHIC */
    public record Call(String creature, String rarity, String player) {}

    private static final Pattern PARTY = Pattern.compile("^Party > (?:[^\\w\\[]+ ?)?(?:\\[[^\\]]+\\] )?(\\w{1,16})[^:]*: (.+)$");
    private static final Pattern SPAWN = Pattern.compile("(?i)\\b(?:spawned|caught|surfaced|reeled in|fished up)\\b");
    private static final Pattern NOT = Pattern.compile("(?i)cocoon|killed|dead|died|\\?|rare drop|dropped|\\bif\\b|\\bwhen\\b");
    private static List<FishingData.Creature> longest;

    public static Call parse(String raw) {
        Matcher m = PARTY.matcher(Tracker.clean(raw));
        if (!m.find() || !SPAWN.matcher(m.group(2)).find() || NOT.matcher(m.group(2)).find()) return null;
        FishingData.Creature c = creature(m.group(2));
        return c == null ? null : new Call(c.name, c.rarity, m.group(1));
    }

    private static synchronized FishingData.Creature creature(String text) {
        if (longest == null) {
            List<FishingData.Creature> l = new ArrayList<>();
            for (FishingData.Location p : FishingData.get().locations) l.addAll(p.creatures);
            l.sort((a, b) -> b.name.length() - a.name.length());
            longest = l;
        }
        String t = text.toLowerCase(Locale.ROOT);
        for (FishingData.Creature c : longest) {
            String n = c.name.toLowerCase(Locale.ROOT);
            int i = t.indexOf(n);
            if (i >= 0 && (i == 0 || !Character.isLetter(t.charAt(i - 1)))) return c;
        }
        return null;
    }
}

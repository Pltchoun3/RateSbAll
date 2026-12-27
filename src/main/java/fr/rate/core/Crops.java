package fr.rate.core;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Cultures mûres cassées, pour la Wild Strawberry Dye. */
public final class Crops {
    private Crops() {}

    public static final String KEY = "man:Wild Strawberry Dye:Mature crop";
    private static final Set<String> BLOCKS = Set.of("wheat", "carrots", "potatoes", "nether_wart", "cocoa", "sugar_cane", "cactus", "melon", "pumpkin",
            "carved_pumpkin", "red_mushroom", "brown_mushroom", "sunflower", "rose_bush");
    private static final Pattern STATE = Pattern.compile("minecraft:(\\w+)}?(?:\\[(.*)])?");

    /** @param state bloc cassé, comme l'écrit le jeu : « Block{minecraft:wheat}[age=7] » */
    public static boolean mature(String state) {
        Matcher m = STATE.matcher(state);
        if (!m.find() || !BLOCKS.contains(m.group(1))) return false;
        if (m.group(1).equals("sugar_cane") || m.group(1).equals("cactus")) return true; // leur âge ne dit pas s'ils sont mûrs
        return m.group(2) == null || !(',' + m.group(2) + ',').contains(",age=0,");
    }

    public static boolean here(String area) {
        return area != null && (area.contains("Garden") || area.contains("Farming Islands"));
    }
}

package fr.rate.core;

import java.util.regex.Pattern;

/** Reconnaît les menus de rangement par leur titre. */
public final class Menus {
    private Menus() {}

    // "Ender Chest (1/9)", "Jumbo Backpack (Slot #3)", "Storage", "Large Chest", "Grand coffre", "Personal Vault", "Inferno Minion IV"…
    private static final Pattern STORAGE = Pattern.compile(
            "\\b(chest|coffre|backpack|storage|vault|barrel|tonneau|shulker|hopper|entonnoir)\\b|\\bminion [ivx]+$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Coffre, enderchest, sac à dos ou minion : les HUD de Rate s'y cachent pour laisser la place. */
    public static boolean isStorage(String title) {
        return title != null && STORAGE.matcher(title.replaceAll("§.", "").trim()).find();
    }
}

package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** Dans l'inventaire : corriger à la main les objets de la session en cours (− et +), y compris ceux que Rate n'a pas vus. */
final class LootEditor {
    private static final int W = 214, ROW = 14, ROWS = 11, HEAD = 34;

    static boolean open;
    private static String activity;
    /** Ordre figé à l'ouverture : une ligne ne bouge pas sous la souris quand on change son nombre. */
    private static List<String> items = List.of();
    private static int scroll, x, y, h;

    private LootEditor() {}

    static void toggle() {
        open = !open;
        activity = null;
    }

    static boolean over(double mx, double my) {
        return open && mx >= x && mx < x + W && my >= y && my < y + h;
    }

    static void scroll(double amount) {
        scroll -= (int) Math.signum(amount) * 3;
    }

    private static void load(Session s, RateConfig.Activity a) {
        activity = s.activity;
        scroll = 0;
        List<String> got = new ArrayList<>();
        for (String i : s.drops.keySet()) if (a.isLoot(i)) got.add(i);
        got.sort(java.util.Comparator.comparingDouble(i -> -Math.max(0, RateMod.prices.price(i)) * s.drops.getOrDefault(i, 0L)));
        TreeSet<String> rest = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        rest.addAll(a.knownLoot);
        got.forEach(rest::remove);
        items = new ArrayList<>(got); // ce que tu as déjà d'abord, puis tout le reste par ordre alphabétique
        items.addAll(rest);
    }

    static void draw(Ui ui, GuiGraphicsExtractor g, Font font, RateHud.Placed loot, int screenW, int screenH) {
        List<Session> sessions = RateMod.tracker.openSessions();
        if (loot == null || sessions.isEmpty()) open = false;
        if (!open) return;
        Session s = null;
        for (Session o : sessions) if (o.activity.equals(activity)) s = o;
        if (s == null) s = sessions.get(sessions.size() - 1);
        RateConfig.Activity a = RateMod.config.activity(s.activity);
        if (a == null) {
            open = false;
            return;
        }
        if (!s.activity.equals(activity)) load(s, a);

        int rows = Math.max(1, Math.min(Math.min(ROWS, items.size()), (screenH - HEAD - 8) / ROW));
        h = HEAD + rows * ROW + 4;
        x = loot.x() + loot.w() + 14;
        if (x + W > screenW) x = loot.x() - W - 4;
        x = Math.max(0, Math.min(x, screenW - W));
        y = Math.max(0, Math.min(loot.y(), screenH - h));
        scroll = Math.max(0, Math.min(scroll, items.size() - rows));

        ui.area(x, y, W, h, () -> {}); // rien ne traverse le panneau
        Ui.round(g, x, y, W, h, 0xFF121620);
        Ui.outline(g, x, y, W, h, Ui.ACCENT);
        g.text(font, Lang.t("Objets · ") + a.name, x + 6, y + 6, Ui.ACCENT, false);
        ui.button(x + W - 16, y + 3, 13, 13, "", false, () -> open = false);
        HudLines.cross(g, x + W - 12, y + 7, 0xFFFF5555);
        if (sessions.size() > 1) { // Diana et pêche en même temps, par exemple
            String next = sessions.get((sessions.indexOf(s) + 1) % sessions.size()).activity;
            ui.button(x + W - 74, y + 3, 54, 13, Lang.t("Suivant"), false, () -> activity = next.equals(activity) ? activity : pick(next));
        }
        g.text(font, Lang.t("Lignes dans le HUD"), x + 6, y + 21, Ui.MUTED, false);
        RateConfig cfg = RateMod.config;
        stepper(ui, g, font, y + 18, String.valueOf(cfg.hudMaxItems), cfg.hudMaxItems > 1, d -> {
            cfg.hudMaxItems = Math.max(1, Math.min(30, cfg.hudMaxItems + d));
            RateMod.saveConfig();
        });
        g.fill(x + 4, y + HEAD - 2, x + W - 4, y + HEAD - 1, Ui.BORDER);

        String id = s.activity;
        Session shown = RateHud.sessionScope() ? RateHud.VIEW.view("loot", s) : s; // même nombre que dans la colonne
        for (int i = 0; i < rows; i++) {
            String item = items.get(i + scroll);
            long n = shown.drops.getOrDefault(item, 0L);
            int ry = y + HEAD + i * ROW;
            if (ui.hover(x + 2, ry, W - 4, ROW)) g.fill(x + 2, ry, x + W - 2, ry + ROW, Ui.CARD_HOVER);
            g.text(font, (n > 0 ? RateMod.prices.rarityCode(item) : "§8") + Ui.ellipsis(font, item, W - 84), x + 6, ry + 3, 0xFFFFFFFF, false);
            stepper(ui, g, font, ry + 1, n > 0 ? "§f" + n : "§80", n > 0, d -> RateMod.tracker.adjustDrop(id, item, d));
        }
        if (items.size() > rows) {
            int track = rows * ROW, th = Math.max(8, track * rows / items.size());
            int ty = y + HEAD + (track - th) * scroll / Math.max(1, items.size() - rows);
            g.fill(x + W - 3, ty, x + W - 1, ty + th, Ui.BORDER_HOVER);
        }
    }

    private static String pick(String id) {
        items = List.of();
        for (Session s : RateMod.tracker.openSessions()) if (s.activity.equals(id)) load(s, RateMod.config.activity(id));
        return id;
    }

    /** « − 12 + » au bout d'une ligne. */
    private static void stepper(Ui ui, GuiGraphicsExtractor g, Font font, int by, String n, boolean canLess, java.util.function.IntConsumer change) {
        int right = x + W - 6;
        if (canLess) ui.button(right - 66, by, 15, 12, "−", false, () -> change.accept(-1));
        g.text(font, n, right - 33 - font.width(n) / 2, by + 2, Ui.TEXT, false);
        ui.button(right - 15, by, 15, 12, "+", false, () -> change.accept(1));
    }
}

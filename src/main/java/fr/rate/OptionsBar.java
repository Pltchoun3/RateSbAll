package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * Petite barre d'options du HUD dans l'inventaire : portée, tri, nombre d'objets, reset, et ce qui a été retiré.
 * Un clic sur la portée ou le tri passe au choix suivant. Taille et place réglables dans l'éditeur (/rate edit).
 */
final class OptionsBar {
    private static final String[] SCOPES = {"SESSION", "EVENT", "TOTAL"}, SCOPE_NAMES = {"Session", "Événement", "Total"};
    private static final String[] SORTS = {"VALUE", "COUNT", "RARE"}, SORT_NAMES = {"Plus cher", "Plus drop", "Plus rare"};
    private static final int H = 13, GAP = 2, STEP = 14, NUM = 16;

    private OptionsBar() {}

    /** Contrôles en coordonnées de la barre (avant mise à l'échelle). */
    private static final Ui UI = new Ui();
    private static int x, y;
    private static float scale = 1;
    private static long confirmUntil;
    /** Explication du bouton survolé. */
    static String tip;

    /** Place de la barre. {@code up} : la 2e ligne va au-dessus. */
    record Spot(int x, int y, int w, int h, int full, boolean up) {
        boolean contains(double mx, double my) {
            int top = up ? y - (full - h) : y;
            return mx >= x && mx < x + w && my >= top && my < top + full;
        }
    }

    private static int widest(Font font, String... names) {
        int w = 0;
        for (String n : names) w = Math.max(w, font.width(Lang.t(n)));
        return w + 8;
    }

    private static int resetW(Font font) {
        return widest(font, "Reset", Lang.t("Sûr ?"));
    }

    private static int width(Font font) {
        return 1 + widest(font, SCOPE_NAMES) + GAP + widest(font, SORT_NAMES) + GAP + STEP + NUM + STEP + GAP + resetW(font) + 1;
    }

    private static List<String> off() {
        List<String> off = new ArrayList<>();
        for (String k : RateConfig.HUD_PARTS) if (!RateMod.config.hudPart(k).enabled) off.add(k);
        return off;
    }

    /** Place choisie dans l'éditeur, sinon sous toutes les parties qu'elle recouvrirait, sinon au-dessus. */
    static Spot spot(Font font, List<RateHud.Placed> parts, int screenW, int screenH) {
        RateConfig cfg = RateMod.config;
        float s = cfg.barScale;
        int w = Math.round(width(font) * s), h = Math.round(H * s);
        int full = h + (cfg.hudHidden.isEmpty() && cfg.hudPlaces.isEmpty() && off().isEmpty() ? 0 : Math.round((H + 1) * s));
        if (cfg.barX >= 0 && cfg.barY >= 0) {
            int fx = Math.max(0, Math.min(cfg.barX, screenW - w)), fy = Math.max(0, Math.min(cfg.barY, screenH - h));
            return new Spot(fx, fy, w, h, full, fy + full > screenH);
        }
        boolean empty = parts.isEmpty();
        int bx = Math.max(0, Math.min(empty ? cfg.hudX : parts.get(0).x(), screenW - w));
        int top = empty ? cfg.hudY : Integer.MAX_VALUE, bottom = empty ? cfg.hudY : 0;
        for (RateHud.Placed p : parts) {
            if (p.x() >= bx + w || p.x() + p.w() <= bx) continue;
            top = Math.min(top, InventoryHud.top(p));
            bottom = Math.max(bottom, InventoryHud.bottom(p));
        }
        int by = bottom + 3;
        if (by + full > screenH && top - 3 - full >= 0) return new Spot(bx, top - 3 - h, w, h, full, true);
        return new Spot(bx, Math.max(0, Math.min(by, screenH - full)), w, h, full, false); // au pire : tout en bas
    }

    /** Aucun contrôle cliquable (barre non dessinée). */
    static void hide(GuiGraphicsExtractor g, Font font) {
        tip = null;
        UI.begin(g, font, -1, -1);
        UI.end();
    }

    static boolean click(double mx, double my) {
        return UI.click((mx - x) / scale, (my - y) / scale);
    }

    /** @param lines lignes masquées ; null dans l'éditeur (simple aperçu, sans 2e ligne) */
    static void draw(GuiGraphicsExtractor g, Font font, Spot sp, int mouseX, int mouseY, HudLines lines) {
        RateConfig cfg = RateMod.config;
        x = sp.x();
        y = sp.y();
        scale = cfg.barScale;
        tip = null;
        UI.begin(g, font, (int) Math.floor((mouseX - x) / scale), (int) Math.floor((mouseY - y) / scale));
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        Ui.round(g, 0, 0, width(font), H, 0xE6121620);

        int cx = 1, w = widest(font, SCOPE_NAMES);
        int scope = indexOf(SCOPES, cfg.hudScope), sort = indexOf(SORTS, cfg.hudLootSort);
        chip(cx, 1, w, Lang.t(SCOPE_NAMES[scope]), false, Lang.t("Période affichée · clic : ") + Lang.t(SCOPE_NAMES[(scope + 1) % 3]), () -> cfg.hudScope = SCOPES[(scope + 1) % 3]);
        cx += w + GAP;
        w = widest(font, SORT_NAMES);
        chip(cx, 1, w, Lang.t(SORT_NAMES[sort]), false, Lang.t("Tri du loot · clic : ") + Lang.t(SORT_NAMES[(sort + 1) % 3]), () -> cfg.hudLootSort = SORTS[(sort + 1) % 3]);
        cx += w + GAP;
        chip(cx, 1, STEP, "−", false, Lang.t("Moins d'objets"), () -> cfg.hudMaxItems = Math.max(1, cfg.hudMaxItems - 1));
        String n = String.valueOf(cfg.hudMaxItems);
        g.text(font, n, cx + STEP + (NUM - font.width(n)) / 2 + 1, 3, Ui.TEXT, false);
        chip(cx + STEP + NUM, 1, STEP, "+", false, Lang.t("Plus d'objets"), () -> cfg.hudMaxItems = Math.min(30, cfg.hudMaxItems + 1));
        cx += STEP + NUM + STEP + GAP;
        boolean confirm = System.currentTimeMillis() < confirmUntil; // remise à zéro en deux clics
        chip(cx, 1, resetW(font), confirm ? Lang.t("§cSûr ?") : "Reset", confirm, Lang.t("Remettre la session à zéro"), () -> {
            if (System.currentTimeMillis() < confirmUntil) {
                RateMod.resetSessions();
                confirmUntil = 0;
            } else {
                confirmUntil = System.currentTimeMillis() + 3000;
            }
        });
        if (lines != null) restoreRow(g, font, sp.up() ? -H - 1 : H + 1, lines);
        g.pose().popMatrix();
        UI.end();
    }

    /** Ce qui a été retiré, à remettre d'un clic. Rien n'est affiché si rien ne manque. */
    private static void restoreRow(GuiGraphicsExtractor g, Font font, int ry, HudLines lines) {
        RateConfig cfg = RateMod.config;
        List<String> off = off();
        int n = cfg.hudHidden.size();
        if (n == 0) lines.open = false;
        int cx = 1;
        for (String k : off) {
            String name = HudLines.partName(k);
            int w = font.width("+ " + name) + 8;
            chip(cx, ry + 1, w, "+ " + name, false, Lang.t("Remettre la partie « ") + name + " »", () -> cfg.hudPart(k).enabled = true);
            cx += w + GAP;
        }
        if (n > 0) {
            String label = n + (n > 1 ? Lang.t(" masquées") : Lang.t(" masquée"));
            int w = font.width(label) + 8;
            chip(cx, ry + 1, w, label, lines.open, Lang.t("Lignes masquées : choisir lesquelles remettre"), () -> lines.open = !lines.open);
            cx += w + GAP;
        }
        if (!cfg.hudPlaces.isEmpty()) {
            int w = font.width(Lang.t("Ordre d'origine")) + 8;
            chip(cx, ry + 1, w, Lang.t("Ordre d'origine"), false, Lang.t("Remettre à leur place les lignes déplacées (") + cfg.hudPlaces.size() + ")", () -> cfg.hudPlaces.clear());
            cx += w + GAP;
        }
        if (lines.canUndo()) chip(cx, ry + 1, font.width(Lang.t("Annuler")) + 8, Lang.t("Annuler"), false, Lang.t("Remettre la dernière ligne masquée"), () -> lines.restore(lines.last));
    }

    private static void chip(int cx, int cy, int w, String label, boolean active, String help, Runnable action) {
        if (UI.hover(cx, cy, w, H - 2)) tip = help;
        UI.button(cx, cy, w, H - 2, label, active, () -> {
            action.run();
            RateMod.saveConfig();
        });
    }

    private static int indexOf(String[] arr, String v) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(v)) return i;
        return 0;
    }
}

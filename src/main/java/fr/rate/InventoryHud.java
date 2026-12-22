package fr.rate;

import fr.rate.core.RateConfig;
import fr.rate.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/**
 * Quand un inventaire / menu est ouvert : le HUD des rates est dessiné par-dessus l'écran,
 * avec une barre d'options cliquable (portée, tri des loots, nombre d'objets).
 */
final class InventoryHud {
    private static final Ui UI = new Ui();
    private static final String[] SCOPES = {"SESSION", "EVENT", "TOTAL"};
    private static final String[] SORTS = {"VALUE", "COUNT", "RARE"};

    private InventoryHud() {}

    static void render(GuiGraphicsExtractor g, int mouseX, int mouseY, int screenW, int screenH) {
        RateConfig cfg = RateMod.config;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        UI.begin(g, font, mouseX, mouseY);
        if (!cfg.hudEnabled || !RateHud.active() || RateHud.inChest(mc)) { // dans un coffre, ou rien en cours : ni HUD ni barre d'options
            UI.end();
            return;
        }

        RateHud.drawParts(g, false, true, false);
        List<RateHud.Placed> parts = RateHud.lastPlaced;
        boolean empty = parts.isEmpty();
        // barre d'options sous la première partie du HUD (au-dessus s'il n'y a pas la place)
        int x = empty ? cfg.hudX : parts.get(0).x(), y = empty ? cfg.hudY : parts.get(0).y();
        int hudH = 0;
        for (RateHud.Placed p : parts) if (p.x() == x) hudH = Math.max(hudH, p.y() - y + p.h());
        int bw = 482, bh = 22;
        int by = y + hudH + 3;
        if (by + bh > screenH) by = Math.max(0, y - bh - 3);
        int bx = Math.max(0, Math.min(x, screenW - bw));
        Ui.round(g, bx, by, bw, bh, 0xE6121620);
        Ui.outline(g, bx, by, bw, bh, Ui.BORDER);

        int scope = indexOf(SCOPES, cfg.hudScope);
        UI.segmented(bx + 3, by + 3, 180, new String[]{"Session", "Événement", "Total"}, scope, i -> {
            cfg.hudScope = SCOPES[i];
            RateMod.saveConfig();
        });
        int sort = indexOf(SORTS, cfg.hudLootSort);
        UI.segmented(bx + 187, by + 3, 180, new String[]{"Plus cher", "Plus drop", "Plus rare"}, sort, i -> {
            cfg.hudLootSort = SORTS[i];
            RateMod.saveConfig();
        });
        int sx = bx + 371;
        UI.icon(sx, by + 3, "−", () -> {
            cfg.hudMaxItems = Math.max(1, cfg.hudMaxItems - 1);
            RateMod.saveConfig();
        });
        String n = String.valueOf(cfg.hudMaxItems);
        g.text(font, n, sx + 25 - font.width(n) / 2, by + 7, Ui.TEXT, false);
        UI.icon(sx + 34, by + 3, "+", () -> {
            cfg.hudMaxItems = Math.min(30, cfg.hudMaxItems + 1);
            RateMod.saveConfig();
        });
        // remise à zéro de la session en cours (deux clics)
        boolean confirm = System.currentTimeMillis() < confirmUntil;
        UI.button(sx + 56, by + 3, 52, 16, confirm ? "§cSûr ?" : "Reset", confirm, () -> {
            if (System.currentTimeMillis() < confirmUntil) {
                RateMod.resetSessions();
                confirmUntil = 0;
            } else {
                confirmUntil = System.currentTimeMillis() + 3000;
            }
        });

        if (!empty) g.text(font, "§8molette sur le HUD : faire défiler le loot", bx + 4, by + bh + 3, Ui.FAINT, true);
        UI.end();
    }

    private static long confirmUntil;

    /**
     * Molette sur le HUD : fait défiler le loot des mobs, ou les trésors si la souris est sur leur partie.
     * @return true si la molette a été utilisée par le HUD.
     */
    static boolean scroll(double mx, double my, double amount) {
        RateConfig cfg = RateMod.config;
        RateHud.Placed hit = null;
        for (RateHud.Placed p : RateHud.lastPlaced) {
            if (p.key().equals("loot") && mx >= p.x() && mx < p.x() + p.w() && my >= p.y() && my < p.y() + p.h()) hit = p;
        }
        if (!cfg.hudEnabled || !RateHud.active() || hit == null || RateHud.inChest(Minecraft.getInstance())) return false;
        RateHud.Layout l = hit.layout();
        // ligne survolée (coordonnées avant mise à l'échelle)
        float lx = (float) ((mx - hit.x()) / hit.scale()), ly = (float) ((my - hit.y()) / hit.scale());
        int lineH = Minecraft.getInstance().font.lineHeight + 1;
        boolean treasure = false;
        for (RateHud.Piece p : l.pieces()) {
            if (p.lines().isEmpty() || !p.lines().get(0).contains("Loot")) continue;
            int tIdx = p.lines().indexOf("§6§lTrésors");
            int row = (int) ((ly - p.dy()) / lineH);
            if (lx >= p.dx() - 6 && tIdx > 0 && row >= tIdx) treasure = true;
        }
        int step = amount > 0 ? -1 : 1;
        int max = Math.max(1, cfg.hudMaxItems);
        if (treasure) {
            RateHud.treasureScroll = clamp(RateHud.treasureScroll + step, fr.rate.core.Stats.lastTreasureSize - max);
        } else {
            RateHud.lootScroll = clamp(RateHud.lootScroll + step, fr.rate.core.Stats.lastLootSize - max);
        }
        return true;
    }

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(v, Math.max(0, max)));
    }

    /** @return true si le clic a touché une option (il ne doit alors pas atteindre l'inventaire). */
    static boolean click(double x, double y) {
        return RateMod.config.hudEnabled && RateHud.active() && !RateHud.inChest(Minecraft.getInstance()) && UI.click(x, y);
    }

    private static int indexOf(String[] arr, String v) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(v)) return i;
        return 0;
    }
}

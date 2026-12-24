package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/**
 * Quand un inventaire / menu est ouvert : le HUD des rates est dessiné par-dessus l'écran,
 * avec une barre d'options cliquable (portée, tri des loots, nombre d'objets). Chaque partie se modifie sur place :
 * petite barre au-dessus (déplacer, taille) et croix au bout de chaque ligne, comme dans l'éditeur.
 */
final class InventoryHud {
    private static final Ui UI = new Ui();

    private static final HudLines LINES = new HudLines();
    private static String objects() {
        return Lang.t("± Objets");
    }

    /** Déplacer, −, +, pause, remise à zéro. */
    private static final int ICONS = 5;
    private static String resetKey;
    private static long resetUntil;
    private static final int STRIP_H = 11, STRIP_B = 12;

    /** Partie en cours de déplacement (null = aucune), et où elle a été attrapée. */
    private static String dragKey;
    /** Ligne en cours de déplacement. */
    private static final RowDrag ROW = new RowDrag();
    private static int grabX, grabY, mouseX, mouseY;
    /** Le clic en cours a été pris par le HUD : son relâchement ne doit pas atteindre l'inventaire (sinon l'objet tenu serait jeté). */
    private static boolean pressed;

    private InventoryHud() {}

    /** Bouton de souris relâché. @return true si le clic venait du HUD */
    static boolean release() {
        boolean mine = pressed;
        pressed = false;
        if (ROW.held() && ROW.release(RateHud.lastPlaced, mouseX, mouseY)) RateMod.saveConfig();
        if (dragKey != null) {
            dragKey = null;
            RateMod.saveConfig();
        }
        return mine;
    }

    /** Nouvel écran ouvert : rien en cours. */
    static void reset() {
        ROW.cancel();
        release();
        LINES.open = false;
        LootEditor.open = false;
    }

    private static void drag(int screenW, int screenH) {
        if (dragKey == null) return;
        for (RateHud.Placed p : RateHud.lastPlaced) {
            if (!p.key().equals(dragKey)) continue;
            RateConfig cfg = RateMod.config;
            RateConfig.HudPart part = cfg.hudPart(dragKey);
            part.x = Math.max(0, Math.min(mouseX - grabX, screenW - p.w()));
            part.y = Math.max(0, Math.min(mouseY - grabY, screenH - p.h()));
            if (dragKey.equals("general")) {
                cfg.hudX = part.x;
                cfg.hudY = part.y;
            }
        }
    }

    private static final String BOX = "Whale Box";

    /** Une session de pêche affichée a de quoi fabriquer au moins une boîte. */
    private static boolean craftable() {
        for (fr.rate.core.Session s : RateHud.shown()) if (fr.rate.core.BaitCraft.possible(s.drops) > 0) return true;
        return false;
    }

    /** Boutons d'une partie : déplacer, plus petit, plus grand. Au-dessus d'elle, ou en dessous si elle touche le haut. */
    private static void strip(GuiGraphicsExtractor g, Font font, RateHud.Placed p, int screenW) {
        boolean loot = p.key().equals("loot");
        int objW = loot ? font.width(objects()) + 8 : 0, boxW = loot && craftable() ? font.width(BOX) + 8 : 0;
        int w = STRIP_B * ICONS + 2 + objW + boxW, x = Math.max(0, Math.min(p.x(), screenW - w)), y = stripBelow(p) ? p.y() + p.h() + 1 : p.y() - STRIP_H - 1;
        boolean moving = p.key().equals(dragKey);
        Ui.round(g, x, y, w, STRIP_H, 0xE6121620);
        Ui.outline(g, x, y, w, STRIP_H, moving ? Ui.ACCENT : Ui.BORDER);
        RateConfig.HudPart part = RateMod.config.hudPart(p.key());
        String name = HudLines.partName(p.key());
        for (int i = 0; i < ICONS; i++) {
            int bx = x + 1 + i * STRIP_B, cx = bx + STRIP_B / 2, cy = y + STRIP_H / 2;
            boolean over = dragKey == null && UI.hover(bx, y, STRIP_B, STRIP_H) || moving && i == 0;
            if (over) g.fill(bx, y + 1, bx + STRIP_B, y + STRIP_H - 1, 0xFF3A4358);
            boolean paused = RateHud.VIEW.paused(p.key()), sure = p.key().equals(resetKey) && System.currentTimeMillis() < resetUntil;
            int c = i >= 3 && !RateHud.sessionScope() ? Ui.FAINT : i == 3 && paused || i == 4 && sure ? 0xFFFF5555 : over ? 0xFFFFFFFF : Ui.TEXT;
            switch (i) {
                case 0 -> { // croix de déplacement
                    g.fill(cx - 3, cy, cx + 4, cy + 1, c);
                    g.fill(cx, cy - 3, cx + 1, cy + 4, c);
                    g.fill(cx - 2, cy - 1, cx - 1, cy + 2, c);
                    g.fill(cx + 2, cy - 1, cx + 3, cy + 2, c);
                    g.fill(cx - 1, cy - 2, cx + 2, cy - 1, c);
                    g.fill(cx - 1, cy + 2, cx + 2, cy + 3, c);
                }
                case 1 -> g.fill(cx - 2, cy, cx + 3, cy + 1, c);
                case 2 -> {
                    g.fill(cx - 2, cy, cx + 3, cy + 1, c);
                    g.fill(cx, cy - 2, cx + 1, cy + 3, c);
                }
                case 3 -> {
                    if (paused) for (int k = 0; k < 4; k++) g.fill(cx - 2 + k, cy - 3 + k, cx - 1 + k, cy + 4 - k, c); // ▶ reprendre
                    else { // pause
                        g.fill(cx - 2, cy - 3, cx, cy + 4, c);
                        g.fill(cx + 1, cy - 3, cx + 3, cy + 4, c);
                    }
                }
                default -> { // flèche qui tourne
                    g.fill(cx - 2, cy - 3, cx + 1, cy - 2, c);
                    g.fill(cx - 3, cy - 2, cx - 2, cy + 3, c);
                    g.fill(cx - 2, cy + 3, cx + 3, cy + 4, c);
                    g.fill(cx + 3, cy, cx + 4, cy + 3, c);
                    g.fill(cx + 1, cy - 4, cx + 2, cy - 1, c);
                    g.fill(cx + 2, cy - 3, cx + 3, cy - 2, c);
                }
            }
            if (over && !moving) tip = switch (i) {
                case 0 -> Lang.t("Glisser pour déplacer « ") + name + " »";
                case 1 -> Lang.t("Plus petit (") + Math.round(part.scale * 100) + " %)";
                case 2 -> Lang.t("Plus grand (") + Math.round(part.scale * 100) + " %)";
                case 3 -> !RateHud.sessionScope() ? Lang.t("Pause : seulement avec la période « Session »") : paused ? Lang.t("Reprendre « ") + name + " »" : Lang.t("Mettre « ") + name + Lang.t(" » en pause");
                default -> !RateHud.sessionScope() ? Lang.t("Reset : seulement avec la période « Session »") : sure ? Lang.t("Reclique pour confirmer") : Lang.t("Remettre « ") + name + Lang.t(" » à zéro (l'historique est gardé)");
            };
        }
        if (loot) { // corriger les objets à la main
            int ox = x + 1 + STRIP_B * ICONS;
            boolean over = dragKey == null && UI.hover(ox, y, objW, STRIP_H);
            if (over || LootEditor.open) g.fill(ox, y + 1, ox + objW, y + STRIP_H - 1, LootEditor.open ? Ui.ACCENT_BG : 0xFF3A4358);
            g.text(font, objects(), ox + 4, y + 2, LootEditor.open ? Ui.ACCENT : Ui.TEXT, false);
            if (over) tip = Lang.t("Ajouter ou retirer des objets à la main");
            UI.area(ox, y, objW, STRIP_H, LootEditor::toggle);
            if (boxW > 0) { // compter ou non le craft des Whale Box
                int wx = ox + objW;
                boolean craft = RateMod.config.whaleBoxCraft, hover = dragKey == null && UI.hover(wx, y, boxW, STRIP_H);
                if (hover || craft) g.fill(wx, y + 1, wx + boxW, y + STRIP_H - 1, craft ? Ui.ACCENT_BG : 0xFF3A4358);
                g.text(font, BOX, wx + 4, y + 2, craft ? Ui.ACCENT : Ui.MUTED, false);
                if (hover) tip = craft ? Lang.t("Craft des Whale Box compté · clic : garder les ingrédients") : Lang.t("Craft des Whale Box ignoré · clic : le compter");
                UI.area(wx, y, boxW, STRIP_H, () -> {
                    RateMod.config.whaleBoxCraft = !RateMod.config.whaleBoxCraft;
                    RateMod.saveConfig();
                });
            }
        }
        UI.area(x + 1, y, STRIP_B, STRIP_H, () -> {
            dragKey = p.key();
            grabX = mouseX - p.x();
            grabY = mouseY - p.y();
        });
        UI.area(x + 1 + STRIP_B, y, STRIP_B, STRIP_H, () -> scale(part, -0.1f));
        UI.area(x + 1 + STRIP_B * 2, y, STRIP_B, STRIP_H, () -> scale(part, 0.1f));
        UI.area(x + 1 + STRIP_B * 3, y, STRIP_B, STRIP_H, () -> {
            if (RateHud.sessionScope()) RateHud.VIEW.togglePause(p.key(), RateMod.tracker.openSessions());
        });
        UI.area(x + 1 + STRIP_B * 4, y, STRIP_B, STRIP_H, () -> {
            if (!RateHud.sessionScope()) return;
            if (p.key().equals(resetKey) && System.currentTimeMillis() < resetUntil) {
                RateHud.VIEW.reset(p.key(), RateMod.tracker.openSessions());
                resetKey = null;
            } else {
                resetKey = p.key();
                resetUntil = System.currentTimeMillis() + 3000;
            }
        });
    }

    private static String tip;

    /** Haut et bas d'une partie, avec ses boutons. */
    static int top(RateHud.Placed p) {
        return p.y() - (stripBelow(p) ? 0 : STRIP_H + 1);
    }

    static int bottom(RateHud.Placed p) {
        return p.y() + p.h() + (stripBelow(p) ? STRIP_H + 1 : 0);
    }

    private static boolean stripBelow(RateHud.Placed p) {
        return p.y() < STRIP_H + 1;
    }

    private static void scale(RateConfig.HudPart part, float by) {
        part.scale = Math.round(Math.max(0.5f, Math.min(3f, part.scale + by)) * 10f) / 10f;
        RateMod.saveConfig();
    }

    static void render(GuiGraphicsExtractor g, int mx, int my, int screenW, int screenH) {
        mouseX = mx;
        mouseY = my;
        tip = null;
        RateConfig cfg = RateMod.config;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        UI.begin(g, font, mouseX, mouseY);
        OptionsBar.hide(g, font);
        if (!cfg.hudEnabled || !RateHud.active() || RateHud.inChest(mc)) { // la barre d'options reste dans ton inventaire
            UI.end();
            return;
        }

        drag(screenW, screenH);
        RateHud.drawParts(g, false, true, false);
        List<RateHud.Placed> parts = RateHud.lastPlaced;
        boolean empty = parts.isEmpty();
        for (RateHud.Placed p : parts) strip(g, font, p, screenW);
        if (dragKey != null) { // pendant un déplacement : rien d'autre que le HUD
            UI.end();
            return;
        }
        if (ROW.moving()) {
            ROW.render(g, font, parts, mouseX, mouseY, false);
            UI.end();
            return;
        }
        OptionsBar.Spot bar = OptionsBar.spot(font, parts, screenW, screenH);
        boolean overBar = bar.contains(mouseX, mouseY), overList = LINES.overList(mouseX, mouseY) || LootEditor.over(mouseX, mouseY);
        // avant la barre et la liste : elles passent par-dessus les croix
        ROW.render(g, font, parts, mouseX, mouseY, tip != null || overList || overBar);
        LINES.crosses(UI, g, font, parts, mouseX, mouseY, tip != null || overList || overBar, screenW, RateMod::saveConfig);
        OptionsBar.draw(g, font, bar, overList ? -9999 : mouseX, mouseY, LINES);
        if (OptionsBar.tip != null) tip = OptionsBar.tip;
        if (LINES.open) {
            int barTop = bar.up() ? bar.y() - (bar.full() - bar.h()) : bar.y(), barEnd = barTop + bar.full();
            boolean above = barEnd + 170 > screenH && barTop > 170;
            LINES.list(UI, g, font, Math.min(bar.x(), Math.max(0, screenW - HudLines.LIST_W)), above ? barTop - 2 : barEnd + 2, above, mouseX, mouseY, RateMod::saveConfig);
        }

        RateHud.Placed loot = null;
        for (RateHud.Placed p : parts) if (p.key().equals("loot")) loot = p;
        LootEditor.draw(UI, g, font, loot, screenW, screenH);
        if (LootEditor.over(mouseX, mouseY)) tip = null;

        String t = tip != null ? tip : LINES.hint;
        if (t != null) { // explication du bouton survolé, à côté de la souris
            int tw = font.width(t) + 8, tx = Math.max(0, Math.min(mouseX + 8, screenW - tw)), ty = mouseY >= 18 ? mouseY - 17 : mouseY + 10;
            Ui.round(g, tx, ty, tw, 13, 0xF8121620);
            Ui.outline(g, tx, ty, tw, 13, Ui.BORDER_HOVER);
            g.text(font, t, tx + 4, ty + 3, Ui.TEXT, false);
        }
        UI.end();
    }

    /**
     * Molette sur le HUD : fait défiler le loot des mobs, ou les trésors si la souris est sur leur partie.
     * @return true si la molette a été utilisée par le HUD.
     */
    static boolean scroll(double mx, double my, double amount) {
        RateConfig cfg = RateMod.config;
        if (cfg.hudEnabled && RateHud.active() && !RateHud.inChest(Minecraft.getInstance()) && (LootEditor.over(mx, my) || LINES.overList(mx, my))) {
            if (LootEditor.over(mx, my)) LootEditor.scroll(amount);
            else LINES.scroll(amount);
            return true;
        }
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
            int tIdx = p.lines().indexOf(Lang.t("§6§lTrésors"));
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

    /** Une ligne se glisse vers une autre place ; le titre d'une colonne déplace toute la colonne. */
    private static boolean grab(double x, double y) {
        if (ROW.press(RateHud.lastPlaced, x, y)) return true;
        RateHud.Placed p = RowDrag.titleAt(RateHud.lastPlaced, x, y);
        if (p == null) return false;
        dragKey = p.key();
        grabX = (int) x - p.x();
        grabY = (int) y - p.y();
        return true;
    }

    /** @return true si le clic a touché une option (il ne doit alors pas atteindre l'inventaire). */
    static boolean click(double x, double y) {
        mouseX = (int) x;
        mouseY = (int) y;
        pressed = RateMod.config.hudEnabled && RateHud.active() && !RateHud.inChest(Minecraft.getInstance()) 
                && (!LINES.overList(x, y) && !LootEditor.over(x, y) && OptionsBar.click(x, y) || UI.click(x, y) || grab(x, y));
        return pressed;
    }
}

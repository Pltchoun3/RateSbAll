package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Stats;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Croix au bout des lignes du HUD et liste des lignes masquées : dans l'éditeur et dans l'inventaire. */
final class HudLines {
    static final int LIST_W = 230;
    private static final int CROSS_W = 9, LIST_ROW = 15, LIST_MAX = 9;

    /** Dernière ligne masquée (bouton Annuler) ; explication de la croix survolée. */
    String last, hint;
    boolean open;
    private int listX, listY, listH, listScroll;

    boolean canUndo() {
        return last != null && RateMod.config.hudHidden.contains(last);
    }

    void restore(String key) {
        RateMod.config.hudHidden.remove(key);
    }

    boolean overList(double mx, double my) {
        return open && mx >= listX && mx < listX + LIST_W && my >= listY && my < listY + listH;
    }

    void scroll(double amount) {
        listScroll -= (int) Math.signum(amount);
    }

    /** Une petite croix au bout de chaque ligne, toutes alignées : clic = la ligne disparaît. */
    void crosses(Ui ui, GuiGraphicsExtractor g, Font font, List<RateHud.Placed> parts, int mouseX, int mouseY,
                 boolean blocked, int screenW, Runnable changed) {
        hint = null;
        for (RateHud.Placed p : parts) {
            float lineH = RateHud.lineHeight() * p.scale();
            for (RateHud.Piece piece : p.layout().pieces()) {
                for (int i = 0; i < piece.lines().size(); i++) {
                    String key = piece.keys().get(i);
                    boolean part = "part".equals(key);
                    if (key == null) continue;
                    int cx = Math.min(p.x() + Math.round((piece.dx() + piece.width()) * p.scale()), screenW - CROSS_W);
                    int y0 = Math.round(p.y() + piece.dy() * p.scale() + i * lineH) - 1, y1 = Math.round(p.y() + piece.dy() * p.scale() + (i + 1) * lineH) - 1;
                    boolean over = !blocked && mouseX >= cx && mouseX < cx + CROSS_W && mouseY >= y0 && mouseY < y1;
                    if (over) {
                        g.fill(p.x(), y0, p.x() + p.w(), y1, 0x50FF4040);
                        g.fill(cx, y0, cx + CROSS_W, y1, 0xFFD03030);
                    } else {
                        g.fill(cx + 1, y0, cx + CROSS_W, y1, 0xD0121620);
                    }
                    cross(g, cx + (CROSS_W - 5) / 2, y0 + (y1 - y0 - 5) / 2, over ? 0xFFFFFFFF : 0xFFFF5555);
                    if (part) {
                        if (over) hint = Lang.t("Retirer toute la partie ") + partName(p.key());
                        ui.area(cx, y0, CROSS_W, y1 - y0, () -> {
                            RateMod.config.hudPart(p.key()).enabled = false; // se rallume avec l'interrupteur du même nom
                            changed.run();
                        });
                    } else {
                        String hidden = Stats.hideKey(piece.activity(), key);
                        if (over) hint = Lang.t("Retirer « ") + Stats.hiddenName(hidden) + " » (" + Stats.hiddenGroup(hidden) + ")";
                        ui.area(cx, y0, CROSS_W, y1 - y0, () -> {
                            RateMod.config.hudHidden.add(hidden);
                            last = hidden;
                            changed.run();
                        });
                    }
                }
            }
        }
    }

    /** Une croix de 5 pixels. */
    static void cross(GuiGraphicsExtractor g, int x, int y, int color) {
        for (int k = 0; k < 5; k++) {
            g.fill(x + k, y + k, x + k + 1, y + k + 1, color);
            g.fill(x + 4 - k, y + k, x + 5 - k, y + k + 1, color);
        }
    }

    static String partName(String key) {
        return switch (key) {
            case "mobs" -> "Mobs";
            case "loot" -> "Loot";
            default -> Lang.t("Général");
        };
    }

    /** Liste des lignes masquées, au-dessus (ou au-dessous) de {@code edge} : clic sur une ligne = elle revient. */
    void list(Ui ui, GuiGraphicsExtractor g, Font font, int x, int edge, boolean above, int mouseX, int mouseY, Runnable changed) {
        List<String> hidden = new ArrayList<>(RateMod.config.hudHidden);
        Collections.reverse(hidden); // les dernières masquées d'abord
        int rows = Math.max(1, Math.min(LIST_MAX, hidden.size()));
        listScroll = Math.max(0, Math.min(listScroll, hidden.size() - rows));
        listH = 26 + rows * LIST_ROW + 4;
        listX = x;
        listY = above ? edge - listH : edge;
        ui.area(listX, listY, LIST_W, listH, () -> {});
        Ui.round(g, listX, listY, LIST_W, listH, 0xF8121620);
        Ui.outline(g, listX, listY, LIST_W, listH, Ui.ACCENT);
        g.text(font, Lang.t("Clique pour remettre"), listX + 8, listY + 9, Ui.MUTED, false);
        if (hidden.isEmpty()) {
            g.text(font, Lang.t("Aucune ligne masquée"), listX + 8, listY + 29, Ui.FAINT, false);
            return;
        }
        ui.button(listX + LIST_W - 88, listY + 5, 80, 16, Lang.t("Tout remettre"), false, () -> {
            RateMod.config.hudHidden.clear();
            changed.run();
        });
        for (int i = 0; i < rows; i++) {
            String h = hidden.get(i + listScroll);
            int y = listY + 26 + i * LIST_ROW;
            boolean over = mouseX >= listX + 4 && mouseX < listX + LIST_W - 4 && mouseY >= y && mouseY < y + LIST_ROW;
            if (over) Ui.round(g, listX + 4, y, LIST_W - 8, LIST_ROW, Ui.CARD_HOVER);
            String right = over ? Lang.t("+ remettre") : Stats.hiddenGroup(h);
            Ui.right(g, font, right, listX + LIST_W - 8, y + 4, over ? Ui.ACCENT : Ui.FAINT);
            g.text(font, Ui.ellipsis(font, Stats.hiddenName(h), LIST_W - 24 - font.width(right)), listX + 8, y + 4, Ui.TEXT, false);
            ui.area(listX + 4, y, LIST_W - 8, LIST_ROW, () -> {
                restore(h);
                changed.run();
            });
        }
        if (hidden.size() > rows) { // petite barre de défilement
            int bh = rows * LIST_ROW, th = Math.max(8, bh * rows / hidden.size());
            int y = listY + 26 + (bh - th) * listScroll / Math.max(1, hidden.size() - rows);
            g.fill(listX + LIST_W - 3, y, listX + LIST_W - 1, y + th, Ui.BORDER_HOVER);
        }
    }
}

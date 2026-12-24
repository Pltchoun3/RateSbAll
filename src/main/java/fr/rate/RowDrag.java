package fr.rate;

import fr.rate.core.RateConfig;
import fr.rate.core.Stats;
import fr.rate.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/**
 * Glisser-déposer d'une ligne du HUD : plus haut ou plus bas dans sa colonne, ou dans une autre colonne.
 * Utilisé dans l'inventaire et dans l'éditeur. Lâchée hors du HUD, la ligne reste où elle était.
 */
final class RowDrag {
    private static final int START = 3;

    /** Une ligne à l'écran : sa partie, son morceau et son rang (0 = titre). */
    private record Row(RateHud.Placed part, RateHud.Piece piece, int index) {
        String key() {
            return piece.keys().get(index);
        }
    }

    private String key, text, part;
    private RateConfig.Activity activity;
    private int startX, startY;
    private boolean moving;

    /** Une ligne est tenue (même si la souris n'a pas encore bougé). */
    boolean held() {
        return key != null;
    }

    boolean moving() {
        return key != null && moving;
    }

    private static int rowY(RateHud.Placed p, RateHud.Piece piece, int i) {
        return Math.round(p.y() + (piece.dy() + i * RateHud.lineHeight()) * p.scale()) - 1;
    }

    private static Row rowAt(List<RateHud.Placed> parts, double mx, double my) {
        for (int k = parts.size() - 1; k >= 0; k--) {
            RateHud.Placed p = parts.get(k);
            if (mx < p.x() || mx >= p.x() + p.w()) continue;
            for (RateHud.Piece piece : p.layout().pieces()) {
                for (int i = 0; i < piece.lines().size(); i++) {
                    if (my >= rowY(p, piece, i) && my < rowY(p, piece, i + 1)) return new Row(p, piece, i);
                }
            }
        }
        return null;
    }

    /** Titre d'une colonne sous la souris (il sert à déplacer toute la colonne), ou null. */
    static RateHud.Placed titleAt(List<RateHud.Placed> parts, double mx, double my) {
        Row r = rowAt(parts, mx, my);
        return r != null && "part".equals(r.key()) ? r.part() : null;
    }

    private static boolean movable(Row r) {
        return r != null && r.key() != null && !r.key().equals("part") && !r.key().startsWith("section:");
    }

    /** @return true si une ligne a été attrapée */
    boolean press(List<RateHud.Placed> parts, double mx, double my) {
        cancel();
        Row r = rowAt(parts, mx, my);
        if (!movable(r)) return false;
        key = r.key();
        text = r.piece().lines().get(r.index()).replaceAll(Stats.COL + "+", " ");
        part = r.part().key();
        activity = r.piece().activity();
        startX = (int) mx;
        startY = (int) my;
        return true;
    }

    void cancel() {
        key = null;
        moving = false;
    }

    /** Où tomberait la ligne : la partie, le morceau de la même activité, et le rang d'insertion (0 = juste sous le titre). */
    private Row target(List<RateHud.Placed> parts, double mx, double my) {
        Row best = null;
        double bestD = Double.MAX_VALUE;
        for (RateHud.Placed p : parts) {
            if (mx < p.x() - 4 || mx >= p.x() + p.w() + 10 || my < p.y() - 12 || my >= p.y() + p.h() + 12) continue;
            for (RateHud.Piece piece : p.layout().pieces()) {
                if (!piece.activity().id.equals(activity.id)) continue;
                for (int i = 1; i <= piece.lines().size(); i++) { // i = ligne avant laquelle on insère
                    double d = Math.abs(rowY(p, piece, i) - my);
                    if (d < bestD) {
                        bestD = d;
                        best = new Row(p, piece, i);
                    }
                }
            }
        }
        if (best != null && Stats.bottomOnly(key, best.part().key())) return new Row(best.part(), best.piece(), best.piece().lines().size());
        return best;
    }

    /** Surligne la ligne attrapable, puis pendant le glissement : repère d'arrivée et ligne sous la souris. */
    void render(GuiGraphicsExtractor g, Font font, List<RateHud.Placed> parts, int mx, int my, boolean blocked) {
        if (key == null) {
            Row r = blocked ? null : rowAt(parts, mx, my);
            if (!movable(r)) return;
            int y0 = rowY(r.part(), r.piece(), r.index()), y1 = rowY(r.part(), r.piece(), r.index() + 1);
            g.fill(r.part().x(), y0, r.part().x() + r.part().w(), y1, 0x28FFFFFF);
            for (int i = 0; i < 3; i++) g.fill(r.part().x() + 1, y0 + 2 + i * 3, r.part().x() + 2, y0 + 3 + i * 3, Ui.ACCENT); // poignée
            return;
        }
        if (Math.abs(mx - startX) >= START || Math.abs(my - startY) >= START) moving = true;
        if (!moving) return;
        Row t = target(parts, mx, my);
        if (t != null) {
            int y = rowY(t.part(), t.piece(), t.index()), x = t.part().x(), w = t.part().w();
            Ui.outline(g, x - 1, t.part().y() - 1, w + 2, t.part().h() + 2, 0x90FFB020);
            g.fill(x, y - 1, x + w, y + 1, Ui.ACCENT);
            g.fill(x - 2, y - 3, x, y + 3, Ui.ACCENT);
            g.fill(x + w, y - 3, x + w + 2, y + 3, Ui.ACCENT);
        }
        int tw = font.width(text) + 10;
        Ui.round(g, mx + 6, my - 6, tw, 13, 0xF0202736);
        Ui.outline(g, mx + 6, my - 6, tw, 13, t != null ? Ui.ACCENT : Ui.BORDER_HOVER);
        g.text(font, text, mx + 11, my - 3, Ui.TEXT, false);
    }

    /** Souris relâchée. @return true si une ligne a changé de place */
    boolean release(List<RateHud.Placed> parts, double mx, double my) {
        if (key == null) return false;
        String k = key;
        boolean go = moving;
        cancel();
        Row t = go ? target(parts, mx, my) : null;
        if (t == null) return false;
        List<String> from = null;
        for (RateHud.Placed p : parts) {
            if (!p.key().equals(part)) continue;
            for (RateHud.Piece piece : p.layout().pieces()) if (piece.activity().id.equals(activity.id) && piece.keys().contains(k)) from = body(piece);
        }
        if (from == null) return false; // la ligne a disparu entre-temps
        boolean same = t.part().key().equals(part);
        return Stats.drop(RateMod.config, activity, k, from, t.part().key(), body(t.piece()), t.index() - 1, same);
    }

    /** Clés sans le titre. */
    private static List<String> body(RateHud.Piece piece) {
        return new java.util.ArrayList<>(piece.keys().subList(1, piece.keys().size()));
    }
}

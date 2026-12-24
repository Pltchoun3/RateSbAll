package fr.rate.ui;

import fr.rate.core.Lang;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * Petit kit d'interface « immédiat » : on dessine les contrôles à chaque image et on garde leurs zones
 * cliquables ; un clic exécute l'action de la zone sous la souris. Un seul thème pour tous les écrans de Rate.
 */
public final class Ui {
    // ---- thème
    public static final int DIM = 0xA0050608;
    public static final int PANEL = 0xF2121620;
    public static final int CARD = 0xFF181D28;
    public static final int CARD_HOVER = 0xFF202736;
    public static final int BORDER = 0xFF2A3142;
    public static final int BORDER_HOVER = 0xFF485269;
    public static final int ACCENT = 0xFFFFB020;
    public static final int ACCENT_BG = 0xFF3A2C0E;
    public static final int TEXT = 0xFFE9EDF5;
    public static final int MUTED = 0xFF8B94A8;
    public static final int FAINT = 0xFF5A6275;
    public static final int GOOD = 0xFF5BD68A;
    public static final int BAD = 0xFFFF6B6B;
    public static final int PINK = 0xFFFF7AD9;
    public static final int CYAN = 0xFF5CD7FF;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> pending = new ArrayList<>();
    /** Zones du clic droit (effacer une session…). */
    private final List<Hit> rightHits = new ArrayList<>(), rightPending = new ArrayList<>();
    private Font font;
    private GuiGraphicsExtractor g;
    private int mx, my;

    /** À appeler au début de chaque image. */
    public void begin(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        this.g = g;
        this.font = font;
        this.mx = mouseX;
        this.my = mouseY;
        pending.clear();
        rightPending.clear();
    }

    /** À appeler à la fin de chaque image : les zones de cette image deviennent cliquables. */
    public void end() {
        hits.clear();
        hits.addAll(pending);
        rightHits.clear();
        rightHits.addAll(rightPending);
    }

    /** Exécute l'action sous la souris. @return true si un contrôle a été cliqué. */
    public boolean click(double x, double y) {
        return run(hits, x, y);
    }

    public boolean rightClick(double x, double y) {
        return run(rightHits, x, y);
    }

    private static boolean run(List<Hit> list, double x, double y) {
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).contains(x, y)) {
                list.get(i).action().run();
                return true;
            }
        }
        return false;
    }

    public boolean hover(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ------------------------------------------------------------------ formes

    /** Rectangle aux coins adoucis (1 px). */
    public static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int c) {
        if (w <= 2 || h <= 2) {
            g.fill(x, y, x + w, y + h, c);
            return;
        }
        g.fill(x + 1, y, x + w - 1, y + h, c);
        g.fill(x, y + 1, x + 1, y + h - 1, c);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, c);
    }

    /** Contour 1 px aux coins adoucis. */
    public static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int c) {
        g.fill(x + 1, y, x + w - 1, y + 1, c);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, c);
        g.fill(x, y + 1, x + 1, y + h - 1, c);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, c);
    }

    /** Carte : fond + contour. */
    public static void card(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        round(g, x, y, w, h, CARD);
        outline(g, x, y, w, h, BORDER);
    }

    /** Panneau avec un titre et un filet doré sous l'en-tête. @return y du contenu. */
    public static int panel(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String title) {
        round(g, x, y, w, h, PANEL);
        outline(g, x, y, w, h, BORDER);
        if (title == null) return y + 6;
        g.text(font, title, x + 8, y + 7, ACCENT, true);
        g.fill(x + 8, y + 18, x + 8 + Math.min(w - 16, font.width(title)), y + 19, ACCENT);
        g.fill(x + 8, y + 19, x + w - 8, y + 20, BORDER);
        return y + 26;
    }

    /** Barre de progression arrondie. */
    public static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, double frac, int color) {
        round(g, x, y, w, h, 0xFF0C0F15);
        outline(g, x, y, w, h, BORDER);
        int fw = (int) Math.round((w - 2) * Math.max(0, Math.min(1, frac)));
        if (fw > 0) round(g, x + 1, y + 1, fw, h - 2, color);
    }

    public static void label(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
        g.text(font, s, x, y, color, false);
    }

    public static void right(GuiGraphicsExtractor g, Font font, String s, int xRight, int y, int color) {
        g.text(font, s, xRight - font.width(s), y, color, true);
    }

    public static String ellipsis(Font font, String s, int maxW) {
        s = Lang.t(s); // libellés constants (listes, catégories…) : traduits ici
        if (font.width(s) <= maxW) return s;
        String t = s;
        while (t.length() > 1 && font.width(t + "…") > maxW) t = t.substring(0, t.length() - 1);
        return t + "…";
    }

    /** Montant coloré : vert si positif, rouge si négatif. */
    public static String money(double v) {
        return (v >= 0 ? "§a" : "§c") + fr.rate.core.Stats.fmt(v);
    }

    // ------------------------------------------------------------------ contrôles

    /** Bouton plat. active = sélectionné (doré). */
    public void button(int x, int y, int w, int h, String label, boolean active, Runnable action) {
        boolean over = hover(x, y, w, h);
        round(g, x, y, w, h, active ? ACCENT_BG : over ? CARD_HOVER : CARD);
        outline(g, x, y, w, h, active ? ACCENT : over ? BORDER_HOVER : BORDER);
        String t = ellipsis(font, label, w - 8);
        g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, active ? ACCENT : over ? 0xFFFFFFFF : TEXT, false);
        pending.add(new Hit(x, y, w, h, action));
    }

    /** Bouton discret (texte seul, souligné au survol). */
    public void link(int x, int y, String label, int color, Runnable action) {
        int w = font.width(label);
        boolean over = hover(x, y - 1, w, 10);
        g.text(font, label, x, y, over ? 0xFFFFFFFF : color, false);
        if (over) g.fill(x, y + 9, x + w, y + 10, color);
        pending.add(new Hit(x, y - 1, w, 10, action));
    }

    /** Onglet : texte, soulignement doré quand actif. */
    public void tab(int x, int y, int w, String label, boolean active, Runnable action) {
        boolean over = hover(x, y, w, 16);
        if (active || over) round(g, x, y, w, 16, active ? ACCENT_BG : CARD_HOVER);
        String t = ellipsis(font, label, w - 6);
        g.text(font, t, x + (w - font.width(t)) / 2, y + 4, active ? ACCENT : over ? TEXT : MUTED, false);
        if (active) g.fill(x + 2, y + 15, x + w - 2, y + 16, ACCENT);
        pending.add(new Hit(x, y, w, 16, action));
    }

    /** Ligne avec un libellé et un interrupteur à droite. */
    public void toggle(int x, int y, int w, String label, boolean on, Runnable action) {
        boolean over = hover(x, y, w, 14);
        if (over) round(g, x - 3, y - 2, w + 6, 16, CARD_HOVER);
        if (!label.isEmpty()) g.text(font, Ui.ellipsis(font, label, w - 30), x, y + 2, on ? TEXT : MUTED, false);
        int tx = x + w - 22, ty = y + 2;
        round(g, tx, ty, 22, 10, on ? 0xFF1F5A39 : 0xFF2A2F3A);
        outline(g, tx, ty, 22, 10, on ? GOOD : BORDER_HOVER);
        int kx = on ? tx + 13 : tx + 2;
        round(g, kx, ty + 2, 7, 6, on ? GOOD : MUTED);
        pending.add(new Hit(x - 3, y - 2, w + 6, 16, action));
    }

    /** Sélecteur segmenté : un choix parmi plusieurs. */
    public void segmented(int x, int y, int w, String[] labels, int selected, java.util.function.IntConsumer onPick) {
        int n = labels.length;
        int sw = w / n;
        round(g, x, y, sw * n, 16, CARD);
        outline(g, x, y, sw * n, 16, BORDER);
        for (int i = 0; i < n; i++) {
            final int idx = i;
            int sx = x + i * sw;
            boolean over = hover(sx, y, sw, 16);
            if (i == selected) {
                round(g, sx + 1, y + 1, sw - 2, 14, ACCENT_BG);
                outline(g, sx + 1, y + 1, sw - 2, 14, ACCENT);
            } else if (over) {
                round(g, sx + 1, y + 1, sw - 2, 14, CARD_HOVER);
            }
            String t = ellipsis(font, labels[i], sw - 4);
            g.text(font, t, sx + (sw - font.width(t)) / 2, y + 4, i == selected ? ACCENT : over ? TEXT : MUTED, false);
            pending.add(new Hit(sx, y, sw, 16, () -> onPick.accept(idx)));
        }
    }

    /** Petit bouton carré (−, +, ◀, ▶). */
    public void icon(int x, int y, String glyph, Runnable action) {
        button(x, y, 16, 16, glyph, false, action);
    }

    /** Zone cliquable invisible (ex. une ligne de liste). */
    public void area(int x, int y, int w, int h, Runnable action) {
        pending.add(new Hit(x, y, w, h, action));
    }

    /** Zone du clic droit seulement : pour ce qui efface, jamais par erreur. */
    public void rightArea(int x, int y, int w, int h, Runnable action) {
        rightPending.add(new Hit(x, y, w, h, action));
    }

    /** Cadre d'un champ de saisie (l'EditBox, sans bordure, est posée dedans). */
    public static void field(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean focused) {
        round(g, x, y, w, h, 0xFF0C0F15);
        outline(g, x, y, w, h, focused ? ACCENT : BORDER_HOVER);
    }
}

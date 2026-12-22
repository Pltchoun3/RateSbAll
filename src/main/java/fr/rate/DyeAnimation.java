package fr.rate;

import fr.rate.core.DyeCalc;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Animation d'un drop de dye : la dye surgit, tourne sur elle-même, et des feux d'artifice à ses couleurs éclatent derrière.
 * Tout dépend du temps {@code t} et de la graine : la même image peut être redessinée à l'identique.
 */
final class DyeAnimation {
    static final long TOTAL = 6000;
    private static final long POP = 450, HOLD_END = 5400, ROCKET = 380, BURST = 1300;
    private static final float SCALE = 4.5f;

    /** Un feu d'artifice : il monte, puis éclate à l'instant {@code at}. */
    private record Firework(long at, float x, float y, int color, int size, int sparks, float turn) {}

    private DyeAnimation() {}

    static boolean isDye(String item) {
        return item != null && item.endsWith(" Dye");
    }

    static int color(String item) {
        DyeCalc.Dye d = DyeCalc.byName(item);
        return d != null ? d.color() : RateMod.prices.rarityColor(item);
    }

    private static List<Firework> show(long seed, int color) {
        Random r = new Random(seed);
        int light = mix(color, 0xFFFFFF, 0.55f), bright = readable(color);
        int[] colors = {bright, light, 0xFFFFFF, bright, 0xFFD75E};
        List<Firework> out = new ArrayList<>();
        long at = 500;
        for (int i = 0; at < HOLD_END - 500; i++) {
            float side = i % 2 == 0 ? -1 : 1; // un coup à gauche, un coup à droite : la dye et son nom restent lisibles
            out.add(new Firework(at, side * (48 + r.nextFloat() * 72), -52 + r.nextFloat() * 62, colors[i % colors.length],
                    42 + r.nextInt(26), 22 + r.nextInt(9), r.nextFloat() * 6.28f));
            at += i % 4 == 3 ? 130 : 260 + r.nextInt(170); // parfois deux d'affilée
        }
        return out;
    }

    /** Nombre de feux d'artifice déjà éclatés (pour le son). */
    static int bursts(long seed, long t) {
        int n = 0;
        for (Firework f : show(seed, 0)) if (t >= f.at()) n++;
        return n;
    }

    /** Dessine l'image au temps {@code t}, centrée sur (0, 0). {@code from} : taille de départ (la case de la roulette, ou 0). */
    static void draw(GuiGraphicsExtractor g, Font font, String item, String name, String price, long t, long seed, float from) {
        int color = color(item);
        float end = t < HOLD_END ? 1 : 1 - Math.min(1, (t - HOLD_END) / (float) (TOTAL - HOLD_END));

        for (Firework f : show(seed, color)) firework(g, f, t, end);
        // éclat au moment où la dye surgit
        if (t > 150) firework(g, new Firework(150, 0, 0, mix(color, 0xFFFFFF, 0.35f), 95, 44, 0), t, end);

        float scale;
        if (t < POP) { // surgit avec un rebond
            float p = t / (float) POP - 1;
            scale = from + (SCALE - from) * (1 + 2.9f * p * p * p + 1.9f * p * p);
        } else {
            scale = SCALE * end;
        }
        if (scale > 0.05f) {
            // tourne sur elle-même : très vite au début, puis un tour toutes les 1,5 s
            double turns = t / 1500.0 + 2.5 * (1 - Math.exp(-t / 500.0));
            float cos = (float) Math.abs(Math.cos(turns * Math.PI * 2)); // de face, de profil, de dos…
            float bob = t < POP ? 0 : (float) Math.sin((t - POP) / 350.0) * 2f;
            g.pose().pushMatrix();
            g.pose().translate(0, bob);
            g.pose().scale(scale * Math.max(0.07f, cos), scale);
            g.pose().translate(-8, -8);
            ItemIcons.draw(g, item, color, 0, 0);
            g.pose().popMatrix();
        }

        float alpha = Math.min(1, Math.max(0, (t - POP) / 260f)) * end;
        if (alpha <= 0.03f) return;
        float ty = SCALE * 8 + 10 + (1 - alpha) * 6;
        // nom : un reflet passe sur les lettres
        float ns = 1.7f;
        int w = 0;
        for (int i = 0; i < name.length(); i++) w += letter(font, name, i);
        g.pose().pushMatrix();
        g.pose().translate(-w * ns / 2, ty);
        g.pose().scale(ns, ns);
        int x = 0;
        for (int i = 0; i < name.length(); i++) {
            float wave = (float) Math.max(0, Math.sin(t / 260.0 - i * 0.45));
            g.text(font, "§l" + name.charAt(i), x, 0, argb(mix(readable(color), 0xFFFFFF, wave * wave * 0.8f), alpha), true);
            x += letter(font, name, i);
        }
        g.pose().popMatrix();
        if (!price.isEmpty()) {
            float ps = 1.25f;
            g.pose().pushMatrix();
            g.pose().translate(-font.width(price) * ps / 2, ty + 9 * ns + 3);
            g.pose().scale(ps, ps);
            g.text(font, price, 0, 0, argb(0x55FF55, alpha), true);
            g.pose().popMatrix();
        }
    }

    private static int letter(Font font, String s, int i) {
        return RateHud.textWidth(font, "§l" + s.charAt(i));
    }

    private static void firework(GuiGraphicsExtractor g, Firework f, long t, float fade) {
        long d = t - f.at();
        if (d < -ROCKET || d > BURST) return;
        if (d < 0) { // la fusée monte, avec une traînée
            if (f.x() == 0) return;
            float p = 1 + d / (float) ROCKET;
            float rise = 70 * (1 - p) * (1 - p);
            for (int k = 0; k < 5; k++) dot(g, f.x(), f.y() + rise + k * 3, k == 0 ? 3 : 2, argb(k == 0 ? 0xFFFFFF : 0xFFC860, fade * (1 - k * 0.19f)));
            return;
        }
        float p = d / (float) BURST;
        if (p < 0.14f) { // flash de l'impact
            int r = Math.round(5 + p * 80);
            int c = argb(0xFFFFFF, fade * (1 - p / 0.14f) * 0.8f);
            int cx = Math.round(f.x()), cy = Math.round(f.y());
            g.fill(cx - r, cy - 1, cx + r + 1, cy + 2, c);
            g.fill(cx - 1, cy - r, cx + 2, cy + r + 1, c);
            g.fill(cx - r / 2, cy - r / 2, cx + r / 2 + 1, cy + r / 2 + 1, argb(f.color(), fade * (1 - p / 0.14f) * 0.55f));
        }
        float bright = fade * (1 - p * p * p); // reste vif, puis s'éteint d'un coup
        for (int i = 0; i < f.sparks(); i++) {
            double a = f.turn() + i * Math.PI * 2 / f.sparks();
            float reach = f.size() * (i % 2 == 0 ? 1 : 0.62f); // deux couronnes
            for (int k = 0; k < 7; k++) { // l'étincelle et sa traînée
                float q = p - k * 0.022f;
                if (q <= 0) break;
                float dist = reach * (1 - (1 - q) * (1 - q) * (1 - q));
                float drop = 16 * q * q; // retombe
                boolean twinkle = p > 0.55f && (i + d / 70) % 3 == 0;
                int c = twinkle ? 0xFFFFFF : i % 2 == 0 ? f.color() : mix(f.color(), 0xFFFFFF, 0.45f);
                dot(g, f.x() + (float) Math.cos(a) * dist, f.y() + (float) Math.sin(a) * dist + drop, k < 2 ? 3 : 2, argb(c, bright * (1 - k * 0.14f)));
            }
        }
    }

    private static void dot(GuiGraphicsExtractor g, float x, float y, int size, int c) {
        if ((c >>> 24) < 8) return;
        int px = Math.round(x), py = Math.round(y);
        g.fill(px, py, px + size, py + size, c);
    }

    /** Assez clair pour se lire et briller sur un fond sombre (Byzantium, Mythological…). */
    private static int readable(int c) {
        float[] h = java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
        return java.awt.Color.HSBtoRGB(h[0], h[1], Math.max(0.85f, h[2])) & 0xFFFFFF;
    }

    private static int mix(int a, int b, float p) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * p) << s;
        return out;
    }

    private static int argb(int rgb, float alpha) {
        return Math.max(0, Math.min(255, Math.round(alpha * 255))) << 24 | rgb & 0xFFFFFF;
    }
}

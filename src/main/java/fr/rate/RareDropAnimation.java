package fr.rate;

import fr.rate.core.DropEvent;
import fr.rate.core.RateConfig;
import fr.rate.core.Roulette;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayDeque;
import java.util.List;

/**
 * Animation pour un drop rare, sans aucun fond : l'item apparaît en grand au centre de l'écran avec un
 * petit rebond, puis son nom et son prix s'affichent en dessous, et tout disparaît au bout de ~3 s.
 * Pour les slayers, une roulette ({@link Roulette}) défile d'abord et s'arrête sur l'objet obtenu.
 * Une animation à la fois (file d'attente).
 */
public final class RareDropAnimation {
    private static final long POP = 380, TEXT_IN = 260, HOLD_END = 2900, TOTAL = 3300;
    private static final float ITEM_SCALE = 4f; // item de 64 px

    private record Anim(DropEvent e, String name, String price, int color, boolean rngesus, boolean spin, long queuedAt, Roulette roulette) {
        Anim with(Roulette r) {
            return new Anim(e, name, price, color, rngesus, spin, queuedAt, r);
        }

        /** Temps passé sur la roulette avant de montrer l'objet en grand (0 sans roulette). */
        long lead() {
            return roulette == null ? 0 : IN + roulette.duration() + OUT;
        }

        boolean dye() {
            return DyeAnimation.isDye(e.item());
        }

        /** Durée totale. */
        long total() {
            return dye() ? DyeAnimation.total() : lead() + TOTAL;
        }
    }

    // ---- roulette
    /** Arrivée de la bande, puis disparition des autres cases une fois l'objet choisi. */
    private static final long IN = 250, OUT = 420;
    /** La bande est dessinée comme un cylindre qui tourne : rayon, et angle entre deux cases. */
    private static final float RADIUS = 112, STEP = 0.33f;
    private static final int CELL = 36;
    private static final float ICON = 1.6f;

    private static final ArrayDeque<Anim> QUEUE = new ArrayDeque<>();
    private static Anim current;
    private static long start, lastTick;
    private static int lastCell, lastBurst;
    private static boolean revealed;

    private RareDropAnimation() {}

    /** Ajoute un drop à la file d'animation (thread du jeu). */
    static void trigger(DropEvent e) {
        if (DyeAnimation.isDye(e.item())) { // les dyes ont leur propre animation, jamais la roulette
            if (RateMod.config.dyeAnimation) add(e, false);
            return;
        }
        RateConfig.Activity a = RateMod.config.activity(e.activity());
        add(e, RateMod.config.slayerRoulette && a != null && "slayer".equals(a.group));
    }

    private static void add(DropEvent e, boolean spin) {
        double value = Math.max(0, RateMod.prices.price(e.item())) * e.qty();
        String name = (e.qty() > 1 ? e.qty() + "× " : "") + e.item();
        String price = value > 0 ? Stats.fmt(value) + " coins" : "";
        int color = RateMod.prices.rarityColor(e.item());
        QUEUE.add(new Anim(e, name, price, color, e.rngesus(), spin, System.currentTimeMillis(), null));
        if (QUEUE.size() > 6) QUEUE.poll(); // évite une file infinie
    }

    /** /rate testroulette : roulette d'un boss avec un drop au hasard. Rien n'est ajouté aux stats. */
    static void test(String activity) {
        RateConfig.Activity a = activity == null ? lastSlayer() : RateMod.config.activity(activity);
        if (a == null) return;
        List<String> pool = pool(a);
        pool.sort(java.util.Comparator.comparingDouble((String i) -> -RateMod.prices.price(i)));
        int n = Math.max(1, pool.size() * 2 / 3); // comme en vrai : l'animation ne sort pas pour les objets les plus courants
        int k = new java.util.Random().nextInt(n);
        Session fake = new Session();
        fake.activity = a.id;
        add(new DropEvent(a.id, pool.get(k), 1, 150, k < 2 ? "PRAY TO RNGESUS! INSANE DROP!" : "VERY RARE DROP!", fake), true);
    }

    /** /rate testdye : animation d'une dye (au hasard sans nom). Rien n'est ajouté aux stats. */
    static void testDye(String dye) {
        List<fr.rate.core.DyeCalc.Dye> all = fr.rate.core.DyeCalc.dyes();
        String name = dye != null ? dye : all.get(new java.util.Random().nextInt(all.size())).name();
        Session fake = new Session();
        fake.activity = "diana";
        add(new DropEvent("diana", name, 1, -1, "", fake), false);
    }

    /** Le slayer joué le plus récemment, sinon le premier. */
    private static RateConfig.Activity lastSlayer() {
        RateConfig.Activity best = null;
        long at = -1;
        for (RateConfig.Activity a : RateMod.config.activities) {
            if (!"slayer".equals(a.group)) continue;
            long last = 0;
            for (Session s : RateMod.history.of(a.id)) last = Math.max(last, s.start);
            if (last > at) {
                at = last;
                best = a;
            }
        }
        return best;
    }

    private static List<String> pool(RateConfig.Activity a) {
        return Roulette.pool(a, Stats.total(RateMod.history.of(a.id), a.id), RateMod.prices::price);
    }

    private static Anim prepare(Anim a, long now, java.util.Random r) {
        if (!a.spin()) return a;
        long ms = Math.max(1500, RateMod.config.rouletteMs);
        if (now - a.queuedAt() > 3000) ms = Math.min(ms, 2500); // deux drops d'un coup : la 2e roulette est plus courte
        return a.with(Roulette.of(a.e().item(), pool(RateMod.config.activity(a.e().activity())), RateMod.prices::price, ms, r));
    }

    public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        long now = System.currentTimeMillis();
        if (current == null || now - start > current.total()) {
            current = QUEUE.poll();
            if (current == null) return;
            current = prepare(current, now, new java.util.Random());
            start = now;
            revealed = false;
            lastCell = -1;
            lastBurst = 0;
        }
        long t = now - start;
        if (t < current.lead()) tick(current.roulette(), t - IN, now);
        else if (!revealed) {
            revealed = true;
            if (RateMod.config.rareSound) {
                if (current.dye()) Sounds.alert("dye_drop");
                else playSound();
            }
        } else if (current.dye()) { // un éclat par feu d'artifice
            int n = DyeAnimation.bursts(current.e().item(), current.queuedAt(), t);
            if (n > lastBurst && RateMod.config.rareSound) Sounds.alert("dye_firework", 0.85 + (n * 7 % 5) * 0.08);
            lastBurst = n;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.hud.isHidden()) return;
        draw(g, mc.font, current, t, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }

    /** Un petit tic à chaque case qui passe sous le repère, de plus en plus aigu. */
    private static void tick(Roulette r, long t, long now) {
        int cell = r.cell(t);
        if (cell == lastCell) return;
        boolean first = lastCell < 0;
        lastCell = cell;
        if (first || now - lastTick < 45 || !RateMod.config.rareSound) return;
        lastTick = now;
        Sounds.alert("roulette_tick", 1 + 0.5 * Math.min(1, t / (double) r.spinMs));
    }

    /** Dessine l'image de l'animation au temps {@code t} (ms). Séparé pour pouvoir prévisualiser. */
    static void draw(GuiGraphicsExtractor g, Font font, Anim a, long t, int sw, int sh) {
        RateConfig cfg = RateMod.config;
        if (a.dye()) {
            drawDye(g, font, a.e().item(), a.name(), a.price(), t, a.queuedAt(), sw, sh);
            return;
        }
        g.pose().pushMatrix(); // place et taille choisies dans l'éditeur des HUD
        g.pose().translate(Math.round(sw * cfg.animX), Math.round(sh * cfg.animY));
        g.pose().scale(cfg.animScale, cfg.animScale);
        if (t < a.lead()) drawRoulette(g, a, t, 0, 0);
        else drawReveal(g, font, a, t - a.lead());
        g.pose().popMatrix();
    }

    private static void drawDye(GuiGraphicsExtractor g, Font font, String item, String name, String price, long t, long seed, int sw, int sh) {
        RateConfig cfg = RateMod.config;
        g.pose().pushMatrix();
        g.pose().translate(Math.round(sw * cfg.dyeAnimX), Math.round(sh * cfg.dyeAnimY));
        g.pose().scale(cfg.dyeAnimScale, cfg.dyeAnimScale);
        DyeAnimation.draw(g, font, item, name, price, t, seed);
        g.pose().popMatrix();
    }

    /** La bande qui tourne : les cases s'écrasent et s'assombrissent sur les côtés, comme sur un cylindre. */
    private static void drawRoulette(GuiGraphicsExtractor g, Anim a, long t, int cx, int cy) {
        Roulette r = a.roulette();
        float in = Math.min(1, t / (float) IN);
        in = 1 - (1 - in) * (1 - in);
        long end = IN + r.duration();
        float out = t <= end ? 0 : Math.min(1, (t - end) / (float) (OUT * 0.7f)); // le reste du temps : l'objet seul
        double pos = r.position(t - IN);
        int center = r.cell(t - IN);
        for (int d = 5; d >= 0; d--) { // des bords vers le centre
            for (int side = d == 0 ? 1 : -1; side <= 1; side += 2) {
                int i = center + d * side;
                if (i < 0 || i >= r.strip.size()) continue;
                double angle = (i - pos) * STEP;
                if (Math.abs(angle) >= Math.PI / 2 - 0.05) continue;
                float cos = (float) Math.cos(angle);
                boolean won = i == r.win && t > end;
                float grow = won ? 1 : in * (1 - out);
                if (grow <= 0.02f) continue;
                String item = r.strip.get(i);
                g.pose().pushMatrix();
                g.pose().translate(cx + (float) Math.sin(angle) * RADIUS, cy);
                g.pose().scale(cos * grow, (0.8f + 0.2f * cos) * grow);
                drawCell(g, item, i == r.win ? a.color() : RateMod.prices.rarityColor(item), won ? 1 - out : 1, (1 - cos) * 0.85f, won);
                g.pose().popMatrix();
            }
        }
        if (out < 1) { // repère doré, en haut et en bas
            int alpha = Math.round(255 * in * (1 - out));
            int gold = (alpha << 24) | 0xFFB020, h = CELL / 2 + 3;
            for (int k = 0; k < 5; k++) {
                g.fill(cx - 4 + k, cy - h - 5 + k, cx + 5 - k, cy - h - 4 + k, gold);
                g.fill(cx - 4 + k, cy + h + 4 - k, cx + 5 - k, cy + h + 5 - k, gold);
            }
        }
    }

    /**
     * Une case centrée sur (0, 0).
     * @param back opacité du cadre (l'objet gagné le perd avant de grandir)
     * @param dark assombrissement (cases vues de côté)
     */
    private static void drawCell(GuiGraphicsExtractor g, String item, int color, float back, float dark, boolean won) {
        int h = CELL / 2;
        if (back > 0.03f) {
            g.fill(-h + 1, -h, h - 1, h, withAlpha(won ? 0xF0302818 : 0xD8161B26, back));
            g.fill(-h + 1, -h, h - 1, h, withAlpha(0x26000000 | color, back));
            g.fill(-h + 1, h - 3, h - 1, h, withAlpha(0xFF000000 | color, back));
            if (won) fr.rate.ui.Ui.outline(g, -h, -h - 1, CELL, CELL + 2, withAlpha(0xFFFFB020, back));
        }
        g.pose().pushMatrix();
        g.pose().scale(ICON, ICON);
        g.pose().translate(-8, back > 0.03f ? -8 - back : -8);
        ItemIcons.draw(g, item, color, 0, 0);
        g.pose().popMatrix();
        if (dark > 0.04f) g.fill(-h + 1, -h, h - 1, h, Math.round(255 * Math.min(0.85f, dark)) << 24);
    }

    /** L'objet en grand, puis son nom et son prix. */
    private static void drawReveal(GuiGraphicsExtractor g, Font font, Anim a, long t) {
        float itemScale;
        float from = a.roulette() == null ? 0 : ICON; // après la roulette, l'objet grandit depuis sa case
        if (t < POP) { // apparition avec un petit rebond (easeOutBack)
            float p = t / (float) POP;
            float c1 = 1.70158f, c3 = c1 + 1;
            itemScale = from + (ITEM_SCALE - from) * (1 + c3 * (float) Math.pow(p - 1, 3) + c1 * (float) Math.pow(p - 1, 2));
        } else if (t < HOLD_END) {
            itemScale = ITEM_SCALE;
        } else { // l'item rétrécit jusqu'à disparaître
            float p = Math.min(1, (t - HOLD_END) / (float) (TOTAL - HOLD_END));
            itemScale = ITEM_SCALE * (1 - p * p);
        }
        int cx = 0, cy = 0;

        if (itemScale > 0.05f) {
            float bob = t >= POP && t < HOLD_END ? (float) Math.sin((t - POP) / 300.0) * 2f : 0;
            g.pose().pushMatrix();
            g.pose().translate(cx, cy + bob);
            g.pose().scale(itemScale, itemScale);
            g.pose().translate(-8, -8);
            ItemIcons.draw(g, a.e().item(), a.color(), 0, 0);
            g.pose().popMatrix();
        }

        // texte : apparaît une fois l'item en place, disparaît en fondu à la fin
        float textAlpha;
        if (t < POP) textAlpha = 0;
        else if (t < POP + TEXT_IN) textAlpha = (t - POP) / (float) TEXT_IN;
        else if (t < HOLD_END) textAlpha = 1;
        else textAlpha = 1 - Math.min(1, (t - HOLD_END) / (float) (TOTAL - HOLD_END));
        if (textAlpha <= 0.03f) return;
        float rise = (1 - Math.min(1, textAlpha * 1.2f)) * 6; // le texte remonte légèrement en apparaissant
        float ty = cy + ITEM_SCALE * 8 + 8 + rise;

        float nameScale = 1.6f;
        float nameW = font.width("§l" + a.name()) * nameScale;
        g.pose().pushMatrix();
        g.pose().translate(cx - nameW / 2f, ty);
        g.pose().scale(nameScale, nameScale);
        if (a.rngesus()) { // arc-en-ciel pour RNGESUS
            int x = 0;
            for (int i = 0; i < a.name().length(); i++) {
                String ch = String.valueOf(a.name().charAt(i));
                g.text(font, "§l" + ch, x, 0, withAlpha(rainbow(t, i), textAlpha), true);
                x += font.width("§l" + ch);
            }
        } else {
            g.text(font, "§l" + a.name(), 0, 0, withAlpha(0xFF000000 | a.color(), textAlpha), true);
        }
        g.pose().popMatrix();

        if (!a.price().isEmpty()) {
            float priceScale = 1.25f;
            float pw = font.width(a.price()) * priceScale;
            g.pose().pushMatrix();
            g.pose().translate(cx - pw / 2f, ty + 9 * nameScale + 3);
            g.pose().scale(priceScale, priceScale);
            g.text(font, a.price(), 0, 0, withAlpha(0xFF55FF55, textAlpha), true);
            g.pose().popMatrix();
        }
    }

    private static int rainbow(long t, int i) {
        float hue = ((t / 1600f) + i * 0.06f) % 1f;
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(hue, 0.65f, 1f) & 0xFFFFFF);
    }

    private static int withAlpha(int argb, float alpha) {
        int base = (argb >>> 24) == 0 ? 255 : (argb >>> 24);
        int al = Math.max(0, Math.min(255, Math.round(base * alpha)));
        return (al << 24) | (argb & 0xFFFFFF);
    }

    /** Son du drop rare : l'alerte « Drop rare » de l'écran des sons (son, volume et hauteur au choix). */
    static void playSound() {
        Sounds.alert("rare_drop");
    }

    // ---- éditeur des HUD
    /** Place prise autour du centre, à la taille 100 % : la roulette en largeur, l'objet et son texte en hauteur. */
    static final int BOX_W = 232, BOX_UP = 38, BOX_DOWN = 74;
    /** Animation des dyes, à la taille 100 %. */
    static final int DYE_W = 260, DYE_UP = 78, DYE_DOWN = 84;
    private static long dyeStart;

    static void drawDyeSample(GuiGraphicsExtractor g, Font font, int sw, int sh, boolean play) {
        long now = System.currentTimeMillis();
        if (now - dyeStart > DyeAnimation.total()) dyeStart = now;
        drawDye(g, font, "Aquamarine Dye", "Aquamarine Dye", "350M coins", play ? now - dyeStart : 3000, 42, sw, sh);
    }

    private static Anim sample;
    private static long sampleStart;

    /** Exemple dans l'éditeur : l'animation tourne en boucle (sans son) si elle est sélectionnée, sinon image fixe. */
    static void drawSample(GuiGraphicsExtractor g, Font font, int sw, int sh, boolean play) {
        long now = System.currentTimeMillis();
        if (sample == null || now - sampleStart > sample.lead() + TOTAL) {
            Anim a = new Anim(new DropEvent("inferno", "High Class Archfiend Dice", 1, 150, "PRAY TO RNGESUS!", null), "High Class Archfiend Dice",
                    "50.0M coins", RateMod.prices.rarityColor("High Class Archfiend Dice"), true, RateMod.config.slayerRoulette, now, null);
            sample = prepare(a, now, new java.util.Random());
            sampleStart = now;
        }
        draw(g, font, sample, play ? now - sampleStart : sample.lead() + 1500, sw, sh);
    }

    /** Pour la prévisualisation hors jeu. */
    static Object previewAnim(DropEvent e) {
        trigger(e);
        return prepare(QUEUE.pollLast(), 0, new java.util.Random(7));
    }

    static long previewLead(Object anim) {
        return ((Anim) anim).lead();
    }

    static void previewDraw(GuiGraphicsExtractor g, Font font, Object anim, long t, int sw, int sh) {
        draw(g, font, (Anim) anim, t, sw, sh);
    }
}

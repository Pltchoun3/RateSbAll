package fr.rate;

import fr.rate.core.DyeCalc;
import fr.rate.core.DyeTracking;
import fr.rate.core.Mayors;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import fr.rate.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * HUD des dyes, façon dye addon : pour chaque dye suivi, un carré à sa couleur, son nom,
 * le nombre obtenu, le % de chance de l'avoir eu depuis le dernier drop et une barre.
 */
public final class DyeHud {
    static final int W = 150;
    /** Couleur du RNG Meter. */
    private static final int PINK = 0xFFFF7AD9;
    static final int ROW_H = 32;
    static final int PAD = 4;

    private DyeHud() {}

    public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        RateConfig cfg = RateMod.config;
        boolean playing = RateHud.active();
        if (!cfg.dyeHudEnabled || !playing && ScoreboardReader.area == null || mc.gui.hud.isHidden() || mc.gui.screen() instanceof HudEditorScreen
                || RateHud.tabHeld(mc) || RateHud.inStorage(mc)) return;
        RateHud.syncZone(false);
        List<DyeTracking.Row> rows = rows();
        // hors d'une activité suivie : seulement les dyes qui n'en dépendent pas (Bestiary, dés, visiteurs…)
        if (!playing) rows.removeIf(r -> r.dye().count() == DyeCalc.Count.TRACKER);
        if (rows.isEmpty()) return;
        draw(g, rows, cfg.hudPart("dyes").x, cfg.hudPart("dyes").y, false);
    }

    /** Dyes à montrer : celles de ce que tu fais, sinon ta liste. */
    static List<DyeCalc.Dye> current() {
        RateConfig cfg = RateMod.config;
        if (!cfg.dyeHudAuto) return DyeTracking.hudDyes(cfg);
        RateConfig.Activity a = null;
        boolean spooky = false;
        for (fr.rate.core.Session s : RateHud.shown()) {
            a = cfg.activity(s.activity);
            for (String k : s.counters.keySet()) if (k.startsWith("mid:")) spooky = true;
        }
        long now = System.currentTimeMillis();
        List<String> names = fr.rate.core.DyeAuto.names(a, spooky, fr.rate.core.SoundPlace.activity(Sounds.where()), ScoreboardReader.area, Sounds.island(), fr.rate.core.DyeChat.floor(now));
        if (names.isEmpty()) return DyeTracking.hudDyes(cfg);
        List<DyeCalc.Dye> out = new ArrayList<>();
        for (String n : names) {
            DyeCalc.Dye d = DyeCalc.byName(n);
            if (d == null) continue;
            out.add(d);
            String tier = d.exclusiveSources() ? RateMod.tracker.tier(d.activity()) : null; // slayer : le tier que tu fais
            if (tier != null) for (int i = 0; i < d.sources().size(); i++) if (d.sources().get(i).counterKey().equals("tier:" + tier)) cfg.dyeTier.put(d.name(), i);
        }
        return out;
    }

    /** Lignes calculées avec tes kills, ta MF (réglée ou moyenne de tes drops) et le boost de Vincent. */
    static List<DyeTracking.Row> rows() {
        RateConfig cfg = RateMod.config;
        int year = Mayors.currentYear(System.currentTimeMillis());
        List<DyeTracking.Row> rows = new ArrayList<>();
        for (DyeCalc.Dye d : current()) {
            double mf = cfg.dyeMf;
            if (mf < 0) {
                double avg = DyeCalc.averageMf(RateMod.history.of(d.activity()));
                mf = avg >= 0 ? avg : 0;
            }
            rows.add(DyeTracking.row(d, cfg, RateMod.killsFor(d.activity()), mf, year));
        }
        return rows;
    }

    static int width() {
        return Math.round(W * RateMod.config.hudPart("dyes").scale);
    }

    static int height(int rows) {
        return Math.round((rows * ROW_H + PAD) * RateMod.config.hudPart("dyes").scale);
    }

    static void draw(GuiGraphicsExtractor g, List<DyeTracking.Row> rows, int x, int y, boolean forceBackground) {
        RateConfig cfg = RateMod.config;
        Font font = Minecraft.getInstance().font;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(cfg.hudPart("dyes").scale, cfg.hudPart("dyes").scale);
        int h = rows.size() * ROW_H + PAD;
        boolean bg = cfg.hudBackground("dyes"), red = Afk.on() && !bg;
        if (bg) {
            int alpha = cfg.hudOpacity("dyes", 78) * 255 / 100;
            Ui.round(g, 0, 0, W, h, Afk.background(alpha << 24 | 0x121620));
            Ui.outline(g, 0, 0, W, h, Afk.background(Math.min(255, alpha + 55) << 24 | 0x2A3142));
        } else if (forceBackground) {
            g.fill(0, 0, W, h, 0x20FFFFFF); // éditeur : la zone reste visible
        }

        int ry = PAD;
        for (int i = 0; i < rows.size(); i++) {
            DyeTracking.Row r = rows.get(i);
            int color = 0xFF000000 | r.color();
            int text = readable(color);
            ItemIcons.draw(g, r.dye().name(), r.color(), PAD, ry + 1);

            String name = r.dye().name().replace(" Dye", "") + (r.sourceLabel().isEmpty() ? "" : " §7" + r.sourceLabel());
            g.text(font, Afk.text(name, red), PAD + 21, ry + 1, Afk.color(text, red), true);
            String owned = "×" + r.owned();
            g.text(font, Afk.text(owned, red), W - PAD - font.width(owned), ry + 1, Afk.color(r.owned() > 0 ? Ui.GOOD : 0xFF7FD8E8, red), true);

            // dye visée au RNG Meter : le grand chiffre est le remplissage du meter, la chance est dans la fine barre et dans l'écran des dyes
            boolean meter = r.rngProgress() >= 0 && r.rngSelected();
            double fill = 100 * Math.min(1, r.rngProgress());
            String pct = String.format(Locale.ROOT, "%.2f%%", meter ? fill : 100 * r.chance());
            g.text(font, Afk.text(pct, red), W - PAD - font.width(pct), ry + 11, Afk.color(meter ? PINK : text, red), true);
            String info = Stats.fmt(r.kills()) + " " + r.dye().unitText();
            if (r.rngProgress() >= 0) {
                String full = meter ? " §d· RNG" : String.format(Locale.ROOT, " §8· RNG %.1f%%", fill);
                String small = meter ? " §dRNG" : String.format(Locale.ROOT, " §8· RNG %.0f%%", fill);
                int room = W - PAD * 2 - 21 - font.width(pct) - 4;
                // le plus complet qui tient, au lieu de couper au milieu de « RNG »
                for (String s : new String[]{info + full, info + small, Stats.fmt(r.kills()) + full, Stats.fmt(r.kills()) + small, info}) {
                    info = s;
                    if (font.width(s) <= room) break;
                }
            }
            String open = DyeTracking.toOpen(r.dye(), cfg);
            if (open != null) info = fr.rate.core.Lang.t("ouvre :") + " " + open; // le jeu a déjà le total, il suffit de le lire
            g.text(font, Afk.text(Ui.ellipsis(font, info, W - PAD * 2 - 21 - font.width(pct) - 4), red), PAD + 21, ry + 11, Afk.color(Ui.FAINT, red), false);

            Ui.bar(g, PAD, ry + 21, W - PAD * 2, 5, meter ? fill / 100 : r.chance(), meter ? PINK : color);
            if (r.rngProgress() >= 0) { // fine barre dessous : l'autre des deux
                int mw = (int) Math.round((W - PAD * 2) * (meter ? r.chance() : fill / 100));
                g.fill(PAD, ry + 27, PAD + mw, ry + 28, meter ? color : 0x80FF7AD9);
            }
            if (i < rows.size() - 1) g.fill(PAD, ry + ROW_H - 2, W - PAD, ry + ROW_H - 1, 0x40FFFFFF);
            ry += ROW_H;
        }
        g.pose().popMatrix();
    }

    /** Éclaircit les couleurs trop sombres pour que le texte reste lisible. */
    private static int readable(int argb) {
        int r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int lum = (r * 299 + gr * 587 + b * 114) / 1000;
        if (lum >= 150) return argb;
        float f = 150f / Math.max(1, lum);
        return 0xFF000000 | (Math.min(255, (int) (r * f)) << 16) | (Math.min(255, (int) (gr * f)) << 8) | Math.min(255, (int) (b * f));
    }
}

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
    static final int ROW_H = 32;
    static final int PAD = 4;

    private DyeHud() {}

    public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        RateConfig cfg = RateMod.config;
        if (!cfg.dyeHudEnabled || !RateHud.active() || mc.gui.hud.isHidden() || mc.gui.screen() instanceof HudEditorScreen
                || RateHud.tabHeld(mc) || RateHud.inStorage(mc)) return;
        List<DyeTracking.Row> rows = rows();
        if (rows.isEmpty()) return;
        draw(g, rows, cfg.dyeHudX, cfg.dyeHudY, false);
    }

    /** Lignes calculées avec tes kills, ta MF (réglée ou moyenne de tes drops) et le boost de Vincent. */
    static List<DyeTracking.Row> rows() {
        RateConfig cfg = RateMod.config;
        int year = Mayors.currentYear(System.currentTimeMillis());
        List<DyeTracking.Row> rows = new ArrayList<>();
        for (DyeCalc.Dye d : DyeTracking.hudDyes(cfg)) {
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
        return Math.round(W * RateMod.config.dyeHudScale);
    }

    static int height(int rows) {
        return Math.round((rows * ROW_H + PAD) * RateMod.config.dyeHudScale);
    }

    static void draw(GuiGraphicsExtractor g, List<DyeTracking.Row> rows, int x, int y, boolean forceBackground) {
        RateConfig cfg = RateMod.config;
        Font font = Minecraft.getInstance().font;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(cfg.dyeHudScale, cfg.dyeHudScale);
        int h = rows.size() * ROW_H + PAD;
        Ui.round(g, 0, 0, W, h, forceBackground ? 0xE0121620 : 0xC8121620);
        Ui.outline(g, 0, 0, W, h, 0xFF2A3142);

        int ry = PAD;
        for (int i = 0; i < rows.size(); i++) {
            DyeTracking.Row r = rows.get(i);
            int color = 0xFF000000 | r.color();
            int text = readable(color);
            ItemIcons.draw(g, r.dye().name(), r.color(), PAD, ry + 1);

            String name = r.dye().name().replace(" Dye", "") + (r.sourceLabel().isEmpty() ? "" : " §7" + r.sourceLabel());
            g.text(font, name, PAD + 21, ry + 1, text, true);
            String owned = "×" + r.owned();
            g.text(font, owned, W - PAD - font.width(owned), ry + 1, r.owned() > 0 ? Ui.GOOD : 0xFF7FD8E8, true);

            String pct = String.format(Locale.ROOT, "%.2f%%", 100 * r.chance());
            g.text(font, pct, W - PAD - font.width(pct), ry + 11, text, true);
            String info = Stats.fmt(r.kills()) + " kills";
            if (r.rngProgress() >= 0) {
                info = Stats.fmt(r.kills()) + String.format(Locale.ROOT, r.rngSelected() ? " §d· RNG %.1f%% ×%.2f" : " §8· RNG %.1f%%",
                        100 * Math.min(1, r.rngProgress()), r.rngMult());
            }
            g.text(font, Ui.ellipsis(font, info, W - PAD * 2 - 21 - font.width(pct) - 4), PAD + 21, ry + 11, Ui.FAINT, false);

            Ui.bar(g, PAD, ry + 21, W - PAD * 2, 5, r.chance(), color);
            if (r.rngProgress() >= 0) { // remplissage du RNG Meter, fine barre rose sous la barre de chance
                int mw = (int) Math.round((W - PAD * 2) * Math.min(1, r.rngProgress()));
                g.fill(PAD, ry + 27, PAD + mw, ry + 28, r.rngSelected() ? 0xFFFF7AD9 : 0x80FF7AD9);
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

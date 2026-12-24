package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.DyeCalc;
import fr.rate.core.DyeTracking;
import fr.rate.core.Mayors;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /rate dyes : chances de drop des dyes avec ta MF, ton Looting, tes bonus de dyes et le boost de Vincent,
 * appliquées à tes vrais rythmes (kills/h de ton historique Rate).
 */
public class DyeScreen extends BaseScreen {
    private static final List<DyeCalc.Dye> DYES = DyeCalc.dyes();
    private static final int LIST_W = 132;
    private static int dyeIndex = 0;

    private EditBox mfBox;

    public DyeScreen(Screen parent) {
        super("Rate — dyes", parent);
    }

    @Override
    protected String heading() {
        return Lang.t("§7· calculateur de dyes");
    }

    private RateConfig cfg() {
        return RateMod.config;
    }

    private DyeCalc.Dye dye() {
        if (dyeIndex >= DYES.size()) dyeIndex = 0;
        return DYES.get(dyeIndex);
    }

    private int margin() {
        return Math.max(6, Math.min(24, width / 30));
    }

    /** Coin haut-gauche de la colonne de droite. */
    private int rightX() {
        return margin() + 10 + LIST_W + 8;
    }

    private int topY() {
        return margin() + 30;
    }

    @Override
    protected void init() {
        mfBox = new EditBox(font, rightX() + 40, topY() + 25, 40, 10, Component.literal("MF"));
        mfBox.setBordered(false);
        mfBox.setMaxLength(6);
        mfBox.setValue(cfg().dyeMf >= 0 ? String.valueOf(Math.round(cfg().dyeMf)) : "");
        mfBox.setResponder(text -> {
            String t = text.trim();
            try {
                cfg().dyeMf = t.isEmpty() ? -1 : Math.max(0, Double.parseDouble(t.replace(',', '.')));
            } catch (NumberFormatException e) {
                cfg().dyeMf = -1;
            }
        });
        addRenderableWidget(mfBox);
    }

    private List<Session> sessions(String activity) {
        return RateMod.sessionsFor(activity);
    }

    private double autoMf() {
        double avg = DyeCalc.averageMf(sessions(dye().activity()));
        return avg >= 0 ? avg : 0;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        int year = Mayors.currentYear(System.currentTimeMillis());

        // ---- liste des dyes
        Ui.card(g, x, y, LIST_W, h);
        int ly = y + 4;
        for (int i = 0; i < DYES.size(); i++) {
            final int idx = i;
            DyeCalc.Dye d = DYES.get(i);
            boolean sel = i == dyeIndex;
            boolean over = ui.hover(x + 2, ly, LIST_W - 4, 22);
            if (sel) {
                Ui.round(g, x + 3, ly, LIST_W - 6, 22, Ui.ACCENT_BG);
                g.fill(x + 3, ly + 3, x + 4, ly + 19, Ui.ACCENT);
            } else if (over) {
                Ui.round(g, x + 3, ly, LIST_W - 6, 22, Ui.CARD_HOVER);
            }
            ItemIcons.draw(g, d.name(), d.color(), x + 7, ly + 3);
            g.text(font, Ui.ellipsis(font, d.name().replace(" Dye", ""), LIST_W - 56), x + 27, ly + 3, sel ? Ui.ACCENT : Ui.TEXT, false);
            RateConfig.Activity da = cfg().activity(d.activity());
            String sub = da != null ? da.name : "fishing".equals(d.activity()) ? "Fishing" : d.activity();
            g.text(font, sub, x + 27, ly + 12, Ui.FAINT, false);
            int vb = cfg().vincentBoost(d.name(), year);
            if (vb > 1) Ui.right(g, font, "§a×" + vb, x + LIST_W - 7, ly + 3, Ui.GOOD);
            if (cfg().dyeHudList.contains(d.name())) Ui.right(g, font, "§8HUD", x + LIST_W - 7, ly + 12, Ui.FAINT);
            ui.area(x + 2, ly, LIST_W - 4, 22, () -> dyeIndex = idx);
            ly += 24;
        }

        int rx = x + LIST_W + 8, rw = w - LIST_W - 8;
        DyeCalc.Dye d = dye();

        // ---- réglages
        int sh = 96;
        Ui.card(g, rx, y, rw, sh);
        g.text(font, d.name(), rx + 8, y + 6, 0xFF000000 | readable(d.color()), false);
        g.text(font, Lang.t("Taux de base : wiki Hypixel SkyBlock"), rx + 8 + font.width(d.name()) + 8, y + 6, Ui.FAINT, false);

        int r1 = y + 21;
        g.text(font, "MF", rx + 8, r1 + 4, Ui.MUTED, false);
        Ui.field(g, rx + 34, r1, 50, 16, mfBox.isFocused());
        if (cfg().dyeMf < 0) g.text(font, "§8auto " + Math.round(autoMf()), rx + 40, r1 + 4, Ui.FAINT, false);

        g.text(font, "Looting", rx + 96, r1 + 4, Ui.MUTED, false);
        int lx = rx + 96 + font.width("Looting") + 6;
        ui.icon(lx, r1, "−", () -> cfg().dyeLooting = Math.max(0, cfg().dyeLooting - 1));
        String lv = String.valueOf(cfg().dyeLooting);
        g.text(font, lv, lx + 24 - font.width(lv) / 2, r1 + 4, Ui.TEXT, false);
        ui.icon(lx + 32, r1, "+", () -> cfg().dyeLooting = Math.min(7, cfg().dyeLooting + 1));

        int vx = lx + 58;
        g.text(font, "Vincent", vx, r1 + 4, Ui.MUTED, false);
        int curV = cfg().vincentBoost(d.name(), year);
        ui.segmented(vx + font.width("Vincent") + 6, r1, 84, new String[]{"×1", "×2", "×3"}, curV - 1, i -> setVincent(d, year, i + 1));

        int r2 = r1 + 22;
        if (d.exclusiveSources()) {
            g.text(font, "Tier", rx + 8, r2 + 4, Ui.MUTED, false);
            String[] tiers = d.sources().stream().map(s -> s.label().replace("Tier ", "")).toArray(String[]::new);
            ui.segmented(rx + 34, r2, 22 * tiers.length, tiers, cfg().dyeTierIndex(d.name(), tiers.length),
                    i -> cfg().dyeTier.put(d.name(), i));
        } else {
            g.text(font, Lang.t("Tous les mobs Diana, selon ta répartition de kills"), rx + 8, r2 + 4, Ui.FAINT, false);
        }
        boolean inHud = cfg().dyeHudList.contains(d.name());
        ui.toggle(rx + rw - 118, r2, 110, Lang.t("Dans le HUD"), inHud, () -> {
            if (!cfg().dyeHudList.remove(d.name())) cfg().dyeHudList.add(d.name());
        });

        int r3 = r2 + 22, colW = (rw - 24) / 4;
        ui.toggle(rx + 8, r3, colW - 6, "Clover +4%", cfg().dyeClover, () -> cfg().dyeClover = !cfg().dyeClover);
        ui.toggle(rx + 8 + colW, r3, colW - 6, "Bucket +1%", cfg().dyeBucket, () -> cfg().dyeBucket = !cfg().dyeBucket);
        ui.toggle(rx + 8 + colW * 2, r3, colW - 6, "Miracle +1%", cfg().dyeMiracle, () -> cfg().dyeMiracle = !cfg().dyeMiracle);
        ui.toggle(rx + 8 + colW * 3, r3, colW - 6, "Palette +1%", cfg().dyePalette, () -> cfg().dyePalette = !cfg().dyePalette);
        if (cfg().vincentYear != year) {
            g.text(font, Lang.t("§cNouvelle année SkyBlock (") + year + Lang.t(") : vérifie les dyes boostés chez Vincent."), rx + 8, r3 + 18, Ui.BAD, false);
        }

        // ---- calcul
        double mf = cfg().dyeMf >= 0 ? cfg().dyeMf : autoMf();
        double mult = DyeCalc.multiplier(mf, cfg().dyeLooting, cfg().dyeBonusPct(), curV);
        List<DyeCalc.Source> sources = DyeTracking.sources(d, cfg());
        Session totals = Stats.total(sessions(d.activity()), d.activity());
        fr.rate.core.RngMeter.State meter = cfg().rngMeters.get(d.activity());
        double rngMult = fr.rate.core.RngMeter.multiplier(meter, d.name());
        DyeCalc.Result r = DyeCalc.compute(sources, totals, mult * rngMult);
        RateConfig.Activity act = cfg().activity(d.activity());
        String unit = act != null ? act.rateBase : "fishing".equals(d.activity()) ? "SC" : "kills";

        // ---- résultat
        int ry = y + sh + 6, rh = 62;
        Ui.card(g, rx, ry, rw, rh);
        g.text(font, String.format(Locale.ROOT, Lang.t("Multiplicateur ×%.2f"), mult * rngMult), rx + 8, ry + 6, Ui.FAINT, false);
        String multText = "";
        long req = fr.rate.core.RngMeter.required(d.name());
        if (req > 0) {
            if (meter == null || meter.stored < 0) {
                multText = Lang.t("§8RNG Meter : tue un boss pour le lire");
            } else {
                double p = fr.rate.core.RngMeter.progress(meter, d.name());
                long left = fr.rate.core.RngMeter.bossesLeft(meter, d.name());
                boolean sel = fr.rate.core.RngMeter.isSelected(meter, d.name());
                multText = String.format(Locale.ROOT, "§dRNG %s / %s (%.1f%%)", Stats.fmt(meter.stored), Stats.fmt(req), 100 * Math.min(1, p))
                        + (sel ? String.format(Locale.ROOT, " ×%.2f", rngMult) : Lang.t(" §8non visé") + (meter.selected != null ? " (" + meter.selected + ")" : ""))
                        + (left >= 0 ? Lang.t(" §7· garanti dans ") + Stats.fmt(left) + " boss" + (sel ? "" : Lang.t(" si visé")) : "");
            }
        }

        String big = "1 / " + Stats.fmt(r.killsPerDye()) + " " + unit;
        g.pose().pushMatrix();
        g.pose().translate(rx + 8, ry + 18);
        g.pose().scale(1.5f, 1.5f);
        g.text(font, big, 0, 0, 0xFF000000 | readable(d.color()), true);
        g.pose().popMatrix();

        int sx = rx + rw - 3 * 70 - 8;
        stat(g, sx, ry + 6, Lang.t("Moyenne"), DyeCalc.hoursText(r.expectedHours()));
        stat(g, sx + 70, ry + 6, "50 %", DyeCalc.hoursText(r.hours50()));
        stat(g, sx + 140, ry + 6, "90 %", DyeCalc.hoursText(r.hours90()));
        g.text(font, Lang.t("temps de farm à ton rythme"), sx, ry + 30, Ui.FAINT, false);

        String so = String.format(Locale.ROOT, Lang.t("Chance de l'avoir déjà eu : %.2f%%"), 100 * r.chanceSoFar());
        g.text(font, so, rx + 8, ry + 40, Ui.MUTED, false);
        if (!multText.isEmpty()) {
            String m = Ui.ellipsis(font, multText, rw - 24 - font.width(so));
            Ui.right(g, font, m, rx + rw - 8, ry + 40, Ui.FAINT);
        }
        Ui.bar(g, rx + 8, ry + 51, rw - 16, 6, r.chanceSoFar(), 0xFF000000 | d.color());

        // ---- détail par source
        int dy = ry + rh + 6, dh = y + h - dy;
        Ui.card(g, rx, dy, rw, dh);
        int c1 = rx + 8, c2 = rx + rw * 38 / 100, c3 = rx + rw * 54 / 100, c4 = rx + rw * 78 / 100, c5 = rx + rw - 8;
        g.text(font, "Source", c1, dy + 6, Ui.FAINT, false);
        g.text(font, "Base", c2, dy + 6, Ui.FAINT, false);
        g.text(font, Lang.t("Avec bonus"), c3, dy + 6, Ui.FAINT, false);
        g.text(font, "Kills", c4, dy + 6, Ui.FAINT, false);
        Ui.right(g, font, "Kills/h", c5, dy + 6, Ui.FAINT);
        g.fill(rx + 6, dy + 16, rx + rw - 6, dy + 17, Ui.BORDER);
        int ty = dy + 20;
        for (DyeCalc.Line l : r.lines()) {
            if (ty > dy + dh - 10) break;
            g.text(font, l.source().label(), c1, ty, Ui.TEXT, false);
            g.text(font, "1/" + Stats.fmt(l.source().oneIn()), c2, ty, Ui.FAINT, false);
            g.text(font, "1/" + Stats.fmt(1 / l.chance()), c3, ty, Ui.PINK, false);
            g.text(font, String.valueOf(l.kills()), c4, ty, Ui.TEXT, false);
            Ui.right(g, font, Stats.fmt(l.killsPerHour()), c5, ty, Ui.MUTED);
            ty += 10;
        }
        if (r.dyesPerHour() <= 0) {
            g.text(font, Lang.t("Pas encore de kills enregistrés : joue une session ou importe tes logs."), c1, ty + 2, Ui.FAINT, false);
        }
    }

    private void stat(GuiGraphicsExtractor g, int x, int y, String label, String value) {
        Ui.round(g, x, y, 64, 22, 0xFF10141C);
        g.text(font, label, x + 5, y + 3, Ui.FAINT, false);
        g.text(font, value, x + 5, y + 12, Ui.TEXT, false);
    }

    private void setVincent(DyeCalc.Dye d, int year, int v) {
        if (cfg().vincentYear != year) { // nouvelle année : on repart de zéro
            cfg().vincentYear = year;
            cfg().vincentBoosts.clear();
        }
        if (v <= 1) cfg().vincentBoosts.remove(d.name());
        else cfg().vincentBoosts.put(d.name(), v);
    }

    /** Éclaircit une couleur trop sombre pour du texte. */
    private static int readable(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int lum = (r * 299 + g * 587 + b * 114) / 1000;
        if (lum >= 120) return rgb & 0xFFFFFF;
        float f = 120f / Math.max(1, lum);
        return (Math.min(255, (int) (r * f)) << 16) | (Math.min(255, (int) (g * f)) << 8) | Math.min(255, (int) (b * f));
    }
}

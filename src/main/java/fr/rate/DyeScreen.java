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

    private static int scroll, sourceIndex;

    private EditBox mfBox, countBox;

    public DyeScreen(Screen parent) {
        super("Rate — dyes", parent);
    }

    @Override
    protected String category() {
        return fr.rate.core.Rivals.DYES;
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

    private static int indexOf(String name) {
        for (int i = 0; i < DYES.size(); i++) if (DYES.get(i).name().equals(name)) return i;
        return 0;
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
        countBox = new EditBox(font, rightX() + 40, topY() + 47, 60, 10, Component.literal("count"));
        countBox.setBordered(false);
        countBox.setMaxLength(12);
        countBox.setResponder(text -> {
            if (dye().count() != DyeCalc.Count.MANUAL || !countBox.isFocused()) return;
            String key = dye().sources().get(Math.min(sourceIndex, dye().sources().size() - 1)).counterKey(), t = text.replaceAll("[^0-9]", "");
            if (t.isEmpty()) cfg().dyeCounts.remove(key);
            else cfg().dyeCounts.put(key, Long.parseLong(t));
        });
        addRenderableWidget(countBox);
        pick(dyeIndex);
    }

    private void pick(int i) {
        dyeIndex = i;
        source(0);
    }

    /** Source dont on entre le nombre à la main. */
    private void source(int i) {
        sourceIndex = i;
        long n = cfg().dyeCounts.getOrDefault(dye().sources().get(Math.min(i, dye().sources().size() - 1)).counterKey(), 0L);
        countBox.setFocused(false);
        countBox.setValue(n > 0 ? String.valueOf(n) : "");
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX < rightX() - 8) {
            scroll = Math.max(0, scroll + (scrollY > 0 ? -2 : 2));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** D'où vient le nombre d'essais, en une ligne. */
    private static String how(DyeCalc.Dye d) {
        return switch (d.count()) {
            case TRACKER -> Lang.t("Compté par tes trackers");
            case BESTIARY -> Lang.t("Ouvre la page du Bestiary pour lire tes kills");
            case CHAT -> d.name().equals("Brass Dye") ? Lang.t("Visites lues dans le menu des visiteurs et le Logbook") : Lang.t("Compté dans le chat, à partir de cette version");
            case MANUAL -> "";
        };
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
        ui.toggle(x + 6, y + 4, LIST_W - 12, Lang.t("HUD automatique"), cfg().dyeHudAuto, () -> cfg().dyeHudAuto = !cfg().dyeHudAuto);
        int top = y + 23, bottom = y + h - 3, ly = top;
        g.fill(x + 6, top - 2, x + LIST_W - 6, top - 1, Ui.BORDER);
        List<Object> rows = new ArrayList<>(); // titre d'un groupe, ou une dye
        for (String group : fr.rate.core.DyeAuto.GROUPS) {
            rows.add(group);
            rows.addAll(fr.rate.core.DyeAuto.in(group));
        }
        int total = 0;
        for (Object o : rows) total += o instanceof String ? 13 : 24;
        int most = 0, rest = total; // dernier départ qui remplit encore la liste
        while (most < rows.size() && rest > bottom - top) rest -= rows.get(most++) instanceof String ? 13 : 24;
        scroll = Math.max(0, Math.min(scroll, most));
        if (most > 0) {
            int track = bottom - top, thumb = Math.max(12, track * track / total);
            Ui.round(g, x + LIST_W - 3, top + (track - thumb) * scroll / most, 2, thumb, Ui.BORDER_HOVER);
        }
        for (int i = scroll; i < rows.size(); i++) {
            if (rows.get(i) instanceof String group) {
                if (ly + 13 > bottom) break;
                g.text(font, "§l" + Lang.t(group), x + 6, ly + 3, Ui.ACCENT, false);
                ly += 13;
                continue;
            }
            if (ly + 24 > bottom + 2) break;
            DyeCalc.Dye d = (DyeCalc.Dye) rows.get(i);
            final int idx = indexOf(d.name());
            boolean sel = idx == dyeIndex;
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
            String sub = da != null ? da.name : "fishing".equals(d.activity()) ? "Fishing" : "mining".equals(d.activity()) ? "Mining" : d.unitText();
            g.text(font, sub, x + 27, ly + 12, Ui.FAINT, false);
            int vb = cfg().vincentBoost(d.name(), year);
            if (vb > 1) Ui.right(g, font, "§a×" + vb, x + LIST_W - 7, ly + 3, Ui.GOOD);
            if (cfg().dyeHudList.contains(d.name())) Ui.right(g, font, "§8HUD", x + LIST_W - 7, ly + 12, Ui.FAINT);
            ui.area(x + 2, ly, LIST_W - 4, 22, () -> pick(idx));
            ly += 24;
        }

        int rx = x + LIST_W + 8, rw = w - LIST_W - 8;
        DyeCalc.Dye d = dye();

        // ---- réglages
        int sh = 96;
        Ui.card(g, rx, y, rw, sh);
        g.text(font, d.name(), rx + 8, y + 6, 0xFF000000 | readable(d.color()), false);
        g.text(font, Ui.ellipsis(font, Lang.t("Taux de base : wiki Hypixel SkyBlock"), rw - 140 - font.width(d.name())), rx + 8 + font.width(d.name()) + 8, y + 6, Ui.FAINT, false);

        String own = "×" + cfg().dyeOwned.getOrDefault(d.name(), 0L);
        int ox = rx + rw - 72;
        Ui.right(g, font, Lang.t("Obtenue"), ox - 5, y + 6, Ui.MUTED);
        ui.icon(ox, y + 2, "−", () -> {
            if (cfg().dyeOwned.getOrDefault(d.name(), 0L) > 0) cfg().dyeOwned.merge(d.name(), -1L, Long::sum);
        });
        g.text(font, own, ox + 32 - font.width(own) / 2, y + 6, Ui.TEXT, false);
        ui.icon(ox + 48, y + 2, "+", () -> cfg().dyeOwned.merge(d.name(), 1L, Long::sum));

        int r1 = y + 21;
        DyeCalc.Stat stat = DyeCalc.stat(d);
        mfBox.visible = stat == DyeCalc.Stat.MAGIC_FIND;
        int lx = rx + 96 + font.width("Looting") + 6;
        if (stat == DyeCalc.Stat.MAGIC_FIND) {
            g.text(font, "MF", rx + 8, r1 + 4, Ui.MUTED, false);
            Ui.field(g, rx + 34, r1, 50, 16, mfBox.isFocused());
            if (cfg().dyeMf < 0) g.text(font, "§8auto " + Math.round(autoMf()), rx + 40, r1 + 4, Ui.FAINT, false);
            if (d.mobs()) {
                g.text(font, "Looting", rx + 96, r1 + 4, Ui.MUTED, false);
                ui.icon(lx, r1, "−", () -> cfg().dyeLooting = Math.max(0, cfg().dyeLooting - 1));
                String lv = String.valueOf(cfg().dyeLooting);
                g.text(font, lv, lx + 24 - font.width(lv) / 2, r1 + 4, Ui.TEXT, false);
                ui.icon(lx + 32, r1, "+", () -> cfg().dyeLooting = Math.min(7, cfg().dyeLooting + 1));
            }
        } else if (stat == DyeCalc.Stat.OVERBLOOM) {
            String bloom = cfg().overbloom > 0 ? "§e+" + Stats.fmt(cfg().overbloom) + Lang.t(" §8lu dans le chat") : Lang.t("§8lu au prochain RARE CROP");
            g.text(font, "Overbloom " + bloom, rx + 8, r1 + 4, Ui.MUTED, false);
        } else {
            g.text(font, Lang.t("Ni MF ni Overbloom sur cette dye"), rx + 8, r1 + 4, Ui.FAINT, false);
        }

        int vx = lx + 58;
        g.text(font, "Vincent", vx, r1 + 4, Ui.MUTED, false);
        int curV = cfg().vincentBoost(d.name(), year);
        ui.segmented(vx + font.width("Vincent") + 6, r1, 84, new String[]{"×1", "×2", "×3"}, curV - 1, i -> setVincent(d, year, i + 1));

        int r2 = r1 + 22;
        boolean manual = d.count() == DyeCalc.Count.MANUAL;
        if (d.exclusiveSources()) {
            g.text(font, "Tier", rx + 8, r2 + 4, Ui.MUTED, false);
            String[] tiers = d.sources().stream().map(s -> s.label().replace("Tier ", "")).toArray(String[]::new);
            ui.segmented(rx + 34, r2, 22 * tiers.length, tiers, cfg().dyeTierIndex(d.name(), tiers.length),
                    i -> cfg().dyeTier.put(d.name(), i));
        } else {
            g.text(font, manual ? "" : how(d), rx + 8, r2 + 4, Ui.FAINT, false);
        }
        countBox.visible = manual;
        if (manual) { // rien dans le jeu ne le donne : le joueur entre son nombre
            Ui.field(g, rx + 34, r2, 72, 16, countBox.isFocused());
            g.text(font, "×", rx + 8, r2 + 4, Ui.MUTED, false);
            String src = d.sources().get(Math.min(sourceIndex, d.sources().size() - 1)).label();
            g.text(font, Ui.ellipsis(font, src + " §8" + (d.name().equals("Wild Strawberry Dye") ? Lang.t("compté tout seul, modifiable") : Lang.t("à entrer toi-même")), rw - 118 - 120), rx + 112, r2 + 4, Ui.FAINT, false);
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
        if (cfg().vincentYear == year && !"MANUAL".equals(cfg().vincentSource) && !cfg().vincentSource.isEmpty()) {
            StringBuilder sb = new StringBuilder("Vincent : ");
            cfg().vincentBoosts.forEach((n, v) -> sb.append(sb.length() > 10 ? "§8, " : "").append("§f").append(n.replace(" Dye", "")).append(" §a×").append(v));
            g.text(font, Ui.ellipsis(font, sb.toString(), rw - 16), rx + 8, r3 + 18, Ui.MUTED, false);
        } else if (cfg().vincentYear != year) {
            g.text(font, Lang.t("§cNouvelle année SkyBlock (") + year + Lang.t(") : vérifie les dyes boostés chez Vincent."), rx + 8, r3 + 18, Ui.BAD, false);
        }

        // ---- calcul
        double mf = cfg().dyeMf >= 0 ? cfg().dyeMf : autoMf();
        double mult = DyeCalc.multiplier(d, mf, cfg().dyeLooting, cfg().dyeBonusPct(), curV);
        List<DyeCalc.Source> sources = DyeTracking.sources(d, cfg());
        Session totals = Stats.total(sessions(d.activity()), d.activity());
        fr.rate.core.RngMeter.State meter = cfg().rngMeters.get(d.activity());
        double rngMult = fr.rate.core.RngMeter.multiplier(meter, d.name());
        DyeCalc.Result r = DyeCalc.compute(sources, totals, RateMod.killsFor(d.activity()), mult * rngMult);
        double soFar = d.exclusiveSources() ? DyeTracking.row(d, cfg(), RateMod.killsFor(d.activity()), mf, year).chance() : r.chanceSoFar();
        String unit = d.unitText();
        boolean tracked = d.count() == DyeCalc.Count.TRACKER;

        // ---- résultat
        int ry = y + sh + 6, rh = 62;
        Ui.card(g, rx, ry, rw, rh);
        g.text(font, String.format(Locale.ROOT, Lang.t("Multiplicateur ×%.2f"), mult * rngMult * (stat == DyeCalc.Stat.OVERBLOOM ? 1 + Math.max(0, cfg().overbloom) / 100 : 1)), rx + 8, ry + 6, Ui.FAINT, false);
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
                        + (sel ? String.format(Locale.ROOT, " ×%.2f", rngMult) : meter.selected == null ? Lang.t(" §8choix inconnu : ouvre le menu du RNG Meter") : Lang.t(" §8non visé") + " (" + meter.selected + ")")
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

        String so = String.format(Locale.ROOT, Lang.t("Chance de l'avoir déjà eu : %.2f%%"), 100 * soFar);
        g.text(font, so, rx + 8, ry + 40, Ui.MUTED, false);
        if (!multText.isEmpty()) {
            String m = Ui.ellipsis(font, multText, rw - 24 - font.width(so));
            Ui.right(g, font, m, rx + rw - 8, ry + 40, Ui.FAINT);
        }
        Ui.bar(g, rx + 8, ry + 51, rw - 16, 6, soFar, 0xFF000000 | d.color());

        // ---- détail par source
        int dy = ry + rh + 6, dh = y + h - dy;
        Ui.card(g, rx, dy, rw, dh);
        int c1 = rx + 8, c2 = rx + rw * 38 / 100, c3 = rx + rw * 54 / 100, c4 = rx + rw * 78 / 100, c5 = rx + rw - 8;
        g.text(font, "Source", c1, dy + 6, Ui.FAINT, false);
        g.text(font, "Base", c2, dy + 6, Ui.FAINT, false);
        g.text(font, Lang.t("Avec bonus"), c3, dy + 6, Ui.FAINT, false);
        g.text(font, unit, c4, dy + 6, Ui.FAINT, false);
        Ui.right(g, font, tracked ? "/h" : "", c5, dy + 6, Ui.FAINT);
        g.fill(rx + 6, dy + 16, rx + rw - 6, dy + 17, Ui.BORDER);
        int ty = dy + 20, li = 0;
        for (DyeCalc.Line l : r.lines()) {
            if (ty > dy + dh - 10) break;
            final int si = li++;
            if (manual) ui.area(rx + 4, ty - 1, rw - 8, 10, () -> source(si));
            g.text(font, l.source().label(), c1, ty, manual && si == sourceIndex ? Ui.ACCENT : Ui.TEXT, false);
            g.text(font, "1/" + Stats.fmt(l.source().oneIn()), c2, ty, Ui.FAINT, false);
            g.text(font, "1/" + Stats.fmt(1 / l.chance()), c3, ty, Ui.PINK, false);
            g.text(font, String.valueOf(l.kills()), c4, ty, Ui.TEXT, false);
            if (tracked) Ui.right(g, font, Stats.fmt(l.killsPerHour()), c5, ty, Ui.MUTED);
            ty += 10;
        }
        if (manual && ty < dy + dh - 12) {
            g.text(font, Lang.t("Clique sur une ligne pour entrer son nombre."), c1, ty + 2, Ui.FAINT, false);
        } else if (tracked && r.dyesPerHour() <= 0 && ty < dy + dh - 12) {
            g.text(font, Lang.t("Rien de compté pour l'instant : joue une session ou importe tes logs."), c1, ty + 2, Ui.FAINT, false);
        }
    }

    private void stat(GuiGraphicsExtractor g, int x, int y, String label, String value) {
        Ui.round(g, x, y, 64, 22, 0xFF10141C);
        g.text(font, label, x + 5, y + 3, Ui.FAINT, false);
        g.text(font, value, x + 5, y + 12, Ui.TEXT, false);
    }

    private void setVincent(DyeCalc.Dye d, int year, int v) {
        cfg().vincentSource = "MANUAL";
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

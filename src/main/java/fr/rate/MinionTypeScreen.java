package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.InfernoModel;
import fr.rate.core.MinionBook;
import fr.rate.core.MinionData;
import fr.rate.core.MinionEstimate;
import fr.rate.core.MinionFuel;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Stats d'un type de minion : ce que tes minions ont vraiment produit (par minion et par jour, taux des objets rares),
 * le calcul théorique (Inferno) à côté, et le net par jour au fil des jours. Lu dans config/rate/minions/&lt;type&gt;.json.
 */
public class MinionTypeScreen extends BaseScreen {
    private static int period = 1; // 0 = 7 jours, 1 = 30 jours, 2 = tout
    private final String type;
    private long confirmUntil;

    public MinionTypeScreen(Screen parent, String type) {
        super("Rate", parent);
        this.type = type;
    }

    private String name() {
        MinionData.Type t = MinionData.type(type);
        return t == null ? type : t.name;
    }

    @Override
    protected String heading() {
        return "§7· Minions · " + name();
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        ui.button(x, y, 64, 16, "◀ Minions", false,
                () -> minecraft.gui.setScreen(parent instanceof MinionScreen ? parent : new MinionScreen(parent)));
        ui.segmented(x + w - 180, y, 180, new String[]{Lang.t("7 jours"), Lang.t("30 jours"), Lang.t("Tout")}, period, i -> period = i);
        LocalDate since = period == 0 ? LocalDate.now().minusDays(7) : period == 1 ? LocalDate.now().minusDays(30) : null;
        MinionBook.Ledger ledger = RateMod.minions.ledger(type);
        MinionBook.Rates r = MinionBook.rates(ledger, RateMod.prices::price, since);
        int count = RateMod.minions.count(type);
        g.text(font, "§7" + count + Lang.t(" sur l'île · fichier §8config/rate/minions/") + MinionBook.fileName(type), x + 72, y + 4, Ui.MUTED, false);

        int actionsH = 20, chartH = Math.max(50, (int) ((h - 24 - actionsH) * 0.28));
        int cy = y + 24, ch = h - 24 - actionsH - chartH - 6;
        int half = (w - 6) / 2;
        measured(g, r, count, x, cy, half, ch);
        if ("INFERNO".equals(type)) theory(g, r, x + half + 6, cy, w - half - 6, ch);
        else island(g, x + half + 6, cy, w - half - 6, ch);
        chart(g, ledger, x, cy + ch + 6, w, chartH, mouseX, mouseY);

        int ay = y + h - 16;
        ui.button(x, ay, 110, 16, Lang.t("Prix & réglages"), false, () -> minecraft.gui.setScreen(new MinionFuelScreen(this)));
        boolean confirm = System.currentTimeMillis() < confirmUntil;
        String lab = confirm ? Lang.t("§cClique encore pour effacer") : Lang.t("§cEffacer les stats ") + MinionData.type(type).shortName();
        int lw = font.width(lab) + 14;
        ui.button(x + w - lw, ay, lw, 16, lab, false, () -> {
            if (System.currentTimeMillis() < confirmUntil) {
                RateMod.minions.clear(type);
                confirmUntil = 0;
                toast("Stats " + name() + Lang.t(" effacées (copie .bak gardée)"));
            } else {
                confirmUntil = System.currentTimeMillis() + 4000;
            }
        });
    }

    private void measured(GuiGraphicsExtractor g, MinionBook.Rates r, int count, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        g.text(font, Lang.t("Mesuré"), x + 8, y + 6, Ui.ACCENT, false);
        g.text(font, String.format(Locale.ROOT, Lang.t("%.1f j-minion · %d visites"), r.minionDays(), r.intervals())
                + (r.full() > 0 ? " · §c" + r.full() + Lang.t(" plein") : ""), x + 14 + font.width(Lang.t("Mesuré")), y + 6, Ui.FAINT, false);
        int ly = y + 20;
        if (r.minionDays() <= 0) {
            g.text(font, Lang.t("§8Rien encore. Ouvre le menu d'un minion de ce type,"), x + 8, ly, Ui.FAINT, false);
            g.text(font, Lang.t("§8puis reviens quelques heures plus tard."), x + 8, ly + 10, Ui.FAINT, false);
            return;
        }
        g.text(font, Lang.t("§8objet"), x + 8, ly, Ui.FAINT, false);
        Ui.right(g, font, Lang.t("§8total · par minion/j · valeur/j"), x + w - 8, ly, Ui.FAINT);
        ly += 11;
        List<Map.Entry<String, Long>> items = new ArrayList<>(r.items().entrySet());
        items.sort((a, b) -> Double.compare(r.perDay().get(b.getKey()) * Math.max(0, RateMod.prices.price(b.getKey())),
                r.perDay().get(a.getKey()) * Math.max(0, RateMod.prices.price(a.getKey()))));
        int bottom = y + h - 46;
        for (Map.Entry<String, Long> e : items) {
            if (ly + 14 > bottom) break;
            double per = r.perDay().get(e.getKey());
            if (e.getValue() <= 0) continue; // passé dans le compacteur depuis (compté dans le total)
            double p = Math.max(0, RateMod.prices.price(e.getKey()));
            ItemIcons.draw(g, e.getKey(), 0x808080, x + 6, ly - 3);
            String rare = r.resources() > 0 && e.getValue() * 20 < r.resources() ? " §d" + Stats.pct(e.getValue(), r.resources()) : "";
            String right = "§f" + e.getValue() + " §7· " + MinionMenuHud.qty(per) + rare + (p > 0 ? " §a" + Stats.fmt(per * p) : "");
            g.text(font, Ui.ellipsis(font, e.getKey(), w - 40 - font.width(right)), x + 26, ly + 1, Ui.TEXT, false);
            Ui.right(g, font, right, x + w - 8, ly + 1, Ui.TEXT);
            ly += 15;
        }
        int sy = y + h - 44;
        g.fill(x + 8, sy - 3, x + w - 8, sy - 2, Ui.BORDER);
        row(g, x, sy, w, Lang.t("Valeur + pièces / jour"), "§f" + Stats.fmt(r.valuePerDay() + r.coinsPerDay()));
        row(g, x, sy + 10, w, Lang.t("Carburant / jour"), "§c−" + Stats.fmt(r.fuelPerDay()));
        row(g, x, sy + 20, w, Lang.t("§fNet par minion et par jour"), Ui.money(r.netPerDay()));
        if (count > 1) row(g, x, sy + 30, w, "× " + count + Lang.t(" minions sur l'île"), Ui.money(r.netPerDay() * count) + Lang.t("§7/j"));
    }

    /** Calcul théorique Inferno, avec ce qui a été mesuré à côté. */
    private void theory(GuiGraphicsExtractor g, MinionBook.Rates r, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        g.text(font, Lang.t("Calcul (théorique)"), x + 8, y + 6, Ui.ACCENT, false);
        List<MinionBook.Minion> island = RateMod.minions.island();
        MinionBook.Minion rep = null;
        for (MinionBook.Minion m : island) if (type.equals(m.type) && (rep == null || m.tier > rep.tier)) rep = m;
        if (rep == null) {
            rep = new MinionBook.Minion();
            rep.type = type;
            rep.tier = 11;
        }
        InfernoModel.Result res = MinionEstimate.inferno(rep, island, RateMod.config, RateMod.prices::price, RateMod::fuelPrice);
        if (res == null) return;
        MinionFuel f = MinionEstimate.infernoFuel(rep, island);
        String sub = MinionData.roman(rep.tier) + " · " + (f == null ? Lang.t("sans carburant") : MinionFuel.GRADES[f.infernoGrade()] + " · " + f.specialty());
        g.text(font, Ui.ellipsis(font, sub, w - 30 - font.width(Lang.t("Calcul (théorique)"))), x + 14 + font.width(Lang.t("Calcul (théorique)")), y + 6, Ui.FAINT, false);
        int ly = y + 20;
        g.text(font, "§7" + MinionMenuHud.secs(res.seconds()) + Lang.t(" par action · ")
                + Stats.fmt(res.harvestsPerDay()) + Lang.t(" récoltes/j"), x + 8, ly, Ui.MUTED, false);
        ly += 12;
        g.text(font, Lang.t("§8objet"), x + 8, ly, Ui.FAINT, false);
        Ui.right(g, font, Lang.t("§8attendu/j · mesuré/j"), x + w - 8, ly, Ui.FAINT);
        ly += 11;
        for (Map.Entry<String, Double> e : res.itemsPerDay().entrySet()) {
            if (ly + 14 > y + h - 38) break;
            Double got = r.perDay().get(e.getKey());
            // Super Compactor : 1 Very Crude Gabagool = 192 Crude Gabagool, on compte les deux ensemble
            boolean raw = e.getKey().equals(InfernoModel.GABAGOOL), packed = e.getKey().equals(InfernoModel.COMPACTED);
            if (raw || packed) {
                double crude = r.perDay().getOrDefault(InfernoModel.GABAGOOL, 0.0)
                        + r.perDay().getOrDefault(InfernoModel.COMPACTED, 0.0) * InfernoModel.PER_COMPACTED;
                got = crude <= 0 ? null : raw ? crude : crude / InfernoModel.PER_COMPACTED;
            }
            ItemIcons.draw(g, e.getKey(), 0x808080, x + 6, ly - 3);
            String right = "§f" + MinionMenuHud.qty(e.getValue()) + " §7· " + (got == null ? "§80" : "§f" + MinionMenuHud.qty(got));
            g.text(font, Ui.ellipsis(font, e.getKey(), w - 40 - font.width(right)), x + 26, ly + 1, Ui.TEXT, false);
            Ui.right(g, font, right, x + w - 8, ly + 1, Ui.TEXT);
            ly += 15;
        }
        int sy = y + h - 34;
        g.fill(x + 8, sy - 3, x + w - 8, sy - 2, Ui.BORDER);
        row(g, x, sy, w, Lang.t("Valeur · carburant / jour"), "§f" + Stats.fmt(res.valuePerDay()) + " §c−" + Stats.fmt(res.fuelPerDay()));
        row(g, x, sy + 10, w, Lang.t("§fNet par minion et par jour"), "≈ " + Ui.money(res.netPerDay()));
        row(g, x, sy + 20, w, "§8bonus +" + Math.round(res.celsiusPct() + res.otherPct()) + " % · eyedrops " + (f != null && InfernoModel.usesEyedrops(f.key(), RateMod.config.minionEyedrops) ? "−" + Stats.fmt(RateMod.priceOf(InfernoModel.EYEDROPS)) + Lang.t("/j") : Lang.t("non")), "");
    }

    /** Minions de ce type sur l'île : tier, dernière visite, dernier relevé. */
    private void island(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        g.text(font, Lang.t("Sur ton île"), x + 8, y + 6, Ui.ACCENT, false);
        int ly = y + 22;
        long now = System.currentTimeMillis();
        List<MinionBook.Minion> list = new ArrayList<>();
        for (MinionBook.Minion m : RateMod.minions.island()) if (type.equals(m.type)) list.add(m);
        if (list.isEmpty()) {
            g.text(font, Lang.t("§8Plus aucun minion de ce type : ses stats restent ici."), x + 8, ly, Ui.FAINT, false);
            return;
        }
        for (MinionBook.Minion m : list) {
            if (ly > y + h - 12) break;
            String when = m.lastClose > 0 ? Lang.t("visité il y a ") + Stats.duration(now - m.lastClose) : Lang.t("pas encore ouvert");
            long n = 0;
            for (long v : m.lastGain.values()) n += Math.max(0, v);
            g.text(font, "§f" + MinionData.roman(m.tier) + " §8" + m.key, x + 8, ly, Ui.TEXT, false);
            Ui.right(g, font, "§7" + when + (m.lastGainMs > 0 ? " · §f+" + n + Lang.t(" §7en ") + Stats.duration(m.lastGainMs) : ""), x + w - 8, ly, Ui.MUTED);
            ly += 11;
        }
    }

    /** Net par minion et par jour, jour par jour (14 derniers jours suivis). */
    private void chart(GuiGraphicsExtractor g, MinionBook.Ledger l, int x, int y, int w, int h, int mouseX, int mouseY) {
        Ui.card(g, x, y, w, h);
        g.text(font, Lang.t("Net par minion et par jour"), x + 8, y + 5, Ui.TEXT, false);
        List<MinionBook.Day> days = l.days.size() > 14 ? l.days.subList(l.days.size() - 14, l.days.size()) : l.days;
        if (days.isEmpty()) {
            g.text(font, Lang.t("§8Pas encore de jour suivi"), x + 8, y + 20, Ui.FAINT, false);
            return;
        }
        double[] v = new double[days.size()];
        double hi = 0, lo = 0;
        for (int i = 0; i < days.size(); i++) {
            MinionBook.Day d = days.get(i);
            double md = d.minionMs / 86_400_000.0;
            double val = RateMod.prices.value(d.items) + d.coins - d.fuelCost;
            v[i] = md > 0 ? val / md : 0;
            hi = Math.max(hi, v[i]);
            lo = Math.min(lo, v[i]);
        }
        double span = Math.max(1, hi - lo);
        int plotY = y + 17, plotH = h - 30;
        int zero = plotY + (int) Math.round(plotH * hi / span);
        g.fill(x + 8, zero, x + w - 8, zero + 1, Ui.BORDER_HOVER);
        int slot = Math.max(4, (w - 16) / days.size()), bw = Math.min(26, slot - 4);
        String tip = null;
        for (int i = 0; i < days.size(); i++) {
            int bx = x + 8 + i * slot + (slot - bw) / 2;
            int bh = Math.max(1, (int) Math.round(plotH * Math.abs(v[i]) / span));
            boolean over = mouseX >= x + 8 + i * slot && mouseX < x + 8 + (i + 1) * slot && mouseY >= plotY && mouseY < plotY + plotH;
            int top = v[i] >= 0 ? zero - bh : zero + 1;
            Ui.round(g, bx, top, bw, bh, v[i] < 0 ? Ui.BAD : over ? 0xFFFFD166 : Ui.ACCENT);
            String lab = days.get(i).date.substring(8) + "/" + days.get(i).date.substring(5, 7);
            if (slot >= 30 || i % 2 == 0) g.text(font, lab, bx, plotY + plotH + 3, Ui.FAINT, false);
            if (over) {
                MinionBook.Day d = days.get(i);
                tip = d.date + " · " + Ui.money(v[i]) + Lang.t("§7/j par minion · ") + String.format(Locale.ROOT, Lang.t("%.1f j-minion"), d.minionMs / 86_400_000.0);
            }
        }
        if (tip != null) {
            int tw = font.width(tip) + 10;
            int tx = Math.min(mouseX + 8, x + w - tw), ty = mouseY - 16;
            Ui.round(g, tx, ty, tw, 14, 0xF0202736);
            Ui.outline(g, tx, ty, tw, 14, Ui.ACCENT);
            g.text(font, tip, tx + 5, ty + 3, Ui.MUTED, false);
        }
    }

    private void row(GuiGraphicsExtractor g, int x, int y, int w, String label, String value) {
        g.text(font, label, x + 8, y, Ui.MUTED, false);
        Ui.right(g, font, value, x + w - 8, y, Ui.TEXT);
    }
}

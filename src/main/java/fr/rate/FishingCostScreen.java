package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Costs;
import fr.rate.core.FishingData;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Profit réel de la pêche : loot + pièces − appâts consommés.
 * Les appâts sont mesurés sur la baisse du stock du sac (aperçu du slot 9) ; sans aperçu,
 * un appât par lancer moins la préservation, avec l'appât par défaut choisi ici s'il n'est pas détecté.
 */
public class FishingCostScreen extends BaseScreen {
    private static int scope = 2;
    private long confirmUntil;
    private String activityId;

    public FishingCostScreen(Screen parent, String activityId) {
        super("Rate", parent);
        this.activityId = activityId;
    }

    @Override
    protected String heading() {
        return Lang.t("§7· pêche : profit & appâts");
    }

    private static RateConfig cfg() {
        return RateMod.config;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        RateConfig.Activity act = cfg().activity(activityId);
        if (act == null) act = HubScreen.group("fishing").get(0);
        final RateConfig.Activity a = act;

        ui.button(x, y, 52, 16, Lang.t("◀ Retour"), false, this::onClose);
        int tx = x + 58;
        List<RateConfig.Activity> spots = new ArrayList<>();
        RateConfig.Activity all = cfg().activity(fr.rate.core.AllFishing.ID);
        if (all != null) spots.add(all);
        if (!a.virtual || a == all) for (RateConfig.Activity o : HubScreen.group("fishing")) if (o.id.equals(a.id) || RateScreen.hasData(o)) spots.add(o);
        int space = x + w - 222 - tx;
        for (RateConfig.Activity o : spots) {
            int tw = Math.min(font.width(o.name) + 12, space / Math.max(1, spots.size()) - 1);
            ui.tab(tx, y, tw, o.name, o.id.equals(a.id), () -> activityId = o.id);
            tx += tw + 1;
        }
        ui.segmented(x + w - 216, y, 216, new String[]{"Session", Lang.t("Ce mois"), "Total"}, scope, i -> scope = i);

        // ---- réglages
        int lw = Math.min(270, w / 2 - 4), ly = y + 24, lh = h - 24;
        Ui.card(g, x, ly, lw, lh);
        g.text(font, Lang.t("Réglages (toute la pêche)"), x + 8, ly + 6, Ui.ACCENT, false);
        int ry = ly + 22;
        ui.toggle(x + 8, ry, lw - 16, Lang.t("Retirer les appâts du profit"), cfg().fishingCosts.enabled,
                () -> cfg().fishingCosts.enabled = !cfg().fishingCosts.enabled);
        ry += 18;
        ui.toggle(x + 8, ry, lw - 16, Lang.t("Compter le craft des Whale Box"), cfg().whaleBoxCraft, () -> cfg().whaleBoxCraft = !cfg().whaleBoxCraft);
        ry += 20;

        g.text(font, Lang.t("Appât si non détecté"), x + 8, ry, Ui.TEXT, false);
        ry += 12;
        List<String> baits = new ArrayList<>();
        baits.add(Lang.t("Aucun"));
        baits.addAll(FishingData.get().baits);
        String cur = cfg().fishingCosts.defaultBait == null || cfg().fishingCosts.defaultBait.equals("Aucun") ? Lang.t("Aucun") : cfg().fishingCosts.defaultBait;
        int idx = Math.max(0, baits.indexOf(cur));
        ui.icon(x + 8, ry, "◀", () -> setBait(baits, (idx - 1 + baits.size()) % baits.size()));
        ItemIcons.draw(g, cur, 0x808080, x + 30, ry);
        double bp = RateMod.prices.price(cur);
        g.text(font, Ui.ellipsis(font, cur, lw - 120), x + 50, ry + 4, Ui.TEXT, false);
        Ui.right(g, font, bp > 0 ? Stats.fmt(bp) : "§8—", x + lw - 30, ry + 4, Ui.MUTED);
        ui.icon(x + lw - 24, ry, "▶", () -> setBait(baits, (idx + 1) % baits.size()));
        ry += 20;
        g.text(font, Lang.t("§8sert seulement si le stock du sac n'est pas lu"), x + 8, ry, Ui.FAINT, false);
        ry += 18;

        g.text(font, Lang.t("Préservation d'appât"), x + 8, ry + 4, Ui.TEXT, false);
        String pres = String.format(Locale.ROOT, "%.0f %%", cfg().fishingCosts.preservation);
        ui.icon(x + lw - 76, ry, "−", () -> cfg().fishingCosts.preservation = Math.max(0, cfg().fishingCosts.preservation - 5));
        g.text(font, pres, x + lw - 46 - font.width(pres) / 2, ry + 4, Ui.TEXT, false);
        ui.icon(x + lw - 24, ry, "+", () -> cfg().fishingCosts.preservation = Math.min(100, cfg().fishingCosts.preservation + 5));
        ry += 22;
        g.text(font, Lang.t("§8Appâts mesurés sur le stock du sac (aperçu du"), x + 8, ry, Ui.FAINT, false);
        g.text(font, Lang.t("§8slot 9) : seule la baisse du stock compte."), x + 8, ry + 10, Ui.FAINT, false);
        g.text(font, Lang.t("§8Sans aperçu : 1 par lancer − préservation."), x + 8, ry + 20, Ui.FAINT, false);
        ry += 34;
        // check-up du sac d'appâts
        fr.rate.core.BaitStock st = CastDetector.STOCK;
        g.text(font, Lang.t("Sac d'appâts"), x + 8, ry, Ui.TEXT, false);
        Ui.right(g, font, st.name() == null ? Lang.t("§8tiens ta canne pour le lire") : "§f" + st.name() + Lang.t(" §7· reste §f") + st.remaining(),
                x + lw - 8, ry, Ui.MUTED);

        // effacer le loot de pêche (en deux clics)
        boolean confirm = System.currentTimeMillis() < confirmUntil;
        ui.button(x + 8, ly + lh - 24, lw - 16, 16, confirm ? Lang.t("§cClique encore pour confirmer") : Lang.t("Effacer tout le loot de pêche"), confirm, () -> {
            if (System.currentTimeMillis() < confirmUntil) {
                int n = RateMod.clearFishingLoot();
                confirmUntil = 0;
                toast(Lang.t("Loot effacé dans ") + n + Lang.t(" session(s) de pêche"));
            } else {
                confirmUntil = System.currentTimeMillis() + 4000;
            }
        });

        // ---- résultat
        int rx = x + lw + 8, rw = w - lw - 8;
        Ui.card(g, rx, ly, rw, lh);
        List<Session> sessions = scoped(a);
        Session t = Stats.total(sessions, a.id);
        double coins = t.coins, loot = Stats.grossProfit(t, RateMod.prices) - coins;
        Costs.Breakdown c = Costs.of(t, cfg(), RateMod.prices);
        double net = loot + coins - c.total();
        String title = new String[]{Lang.t("Session en cours"), Lang.t("Ce mois"), "Total"}[scope];
        g.text(font, title, rx + 8, ly + 6, Ui.ACCENT, false);
        g.text(font, t.get("spawned") + " SC · " + t.get("casts") + Lang.t(" lancers · ") + Stats.duration(t.activeMs),
                rx + 14 + font.width(title), ly + 6, Ui.FAINT, false);
        int y2 = ly + 24;
        y2 = row(g, rx, y2, rw, Lang.t("Valeur du loot"), "§f" + Stats.fmt(loot));
        fr.rate.core.BaitCraft.Craft box = fr.rate.core.BaitCraft.of(t.drops, RateMod.prices);
        if (box != null && box.worth()) y2 = row(g, rx, y2, rw, Lang.t("§8  dont craft de ") + box.boxes() + " Whale Box", "§8+" + Stats.fmt(box.bonus()));
        y2 = row(g, rx, y2, rw, Lang.t("Pièces"), "§f" + Stats.fmt(coins));
        y2 = row(g, rx, y2, rw, Lang.t("Appâts utilisés §8(") + c.baits() + ")", c.baitCost() > 0 ? "§c−" + Stats.fmt(c.baitCost()) : "§80");
        if (c.shurikens() > 0) y2 = row(g, rx, y2, rw, "Shurikens §8(" + c.shurikens() + " × " + Stats.fmt(Costs.shurikenPrice(cfg(), RateMod.prices)) + ")", "§c−" + Stats.fmt(c.shurikenCost()));
        for (Map.Entry<String, Long> e : t.counters.entrySet()) {
            if (y2 > ly + lh - 80) break;
            String label, right;
            if (e.getKey().startsWith("baitUsed:")) { // mesuré : baisse du stock du sac
                label = e.getKey().substring(9);
                right = e.getValue() + Lang.t(" consommés");
            } else if (e.getKey().startsWith("bait:")) { // estimé : un par lancer
                String b = e.getKey().substring(5);
                label = (b.equals("?") ? Lang.t("non détecté (") + cur + ")" : b.equals("none") ? Lang.t("sans appât") : b) + Lang.t(" §8(estimé)");
                right = e.getValue() + Lang.t(" lancers");
            } else {
                continue;
            }
            g.text(font, "§8  " + Ui.ellipsis(font, label, rw - 100), rx + 8, y2, Ui.FAINT, false);
            Ui.right(g, font, "§8" + right, rx + rw - 8, y2, Ui.FAINT);
            y2 += 10;
        }
        g.fill(rx + 8, y2 + 2, rx + rw - 8, y2 + 3, Ui.BORDER);
        y2 += 8;
        g.pose().pushMatrix();
        g.pose().translate(rx + 8, y2);
        g.pose().scale(1.6f, 1.6f);
        g.text(font, Lang.t("Profit net : ") + Ui.money(net), 0, 0, Ui.TEXT, true);
        g.pose().popMatrix();
        y2 += 22;
        double hours = t.hours();
        long sc = t.get("spawned");
        y2 = row(g, rx, y2, rw, Lang.t("Par heure"), Ui.money(net / hours));
        y2 = row(g, rx, y2, rw, Lang.t("Par sea creature"), sc > 0 ? Ui.money(net / sc) : "§8—");
        double cpc = Stats.castsPerCatch(t);
        y2 = row(g, rx, y2, rw, Lang.t("Lancers par SC"), cpc > 0 ? String.format(Locale.ROOT, "%.1f", cpc) : "§8—");
        y2 = row(g, rx, y2, rw, "Loot share", String.valueOf(t.get("lootShare")));
        y2 = row(g, rx, y2, rw, "Cocooned", String.valueOf(t.get("cocooned")));
        row(g, rx, y2, rw, "Double hooks", t.get("doubleHooks") + String.format(Locale.ROOT, " §8(%.1f%%)", Stats.doubleHookPct(t)));
    }

    private List<Session> scoped(RateConfig.Activity a) {
        List<Session> out = new ArrayList<>();
        Session live = RateMod.tracker.current(a.id);
        if (scope == 0) {
            if (live != null) out.add(live);
            return out;
        }
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.YearMonth now = java.time.YearMonth.now(zone);
        List<Session> all = new ArrayList<>(RateMod.history.of(a.id));
        if (live != null) all.add(live);
        for (Session s : all) {
            if (scope == 2 || java.time.YearMonth.from(java.time.Instant.ofEpochMilli(s.start).atZone(zone)).equals(now)) out.add(s);
        }
        return out;
    }

    private int row(GuiGraphicsExtractor g, int x, int y, int w, String label, String value) {
        g.text(font, label, x + 8, y, Ui.MUTED, false);
        Ui.right(g, font, value, x + w - 8, y, Ui.TEXT);
        return y + 12;
    }

    /** Le premier choix (« Aucun ») s'enregistre vide : il ne dépend pas de la langue. */
    private void setBait(List<String> baits, int i) {
        cfg().fishingCosts.defaultBait = i == 0 ? null : baits.get(i);
    }
}

package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Costs;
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
 * Calculateur de profit réel d'un slayer : valeur du loot + pièces − prix des quêtes − shurikens lancés.
 * Les réglages s'appliquent partout (HUD, graphiques, menu).
 */
public class ProfitScreen extends BaseScreen {
    private static int scope = 2; // 0 = session en cours, 1 = ce mois, 2 = total
    private String activityId;
    private EditBox priceBox;

    public ProfitScreen(Screen parent, String activityId) {
        super("Rate", parent);
        this.activityId = activityId;
    }

    @Override
    protected String heading() {
        return Lang.t("§7· profit & coûts");
    }

    private RateConfig cfg() {
        return RateMod.config;
    }

    @Override
    protected void init() {
        priceBox = new EditBox(font, 0, 0, 70, 10, Component.literal(Lang.t("Prix")));
        priceBox.setBordered(false);
        priceBox.setMaxLength(12);
        double p = cfg().slayerCosts.shurikenPrice;
        priceBox.setValue(p >= 0 ? Stats.fmt(p) : "");
        priceBox.setResponder(text -> cfg().slayerCosts.shurikenPrice = text.isBlank() ? -1 : PricesScreen.parsePrice(text));
        addRenderableWidget(priceBox);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        RateConfig.Activity a = cfg().activity(activityId);
        if (a == null) a = HubScreen.group("slayer").get(0);
        final RateConfig.Activity act = a;

        // ---- onglets des slayers + portée
        ui.button(x, y, 52, 16, Lang.t("◀ Retour"), false, this::onClose);
        int tx = x + 58;
        List<RateConfig.Activity> sl = HubScreen.group("slayer");
        int tabSpace = x + w - 222 - tx;
        for (RateConfig.Activity o : sl) {
            int tw = Math.min(font.width(o.name) + 14, tabSpace / Math.max(1, sl.size()) - 2);
            ui.tab(tx, y, tw, RateScreen.hasData(o) ? o.name : "§8" + o.name, o.id.equals(act.id), () -> activityId = o.id);
            tx += tw + 2;
        }
        ui.segmented(x + w - 216, y, 216, new String[]{"Session", Lang.t("Ce mois"), "Total"}, scope, i -> scope = i);

        // ---- réglages (gauche)
        int lw = Math.min(260, w / 2 - 4), ly = y + 24;
        int lh = h - 24;
        Ui.card(g, x, ly, lw, lh);
        g.text(font, Lang.t("Réglages"), x + 8, ly + 6, Ui.ACCENT, false);
        int ry = ly + 22;

        g.text(font, Lang.t("Shurikens par boss"), x + 8, ry + 4, Ui.TEXT, false);
        String spb = trim(cfg().slayerCosts.shurikensPerBoss);
        ui.icon(x + lw - 70, ry, "−", () -> cfg().slayerCosts.shurikensPerBoss = Math.max(0, cfg().slayerCosts.shurikensPerBoss - 1));
        g.text(font, spb, x + lw - 44 - font.width(spb) / 2, ry + 4, Ui.TEXT, false);
        ui.icon(x + lw - 26, ry, "+", () -> cfg().slayerCosts.shurikensPerBoss += 1);
        g.text(font, Lang.t("§8anciennes sessions ; maintenant ils sont comptés"), x + 8, ry + 17, Ui.FAINT, false);
        ry += 30;

        g.text(font, Lang.t("Prix d'un shuriken"), x + 8, ry + 4, Ui.TEXT, false);
        int fx = x + lw - 88;
        Ui.field(g, fx, ry, 80, 16, priceBox.isFocused());
        priceBox.setX(fx + 4);
        priceBox.setY(ry + 4);
        double auto = autoShuriken();
        ry += 18;
        g.text(font, cfg().slayerCosts.shurikenPrice >= 0 ? Lang.t("§8prix manuel (vide = automatique)")
                : auto > 0 ? Lang.t("§8auto : 2 Sun Gecko Essence = ") + Stats.fmt(auto) : Lang.t("§cprix auto introuvable : tape le prix"), x + 8, ry, Ui.FAINT, false);
        ry += 16;

        ui.toggle(x + 8, ry, lw - 16, Lang.t("Compter le prix des quêtes"), cfg().slayerCosts.questCost,
                () -> cfg().slayerCosts.questCost = !cfg().slayerCosts.questCost);
        ry += 18;
        ui.toggle(x + 8, ry, lw - 16, Lang.t("Aatrox −50 % si le maire est inconnu"), cfg().slayerCosts.aatrox,
                () -> cfg().slayerCosts.aatrox = !cfg().slayerCosts.aatrox);
        ry += 22;

        g.text(font, Lang.t("Prix des quêtes ") + act.name, x + 8, ry, Ui.MUTED, false);
        ry += 12;
        String[] tiers = {"I", "II", "III", "IV", "V"};
        for (String t : tiers) {
            long c = Costs.questCost(cfg(), act.id, t);
            if (c <= 0) continue;
            g.text(font, "Tier " + t, x + 14, ry, Ui.FAINT, false);
            Ui.right(g, font, Stats.fmt(c), x + lw - 10, ry, Ui.TEXT);
            ry += 10;
        }

        // ---- résultat (droite)
        int rx = x + lw + 8, rw = w - lw - 8;
        Ui.card(g, rx, ly, rw, lh);
        List<Session> sessions = scoped(act);
        Session t = Stats.total(sessions, act.id);
        Session live = RateMod.tracker.current(act.id);
        double coins = t.coins, loot = Stats.grossProfit(t, RateMod.prices) - coins;
        Costs.Breakdown c = Costs.of(t, cfg(), RateMod.prices);
        double net = loot + coins - c.total();
        long bosses = t.get("bosses");

        String title = new String[]{Lang.t("Session en cours"), Lang.t("Ce mois"), "Total"}[scope];
        g.text(font, title, rx + 8, ly + 6, Ui.ACCENT, false);
        g.text(font, bosses + Lang.t(" boss · ") + Stats.duration(t.activeMs), rx + 14 + font.width(title), ly + 6, Ui.FAINT, false);
        int y2 = ly + 24;
        y2 = row(g, rx, y2, rw, Lang.t("Valeur du loot"), "§f" + Stats.fmt(loot));
        y2 = row(g, rx, y2, rw, Lang.t("Pièces ramassées"), "§f" + Stats.fmt(coins));
        y2 = row(g, rx, y2, rw, Lang.t("Quêtes §8(") + c.quests() + ")", c.questCost() > 0 ? "§c−" + Stats.fmt(c.questCost()) : "§80");
        y2 = row(g, rx, y2, rw, "Shurikens §8(" + c.shurikens() + " × " + Stats.fmt(Costs.shurikenPrice(cfg(), RateMod.prices)) + ")",
                c.shurikenCost() > 0 ? "§c−" + Stats.fmt(c.shurikenCost()) : "§80");
        g.fill(rx + 8, y2 + 2, rx + rw - 8, y2 + 3, Ui.BORDER);
        y2 += 8;

        g.pose().pushMatrix();
        g.pose().translate(rx + 8, y2);
        g.pose().scale(1.6f, 1.6f);
        g.text(font, Lang.t("Profit net : ") + (net >= 0 ? "§a" : "§c") + Stats.fmt(net), 0, 0, Ui.TEXT, true);
        g.pose().popMatrix();
        y2 += 22;
        double hours = t.hours();
        y2 = row(g, rx, y2, rw, Lang.t("Par heure"), (net >= 0 ? "§a" : "§c") + Stats.fmt(net / hours));
        y2 = row(g, rx, y2, rw, Lang.t("Par boss"), bosses > 0 ? (net >= 0 ? "§a" : "§c") + Stats.fmt(net / bosses) : "§8—");
        y2 = row(g, rx, y2, rw, Lang.t("Sans les coûts"), "§7" + Stats.fmt((loot + coins) / hours) + "/h");
        if (bosses == 0) g.text(font, Lang.t("Aucun boss pour cette période."), rx + 8, y2 + 6, Ui.FAINT, false);
    }

    private double autoShuriken() {
        double keep = cfg().slayerCosts.shurikenPrice;
        cfg().slayerCosts.shurikenPrice = -1;
        double p = Costs.shurikenPrice(cfg(), RateMod.prices);
        cfg().slayerCosts.shurikenPrice = keep;
        return p;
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
            if (scope == 2 || java.time.YearMonth.from(java.time.Instant.ofEpochMilli(s.start).atZone(zone)).equals(now)) {
                if (s == live) {
                    Session copy = Stats.total(List.of(s), a.id);
                    copy.dropValue = RateMod.prices.value(s.drops);
                    out.add(copy);
                } else {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private int row(GuiGraphicsExtractor g, int x, int y, int w, String label, String value) {
        g.text(font, label, x + 8, y, Ui.MUTED, false);
        Ui.right(g, font, value, x + w - 8, y, Ui.TEXT);
        return y + 12;
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }
}

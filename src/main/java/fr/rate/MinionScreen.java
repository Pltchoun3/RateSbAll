package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.MinionBook;
import fr.rate.core.MinionData;
import fr.rate.core.MinionEstimate;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Menu des minions : une carte par type (ceux de ton île et ceux que tu as eus), avec le profit par jour
 * calculé (≈, Inferno) et mesuré sur tes visites. Chaque type a son fichier dans config/rate/minions/.
 */
public class MinionScreen extends BaseScreen {
    public MinionScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String category() {
        return fr.rate.core.Rivals.MINIONS;
    }

    @Override
    protected String heading() {
        return "§7· Minions";
    }

    /** Résumé d'un type pour sa carte. */
    /** @param islandNet net par jour de tous les minions de ce type (chacun avec son tier), @param tiers « VIII ×1 · VI ×9 » */
    record Card(String type, int count, int maxTier, MinionBook.Rates rates, MinionEstimate.Est est, double islandNet, String tiers) {
        double sortKey() {
            if (est != null) return islandNet;
            return rates.enough() ? rates.netPerDay() * Math.max(1, count) : -1e18 + count;
        }
    }

    static List<Card> cards() {
        List<MinionBook.Minion> island = RateMod.minions.island();
        Map<String, int[]> onIsland = new LinkedHashMap<>();
        Map<String, MinionBook.Minion> best = new LinkedHashMap<>();
        Map<String, Map<Integer, Integer>> tiers = new LinkedHashMap<>();
        for (MinionBook.Minion m : island) {
            int[] c = onIsland.computeIfAbsent(m.type, k -> new int[2]);
            c[0]++;
            c[1] = Math.max(c[1], m.tier);
            tiers.computeIfAbsent(m.type, k -> new java.util.TreeMap<>()).merge(m.tier, 1, Integer::sum);
            MinionBook.Minion b = best.get(m.type);
            if (b == null || m.tier > b.tier || (m.fuelKey != null && b.fuelKey == null)) best.put(m.type, m);
        }
        List<String> types = new ArrayList<>(onIsland.keySet());
        for (MinionBook.Ledger l : RateMod.minions.ledgers()) if (!types.contains(l.type) && !l.days.isEmpty()) types.add(l.type);
        List<Card> out = new ArrayList<>();
        for (String t : types) {
            MinionBook.Rates r = MinionBook.rates(RateMod.minions.ledger(t), RateMod.prices::price, java.time.LocalDate.now().minusDays(30));
            MinionBook.Minion b = best.get(t);
            MinionEstimate.Est est = b == null ? null : MinionEstimate.of(b, island, r, RateMod.config, RateMod.prices::price, RateMod::fuelPrice);
            int[] c = onIsland.getOrDefault(t, new int[2]);
            double islandNet = MinionEstimate.islandNet(t, island, r, RateMod.config, RateMod.prices::price, RateMod::fuelPrice);
            out.add(new Card(t, c[0], c[1], r, est, islandNet, MinionEstimate.tiers(tiers.getOrDefault(t, Map.of()))));
        }
        out.sort((a, b) -> Double.compare(b.sortKey(), a.sortKey()));
        return out;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        ui.button(x, y, 52, 16, "◀ Menu", false, this::onClose);
        ui.button(x + w - 110, y, 110, 16, Lang.t("Prix & réglages"), false, () -> minecraft.gui.setScreen(new MinionFuelScreen(this)));
        ui.button(x + w - 222, y, 106, 16, Lang.t("★ Minion rentable"), true, () -> minecraft.gui.setScreen(new MinionProfitScreen(this)));

        List<Card> cards = cards();
        int total = 0;
        double net = 0;
        boolean any = false;
        for (Card c : cards) {
            total += c.count();
            if (c.est() != null) {
                net += c.islandNet();
                any = true;
            }
        }
        // ce qui attend dans les minions et leurs coffres (vu à ta dernière visite de chacun)
        double waiting = 0;
        for (MinionBook.Minion m : RateMod.minions.island()) waiting += RateMod.prices.value(m.storage) + RateMod.prices.value(m.chest);
        int[] tab = MinionScan.tab;
        String count = tab != null ? tab[0] + "/" + tab[1] : String.valueOf(total);
        String line = Lang.t("§7Sur ton île : §f") + count + " minion" + (total > 1 || tab != null ? "s" : "")
                + (any ? " §7· net " + Ui.money(net) + Lang.t("§7/j") : "") + (waiting > 0 ? Lang.t(" §7· à récolter §f≈ ") + Stats.fmt(waiting) : "");
        boolean below = font.width(line) > w - 60 - 228; // pas la place à côté des boutons : dessous
        g.text(font, Ui.ellipsis(font, line, w - 4), below ? x : x + 60, below ? y + 20 : y + 4, Ui.MUTED, false);

        // état du scan de l'île (diagnostic : config/rate/minion_scan.txt)
        g.text(font, Lang.t("§8Scan : ") + MinionScan.status, x, y + h - 9, Ui.FAINT, false);

        if (cards.isEmpty()) {
            int ly = y + 40;
            for (String l : new String[]{
                    Lang.t("§fAucun minion suivi pour l'instant."),
                    "",
                    Lang.t("§7Va sur ton île : Rate repère tes minions autour de toi (HUD des minions proches)."),
                    Lang.t("§7Ouvre le menu d'un minion : un panneau calcule son carburant, sa vitesse et son profit."),
                    Lang.t("§7À chaque visite, ce qu'il a produit depuis la dernière part dans le fichier de son type"),
                    Lang.t("§7(config/rate/minions/<type>.json), gardé même si tu retires le minion de l'île."),
                    "",
                    Lang.t("§7« Minion rentable » : compare tous les minions, même ceux que tu n'as pas."),
                    Lang.t("§7Pense à mettre le prix de ton carburant (achat ou craft) dans « Prix & réglages ».")}) {
                g.text(font, l, x + 8, ly, Ui.TEXT, false);
                ly += 12;
            }
            return;
        }

        int cols = w >= 520 ? 3 : 2, gap = 6;
        int cw = (w - gap * (cols - 1)) / cols, ch = 62;
        int top = y + (below ? 32 : 24);
        for (int i = 0; i < cards.size(); i++) {
            int cx = x + (i % cols) * (cw + gap), cy = top + (i / cols) * (ch + gap);
            if (cy + ch > y + h) break;
            card(g, cards.get(i), cx, cy, cw, ch, mouseX, mouseY);
        }
    }

    private void card(GuiGraphicsExtractor g, Card c, int x, int y, int w, int h, int mouseX, int mouseY) {
        MinionData.Type t = MinionData.type(c.type());
        String name = t == null ? c.type() : t.shortName();
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        Ui.round(g, x, y, w, h, over ? Ui.CARD_HOVER : Ui.CARD);
        Ui.outline(g, x, y, w, h, over ? Ui.ACCENT : Ui.BORDER);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, c.count() > 0 ? Ui.ACCENT : 0xFF3A4152);
        int tier = c.maxTier() > 0 ? c.maxTier() : t == null ? 1 : t.maxTier();
        g.pose().pushMatrix();
        g.pose().translate(x + 8, y + 7);
        g.pose().scale(1.25f, 1.25f);
        ItemIcons.draw(g, (t == null ? c.type() : t.name) + " " + MinionData.roman(tier), 0xFFB020, 0, 0);
        g.pose().popMatrix();
        g.text(font, "§l" + name, x + 32, y + 7, Ui.TEXT, false);
        g.text(font, c.count() > 0 ? "§a×" + c.count() + Lang.t(" sur l'île §8· ") + c.tiers() : Lang.t("§8plus sur l'île (stats gardées)"),
                x + 32, y + 18, Ui.MUTED, false);
        int ly = y + 32;
        if (c.est() != null) {
            double per = c.count() > 0 ? c.islandNet() / c.count() : c.est().netPerDay();
            line(g, x, ly, w, c.est().measured() ? Lang.t("Net par minion") : Lang.t("Net par minion §8(calcul)"), (c.est().measured() ? "" : "≈ ")
                    + Ui.money(per) + Lang.t("§7/j"));
            ly += 10;
        }
        line(g, x, ly, w, Lang.t("Mesuré"), c.rates().minionDays() > 0 ? Ui.money(c.rates().netPerDay()) + "§7/j §8· "
                + String.format(java.util.Locale.ROOT, Lang.t("%.1f j"), c.rates().minionDays()) : Lang.t("§8rien encore"));
        ly += 10;
        if (c.count() > 1 && c.est() != null) line(g, x, ly, w, Lang.t("Toute l'île"), Ui.money(c.islandNet()) + Lang.t("§7/j"));
        ui.area(x, y, w, h, () -> minecraft.gui.setScreen(new MinionTypeScreen(this, c.type())));
    }

    private void line(GuiGraphicsExtractor g, int x, int y, int w, String label, String value) {
        g.text(font, label, x + 8, y, Ui.MUTED, false);
        Ui.right(g, font, value, x + w - 8, y, Ui.TEXT);
    }

    static String fmtDays(double d) {
        return Stats.fmt(d);
    }
}

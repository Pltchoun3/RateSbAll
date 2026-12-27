package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.Map;

/** Menu d'un groupe d'activités : un bouton par boss (Slayer) ou par lieu (Fishing), avec ses chiffres principaux. */
public class GroupMenuScreen extends BaseScreen {
    private static final Map<String, String> ICON = Map.ofEntries(
            Map.entry("revenant", "Revenant Flesh"), Map.entry("tarantula", "Tarantula Web"), Map.entry("sven", "Wolf Tooth"),
            Map.entry("voidgloom", "Null Sphere"), Map.entry("inferno", "Derelict Ashe"), Map.entry("riftstalker", "Coven Seal"),
            Map.entry("hub", "Prismarine Shard"), Map.entry("water", "Raw Cod"), Map.entry("bayou", "Overflowing Trash Can"),
            Map.entry("crimson", "Magmafish"), Map.entry("hollows", "Worm Membrane"), Map.entry("mines", "Mithril"),
            Map.entry("winter", "Ice Bait"), Map.entry("spooky", "Werewolf Skin"), Map.entry("festival", "Shark Fin"),
            Map.entry("mining_dwarven", "Mithril"), Map.entry("mining_glacite", "Umber"), Map.entry("mining_corpses", "Glacite Jewel"), Map.entry("mining_hollows", "Fine Ruby Gemstone"),
            Map.entry("lotus", "Lotus"), Map.entry("moonglade", "Raw Salmon"), Map.entry("torrhus", "Helix Log"));
    private static final Map<String, Integer> COLOR = Map.ofEntries(
            Map.entry("revenant", 0x74A12E), Map.entry("tarantula", 0xCB4154), Map.entry("sven", 0xB2FFFF),
            Map.entry("voidgloom", 0xB05BD6), Map.entry("inferno", 0xE25822), Map.entry("riftstalker", 0xD0304A),
            Map.entry("hub", 0x5CD7FF), Map.entry("water", 0x3F76E4), Map.entry("bayou", 0x6B8E23), Map.entry("crimson", 0xFF5533),
            Map.entry("hollows", 0xC080FF), Map.entry("mines", 0x8FA8B8), Map.entry("winter", 0xBFE8FF),
            Map.entry("mining_dwarven", 0x7FD8A0), Map.entry("mining_glacite", 0x7FC8FF), Map.entry("mining_corpses", 0xFFC45A), Map.entry("mining_hollows", 0xE56BFF),
            Map.entry("spooky", 0xFF9A1F), Map.entry("festival", 0x2E9BDB), Map.entry("lotus", 0xFF8FD0),
            Map.entry("moonglade", 0x9FD3C7), Map.entry("torrhus", 0xD9A066));

    private final String group;

    public GroupMenuScreen(Screen parent, String group) {
        super("Rate", parent);
        this.group = group;
    }

    @Override
    protected String category() {
        return group;
    }

    @Override
    protected String heading() {
        return "§7· " + ("fishing".equals(group) ? "Fishing" : "mining".equals(group) ? "Mining" : "Slayer");
    }

    static String icon(String id) {
        return ICON.getOrDefault(id, "Fishing Rod");
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean fishing = "fishing".equals(group), mining = "mining".equals(group);
        ui.button(x, y, 52, 16, "◀ Menu", false, this::onClose);
        g.text(font, fishing ? Lang.t("Choisis un lieu de pêche") : mining ? Lang.t("Le lieu est reconnu tout seul") : Lang.t("Choisis un boss"), x + 60, y + 4, Ui.MUTED, false);
        // effacer toute la section (avec confirmation), en haut à droite
        String resetLabel = fishing ? Lang.t("§cEffacer la pêche") : mining ? Lang.t("§cEffacer le minage") : Lang.t("§cEffacer le Slayer");
        int rw = font.width(resetLabel) + 14;
        ui.button(x + w - rw, y, rw, 16, resetLabel, false, () -> minecraft.gui.setScreen(HardResetScreen.group(this, group)));
        if (fishing) {
            long pending = RateMod.tracker.pendingCasts();
            if (pending > 0) Ui.right(g, font, "§b" + pending + Lang.t(" lancer(s) en attente de la première sea creature"), x + w - rw - 8, y + 4, Ui.MUTED);
        }

        List<RateConfig.Activity> acts = HubScreen.group(group);
        if (RateMod.config.activity(fr.rate.core.Spooky.ID) != null && fishing) acts.add(RateMod.config.activity(fr.rate.core.Spooky.ID));
        RateConfig.Activity all = fishing ? RateMod.config.activity(fr.rate.core.AllFishing.ID) : null;
        int gap = 6, cols = fishing || mining ? 4 : 3, rows = (acts.size() + cols - 1) / cols;
        int top = y + 24, actionsH = 22;
        if (all != null) {
            banner(g, all, x, top, w, 32, mouseX, mouseY);
            top += 32 + gap;
        }
        int cw = (w - gap * (cols - 1)) / cols;
        int ch = Math.min(mining ? 130 : 96, (h - (top - y) - actionsH - gap * (rows - 1)) / Math.max(1, rows));
        for (int i = 0; i < acts.size(); i++) {
            RateConfig.Activity a = acts.get(i);
            int cx = x + (i % cols) * (cw + gap), cy = top + (i / cols) * (ch + gap);
            card(g, a, cx, cy, cw, ch, mouseX, mouseY, fishing);
        }

        int ay = y + h - 16;
        if (!mining) ui.button(x, ay, 110, 16, Lang.t("Profit & coûts"), false, () -> minecraft.gui.setScreen(fishing
                ? new FishingCostScreen(this, firstWithData(acts)) : new ProfitScreen(this, firstWithData(acts))));
        int bx = mining ? x - 114 : x;
        ui.button(bx + 114, ay, 50, 16, "Dyes", false, () -> minecraft.gui.setScreen(new DyeScreen(this)));
        ui.button(bx + 168, ay, 70, 16, "Animations", false, () -> minecraft.gui.setScreen(new AnimationScreen(this)));
        ui.button(bx + 336, ay, 48, 16, Lang.t("Sons"), false, () -> minecraft.gui.setScreen(new SoundScreen(this)));
        if (mining) ui.button(bx + 388, ay, 120, 16, Lang.t("HUD, alertes et aides"), true, () -> minecraft.gui.setScreen(new MineScreen(this)));
        if (!mining && !fishing) ui.button(bx + 388, ay, 130, 16, Lang.t("Aide pendant le boss"), true, () -> minecraft.gui.setScreen(new SlayerHelpScreen(this)));
        if (fishing) ui.button(bx + 388, ay, 84, 16, "Mobs & loots", false, () -> minecraft.gui.setScreen(new MobLootScreen(this, firstWithData(acts))));
        if (fishing) ui.button(bx + 476, ay, 100, 16, Lang.t("Mobs et lootshare"), false, () -> minecraft.gui.setScreen(new FishingMobsScreen(this)));
        ui.button(bx + 242, ay, 90, 16, Lang.t("Prix des objets"), false, () -> minecraft.gui.setScreen(new PricesScreen(this, firstWithData(acts))));
    }

    /** « Tout » : toute la pêche réunie, sur toute la largeur. */
    private void banner(GuiGraphicsExtractor g, RateConfig.Activity a, int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean data = RateScreen.hasData(a), over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        Ui.round(g, x, y, w, h, over ? Ui.CARD_HOVER : Ui.CARD);
        Ui.outline(g, x, y, w, h, over ? Ui.ACCENT : Ui.BORDER);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, data ? Ui.ACCENT : 0xFF3A4152);
        ItemIcons.draw(g, "Fishing Rod", 0xFFB020, x + 9, y + 8);
        g.text(font, Lang.t("§lTout"), x + 30, y + 7, data ? Ui.TEXT : Ui.MUTED, false);
        int left = x + 30 + Math.max(font.width(Lang.t("§lTout")), font.width(Lang.t("tous les lieux"))) + 14;
        List<Session> list = data ? HubScreen.sessionsOf(List.of(a)) : List.of();
        g.text(font, Lang.t("§8tous les lieux"), x + 30, y + 18, Ui.FAINT, false);
        ui.area(x, y, w, h, () -> minecraft.gui.setScreen(new RateScreen(a.id, this)));
        if (!data) {
            g.text(font, Lang.t("§8pas encore joué"), left, y + 12, Ui.FAINT, false);
            return;
        }
        Session t = Stats.total(list, a.id);
        double cpc = Stats.castsPerCatch(t);
        java.util.Locale l = java.util.Locale.ROOT;
        String[][] cells = {
                {Lang.t("Profit net"), Ui.money(Stats.profit(t, RateMod.prices)) + " §8" + Stats.fmt(Stats.profitPerHour(t, RateMod.prices)) + "/h"},
                {"SC", t.get("spawned") + " §8" + Stats.fmt(Stats.perHour(t, "spawned")) + "/h"},
                {Lang.t("Temps"), Stats.duration(t.activeMs) + " §8" + list.size() + " sess."},
                {"Double hook", t.get("doubleHooks") + String.format(l, " §8%.1f%%", Stats.doubleHookPct(t))},
                {Lang.t("Loot share · Cocon"), t.get("lootShare") + " · " + t.get("cocooned")},
                {Lang.t("Lancers/SC"), cpc > 0 ? String.format(l, "%.1f", cpc) : "—"}};
        int cx = left;
        for (String[] c : cells) { // autant de chiffres que la largeur le permet
            int cw = Math.max(font.width(c[0]), font.width(c[1]));
            if (cx + cw > x + w - 8) break;
            g.text(font, c[0], cx, y + 7, Ui.MUTED, false);
            g.text(font, c[1], cx, y + 18, Ui.TEXT, false);
            cx += Math.max(cw + 16, (x + w - 8 - left) / cells.length);
        }
    }

    private static String firstWithData(List<RateConfig.Activity> acts) {
        for (RateConfig.Activity a : acts) if (RateScreen.hasData(a)) return a.id;
        return acts.isEmpty() ? "diana" : acts.get(0).id;
    }

    private void card(GuiGraphicsExtractor g, RateConfig.Activity a, int x, int y, int w, int h, int mouseX, int mouseY, boolean fishing) {
        boolean data = RateScreen.hasData(a);
        int color = 0xFF000000 | COLOR.getOrDefault(a.id, 0xFFB020);
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        Ui.round(g, x, y, w, h, over ? Ui.CARD_HOVER : Ui.CARD);
        Ui.outline(g, x, y, w, h, over ? color : Ui.BORDER);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, data ? color : 0xFF3A4152);

        g.pose().pushMatrix();
        g.pose().translate(x + 8, y + 7);
        g.pose().scale(1.5f, 1.5f);
        ItemIcons.draw(g, icon(a.id), color & 0xFFFFFF, 0, 0);
        g.pose().popMatrix();

        g.text(font, "§l" + a.name, x + 36, y + 8, data ? Ui.TEXT : Ui.MUTED, false);
        Session live = RateMod.tracker.current(a.id);
        String tier = fishing ? null : RateMod.tracker.tier(a.id);
        g.text(font, live != null ? Lang.t("§aen cours") + (tier != null && !"?".equals(tier) ? " · Tier " + tier : "") : data ? "" : Lang.t("§8pas encore joué"),
                x + 36, y + 19, Ui.MUTED, false);

        if (data && h >= 52) {
            Session t = Stats.total(HubScreen.sessionsOf(List.of(a)), a.id);
            int ly = y + 34;
            if (fishing) {
                ly = line(g, x, ly, w, "SC", t.get("spawned") + "  §8" + Stats.fmt(Stats.perHour(t, "spawned")) + "/h", y + h);
                double cpc = Stats.castsPerCatch(t);
                ly = line(g, x, ly, w, Lang.t("Lancers/SC"), cpc > 0 ? String.format(java.util.Locale.ROOT, "%.1f", cpc) : "—", y + h);
                ly = line(g, x, ly, w, "Double hook", t.get("doubleHooks") + String.format(java.util.Locale.ROOT, "  §8%.1f%%", Stats.doubleHookPct(t)), y + h);
                ly = line(g, x, ly, w, Lang.t("Loot share · Cocon"), t.get("lootShare") + " · " + t.get("cocooned"), y + h);
            } else if (fr.rate.core.Mining.is(a)) {
                ly = line(g, x, ly, w, Lang.t("Temps"), Stats.duration(t.activeMs), y + h);
                for (String k : a.hudKeys) ly = line(g, x, ly, w, Stats.pretty(k), Stats.fmt(t.get(k)) + "  §8" + Stats.fmt(Stats.perHour(t, k)) + "/h", y + h);
                double[] keys = fr.rate.core.Mining.keys(t, RateMod.prices);
                if (keys[0] > 0) ly = line(g, x, ly, w, Lang.t("Clés"), (long) keys[0] + "  §c-" + Stats.fmt(keys[1]), y + h);
            } else {
                ly = line(g, x, ly, w, "Boss", t.get("bosses") + "  §8" + Stats.fmt(Stats.perHour(t, "bosses")) + "/h", y + h);
                ly = line(g, x, ly, w, Lang.t("Temps"), Stats.duration(t.activeMs), y + h);
            }
            line(g, x, ly, w, Lang.t("Profit net"), Ui.money(Stats.profit(t, RateMod.prices)) + "  §8"
                    + Stats.fmt(Stats.profitPerHour(t, RateMod.prices)) + "/h", y + h);
        }
        ui.area(x, y, w, h, () -> minecraft.gui.setScreen(new RateScreen(a.id, this)));
    }

    private int line(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int limit) {
        if (y > limit - 10) return y;
        g.text(font, label, x + 8, y, Ui.MUTED, false);
        Ui.right(g, font, value, x + w - 8, y, Ui.TEXT);
        return y + 10;
    }
}

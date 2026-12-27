package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.HtmlExporter;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** /rate : menu principal. Diana, Slayer, Fishing, Mining, Minions, puis les outils communs. */
public class HubScreen extends BaseScreen {
    public HubScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String heading() {
        return "§7· menu";
    }

    /** Version, GitHub, Discord et réglages. */
    @Override
    protected void titleBar(GuiGraphicsExtractor g, int right) {
        int x = right - 16;
        ui.button(x, py + 5, 16, 14, "⚙", false, () -> minecraft.gui.setScreen(new SettingsScreen(this)));
        for (Logo l : new Logo[]{Logo.DISCORD, Logo.GITHUB}) {
            String name = l == Logo.GITHUB ? "GitHub" : "Discord", url = l == Logo.GITHUB ? Links.GITHUB : Links.DISCORD;
            int w = font.width(name) + 23;
            x -= w + 3;
            ui.button(x, py + 5, w, 14, "", false, () -> Links.open(url));
            l.draw(g, x + 4, py + 6, 12);
            g.text(font, name, x + 19, py + 8, ui.hover(x, py + 5, w, 14) ? 0xFFFFFFFF : Ui.TEXT, false);
        }
        int pw = font.width("Party finder") + 12;
        x -= pw + 3;
        ui.button(x, py + 5, pw, 14, "Party finder", false, () -> minecraft.gui.setScreen(new PartyFinderScreen(this)));
        String v = Updates.label();
        int vw = font.width(v);
        if (x - vw - 8 < px + 90) return;
        g.text(font, v, x - vw - 8, py + 8, Ui.TEXT, false);
        if (Updates.outdated()) ui.area(x - vw - 10, py + 5, vw + 4, 14, () -> Links.open(Links.RELEASES));
    }

    /** Sessions (historique + en cours) de toutes les activités d'un groupe ou d'une activité. */
    static List<Session> sessionsOf(List<RateConfig.Activity> acts) {
        List<Session> out = new ArrayList<>();
        for (RateConfig.Activity a : acts) {
            out.addAll(RateMod.history.of(a.id));
            Session live = RateMod.tracker.current(a.id);
            if (live != null) out.add(live);
        }
        return out;
    }

    static List<RateConfig.Activity> group(String group) {
        List<RateConfig.Activity> out = new ArrayList<>();
        for (RateConfig.Activity a : RateMod.config.activities) if (group.equals(a.group) && !a.virtual) out.add(a);
        return out;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        int gap = 8;
        int cw = (w - gap * 4) / 5, tw = (w - gap * 3) / 4;
        // en bas : deux rangées de quatre boutons, sous les grandes cartes
        int toolH = Math.max(18, Math.min(38, (h - 130 - gap * 2) / 2));
        int ch = Math.min(150, h - (toolH + gap) * 2);
        int cy = y + Math.max(0, (h - ch - (toolH + gap) * 2) / 2);

        RateConfig.Activity diana = RateMod.config.activity("diana");
        if (diana != null) {
            Session t = Stats.total(sessionsOf(List.of(diana)), "diana");
            bigCard(g, x, cy, cw, ch, "Diana", "Griffin Feather", 0xFFB78CFF, new String[]{
                    t.get("burrows") + " burrows · " + t.get("mobs") + " mobs",
                    Stats.duration(t.activeMs) + " · " + Stats.fmt(Stats.perHour(t, "burrows")) + " burrows/h",
                    Ui.money(Stats.profit(t, RateMod.prices)) + Lang.t(" §7de profit")},
                    true, mouseX, mouseY, () -> minecraft.gui.setScreen(new RateScreen("diana", this)));
        }
        List<RateConfig.Activity> slayers = group("slayer");
        Session st = Stats.total(sessionsOf(slayers), "slayer");
        int active = 0;
        for (RateConfig.Activity a : slayers) if (RateScreen.hasData(a)) active++;
        bigCard(g, x + cw + gap, cy, cw, ch, "Slayer", "Wolf Tooth", 0xFFFF6B6B, new String[]{
                st.get("bosses") + Lang.t(" boss · ") + active + " slayer" + (active > 1 ? "s" : ""),
                Stats.duration(st.activeMs) + " · " + Stats.fmt(Stats.perHour(st, "bosses")) + " boss/h",
                Ui.money(grossNet(slayers)) + Lang.t(" §7de profit net")},
                true, mouseX, mouseY, () -> minecraft.gui.setScreen(new GroupMenuScreen(this, "slayer")));
        List<RateConfig.Activity> spots = group("fishing");
        Session ft = Stats.total(sessionsOf(spots), "fishing");
        int places = 0;
        for (RateConfig.Activity a : spots) if (RateScreen.hasData(a)) places++;
        bigCard(g, x + (cw + gap) * 2, cy, cw, ch, "Fishing", "Fishing Rod", 0xFF5CD7FF, new String[]{
                ft.get("spawned") + " SC · " + places + Lang.t(" lieu") + (places > 1 ? fr.rate.core.Lang.french ? "x" : "s" : ""),
                Stats.duration(ft.activeMs) + " · " + Stats.fmt(Stats.perHour(ft, "spawned")) + " SC/h",
                Ui.money(grossNet(spots)) + Lang.t(" §7de profit net")},
                true, mouseX, mouseY, () -> minecraft.gui.setScreen(new GroupMenuScreen(this, "fishing")));

        // minions : nombre sur l'île, profit par jour (calcul Inferno / mesuré)
        List<MinionScreen.Card> mc = MinionScreen.cards();
        int onIsland = 0;
        double mNet = 0;
        boolean mAny = false;
        for (MinionScreen.Card c : mc) {
            onIsland += c.count();
            if (c.est() != null) {
                mNet += c.islandNet();
                mAny = true;
            }
        }
        List<RateConfig.Activity> mines = group("mining");
        Session dt = Stats.total(sessionsOf(mines), "mining");
        bigCard(g, x + (cw + gap) * 3, cy, cw, ch, "Mining", "Mithril", 0xFF7FD8A0, new String[]{
                dt.get("corpses") + " corpses · " + dt.get("commissions") + " commissions",
                Stats.duration(dt.activeMs) + " · " + Stats.fmt(Stats.perHour(dt, "mined")) + Lang.t(" minerais/h"),
                Ui.money(grossNet(mines)) + Lang.t(" §7de profit net")},
                true, mouseX, mouseY, () -> minecraft.gui.setScreen(new GroupMenuScreen(this, "mining")));
        bigCard(g, x + (cw + gap) * 4, cy, cw, ch, "Minions", "Inferno Minion XI", 0xFFFFAA00, new String[]{
                onIsland + Lang.t(" sur l'île · ") + mc.size() + " type" + (mc.size() > 1 ? "s" : ""),
                mAny ? "net " + Ui.money(mNet) + Lang.t(" §7/ jour") : Lang.t("ouvre un minion pour le calculer"),
                Lang.t("stats gardées par type")},
                true, mouseX, mouseY, () -> minecraft.gui.setScreen(new MinionScreen(this)));

        record Tool(String label, String hint, String icon, int color, Runnable open) {}
        Tool[] tools = {
                new Tool("Dyes", Lang.t("chances, compteurs"), "BRUSH", 0xE25822, () -> minecraft.gui.setScreen(new DyeScreen(this))),
                new Tool(Lang.t("Prix des objets"), Lang.t("Bazaar, AH, manuel"), "GOLD_INGOT", 0xFFD84A, () -> minecraft.gui.setScreen(new PricesScreen(this, "diana"))),
                new Tool("Animations", Lang.t("drops et roulette"), "FIREWORK_ROCKET", 0xFF7BFF, () -> minecraft.gui.setScreen(new AnimationScreen(this))),
                new Tool(Lang.t("Sons"), Lang.t("alertes, sons du jeu"), "NOTE_BLOCK", 0x55FF55, () -> minecraft.gui.setScreen(new SoundScreen(this))),
                new Tool(Lang.t("Éditer les HUD"), Lang.t("place, taille, lignes"), "PAINTING", 0x5CD7FF, () -> minecraft.gui.setScreen(new HudPickScreen(this))),
                new Tool(Lang.t("Importer les logs"), Lang.t("anciennes sessions"), "WRITABLE_BOOK", 0xB78CFF, () -> {
                    RateMod.startImport();
                    toast(Lang.t("Import lancé : le résultat arrive dans le chat"));
                }),
                new Tool(Lang.t("Exporter en HTML"), Lang.t("rapport à partager"), "MAP", 0x9FD3C7, () -> {
                    try {
                        Path out = HtmlExporter.export(RateMod.dir.resolve("rate-report.html"), RateMod.config, RateMod.history.all());
                        toast(Lang.t("Rapport créé : config/rate/") + out.getFileName());
                    } catch (Exception e) {
                        toast(Lang.t("§cExport impossible : ") + e.getMessage());
                    }
                }),
                new Tool("§cHard reset", Lang.t("tout effacer"), "TNT", 0xFF5555, () -> minecraft.gui.setScreen(new HardResetScreen(this)))};
        for (int i = 0; i < tools.length; i++) {
            Tool t = tools[i];
            tool(g, x + (i % 4) * (tw + gap), cy + ch + gap + (i / 4) * (toolH + gap), tw, toolH, t.label(), t.hint(), t.icon(), t.color(), mouseX, mouseY, t.open());
        }
    }

    /** Bouton du menu : icône, nom et courte description (cachée si la place manque). */
    private void tool(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, String hint, String icon, int color,
                      int mouseX, int mouseY, Runnable open) {
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        Ui.round(g, x, y, w, h, over ? Ui.CARD_HOVER : Ui.CARD);
        Ui.outline(g, x, y, w, h, over ? 0xFF000000 | color : Ui.BORDER);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, 0xFF000000 | color);
        ItemIcons.drawVanilla(g, icon, color, x + 8, y + (h - 16) / 2);
        boolean two = h >= 28;
        g.text(font, Ui.ellipsis(font, label, w - 34), x + 30, y + (two ? h / 2 - 10 : (h - 8) / 2), Ui.TEXT, false);
        if (two) g.text(font, Ui.ellipsis(font, hint, w - 34), x + 30, y + h / 2 + 2, Ui.MUTED, false);
        ui.area(x, y, w, h, open);
    }

    /** Profit net cumulé, slayer par slayer (les coûts dépendent du boss). */
    private static double grossNet(List<RateConfig.Activity> acts) {
        double sum = 0;
        for (RateConfig.Activity a : acts) sum += Stats.profit(Stats.total(sessionsOf(List.of(a)), a.id), RateMod.prices);
        return sum;
    }

    private void bigCard(GuiGraphicsExtractor g, int x, int y, int w, int h, String title, String icon, int accent,
                         String[] lines, boolean enabled, int mouseX, int mouseY, Runnable onClick) {
        boolean over = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        Ui.round(g, x, y, w, h, over ? Ui.CARD_HOVER : Ui.CARD);
        Ui.outline(g, x, y, w, h, over ? accent : Ui.BORDER);
        g.fill(x + 1, y + 1, x + w - 1, y + 3, enabled ? accent : 0xFF3A4152);

        // icône ×3 centrée
        g.pose().pushMatrix();
        g.pose().translate(x + w / 2f - 24, y + 16);
        g.pose().scale(3, 3);
        ItemIcons.draw(g, icon, accent & 0xFFFFFF, 0, 0);
        g.pose().popMatrix();
        if (!enabled) Ui.round(g, x + w / 2 - 26, y + 14, 52, 52, 0xA0121620);

        g.pose().pushMatrix();
        g.pose().translate(x + w / 2f, y + 74);
        g.pose().scale(1.5f, 1.5f);
        g.centeredText(font, "§l" + title, 0, 0, enabled ? Ui.TEXT : Ui.FAINT);
        g.pose().popMatrix();
        List<String> shown = new ArrayList<>();
        for (String l : lines) { // une ligne trop longue est coupée à ses points
            if (font.width(l) <= w - 10) shown.add(l);
            else shown.addAll(List.of(l.split(" · ")));
        }
        int step = shown.size() > 3 ? 11 : 12, ly = y + (shown.size() > 3 ? 89 : 92);
        for (String l : shown) {
            if (l.isEmpty() || ly > y + h - 10) continue;
            String t = Ui.ellipsis(font, l, w - 8);
            g.text(font, t, x + (w - font.width(t)) / 2, ly, enabled ? Ui.MUTED : Ui.FAINT, false);
            ly += step;
        }
        ui.area(x, y, w, h, onClick);
    }
}

package fr.rate;

import fr.rate.core.MinionData;
import fr.rate.core.MinionProfit;
import fr.rate.core.MinionProfit.Mod;
import fr.rate.core.MinionProfit.Result;
import fr.rate.core.MinionProfit.Setup;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * « Minion rentable » : à gauche ta configuration (ce qui est dans le minion, puis les bonus de l'île),
 * à droite tous les minions classés par profit. Un clic sur un minion montre le détail du calcul.
 */
public class MinionProfitScreen extends BaseScreen {
    private static final int ROW = 17, LINE = 20;
    private static final String[] CATS = {"Tous", "Mines", "Ferme", "Mobs", "Bois", "Pêche"};
    private static int tab, cat, detailTab;

    /** Un choix de la liste ouverte à gauche. */
    private record Choice(String id, String name, String desc, String icon) {}

    private String pickTitle;
    private List<Choice> choices = List.of();
    private String picked;
    private Consumer<String> onPick;
    private String detail;
    private int pickScroll, rankScroll, setupScroll;
    private int leftEnd;

    // ---- classement calculé en arrière-plan (le choix automatique essaie des milliers de combinaisons)
    private volatile List<Result> ranking = List.of();
    private volatile String done = "";
    private volatile MinionProfit.Market market;
    /** Le minion détaillé à chaque tier, et pour quel calcul. */
    private List<Result> tiers = List.of();
    private String tiersFor = "";
    private String asked = "";
    private volatile int run;

    public MinionProfitScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String heading() {
        return "§7· Minion rentable";
    }

    private static Setup setup() {
        if (RateMod.config.minionSetup == null) RateMod.config.minionSetup = new Setup();
        return RateMod.config.minionSetup;
    }

    private static String mayor() {
        return MinionProfit.mayorOf(setup(), RateMod.mayors == null ? null : RateMod.mayors.current());
    }

    private void refresh() {
        Setup s = MinionProfit.copy(setup());
        String mayor = mayor();
        boolean eye = RateMod.config.minionEyedrops;
        String key = new com.google.gson.Gson().toJson(s) + mayor + eye + RateMod.prices.version() + RateMod.prices.itemsLoaded() + RateMod.prices.ahScanTime();
        if (key.equals(asked)) return;
        asked = key;
        int id = ++run;
        Thread t = new Thread(() -> {
            MinionProfit.Market m = MinionProfit.market(RateMod.prices, s.sell, RateMod::manualFuelPrice);
            List<Result> r = MinionProfit.ranking(s, mayor, eye, m, () -> id != run);
            if (r != null && id == run) {
                market = m;
                ranking = r;
                done = key;
            }
        }, "Rate-minions");
        t.setDaemon(true);
        t.start();
    }

    /** Pour les aperçus : attend la fin du calcul. */
    void await() throws InterruptedException {
        refresh();
        for (int i = 0; i < 600 && !asked.equals(done); i++) Thread.sleep(50);
    }

    @Override
    public void onClose() {
        run++; // calcul en cours abandonné
        super.onClose();
    }

    // ------------------------------------------------------------------ rendu

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        refresh();
        ui.button(x, y, 52, 16, "◀ Retour", false, this::onClose);
        boolean busy = !asked.equals(done);
        String state = !RateMod.prices.loaded() ? "§eprix en chargement…" : busy ? "§ecalcul…"
                : setup().horizon > 0 ? "§8classé par profit, craft remboursé sur " + days(setup().horizon) : "§8classé par profit, sans le prix du craft";
        g.text(font, Ui.ellipsis(font, state, w - 64), x + 60, y + 4, Ui.MUTED, false);

        int lw = Math.max(170, Math.min(250, w * 2 / 5)), top = y + 22, lh = h - 22;
        leftEnd = x + lw;
        Ui.card(g, x, top, lw, lh);
        if (pickTitle != null) picker(g, x, top, lw, lh);
        else if (detail != null) detail(g, x, top, lw, lh);
        else settings(g, x, top, lw, lh);
        ranking(g, x + lw + 6, top, w - lw - 6, lh, busy);
    }

    // ---- à gauche : configuration

    /** Une ligne de réglage : libellé, valeur, action au clic. {@code on} : null = liste, sinon interrupteur. */
    private record Opt(String label, String value, String icon, Boolean on, Runnable action) {}

    private void settings(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        ui.segmented(x + 6, y + 6, w - 12, new String[]{"Dans le minion", w < 200 ? "Bonus" : "Bonus externes"}, tab, i -> {
            tab = i;
            setupScroll = 0;
        });
        List<Opt> rows = tab == 0 ? inside() : outside();
        int top = y + 27, visible = Math.max(1, (h - 30) / ROW);
        setupScroll = Math.max(0, Math.min(setupScroll, rows.size() - visible));
        for (int i = 0; i < visible && i + setupScroll < rows.size(); i++) {
            Opt o = rows.get(i + setupScroll);
            int ry = top + i * ROW;
            if (o.on() != null) {
                ui.toggle(x + 8, ry + 1, w - 16, o.label(), o.on(), o.action());
                continue;
            }
            boolean over = ui.hover(x + 4, ry, w - 8, ROW - 1);
            if (over) Ui.round(g, x + 4, ry, w - 8, ROW - 1, Ui.CARD_HOVER);
            g.text(font, o.label(), x + 8, ry + 4, Ui.MUTED, false);
            int right = x + w - 18, room = right - (x + 14 + font.width(o.label())) - (o.icon() == null ? 0 : 18);
            String v = Ui.ellipsis(font, o.value(), Math.max(20, room));
            Ui.right(g, font, v, right, ry + 4, over ? 0xFFFFFFFF : Ui.TEXT);
            if (o.icon() != null) ItemIcons.draw(g, o.icon(), 0x808080, right - font.width(v) - 18, ry);
            g.text(font, "▸", x + w - 14, ry + 4, over ? Ui.ACCENT : Ui.FAINT, false);
            ui.area(x + 4, ry, w - 8, ROW - 1, o.action());
        }
        scrollbar(g, x + w - 3, top, visible * ROW, rows.size(), visible, setupScroll);
    }

    private List<Opt> inside() {
        Setup s = setup();
        List<Opt> o = new ArrayList<>();
        o.add(list("Tier", s.tier < 0 ? "§aLe plus rentable" : s.tier == 0 ? "Maximum" : MinionData.roman(s.tier), null, () -> {
            List<Choice> c = new ArrayList<>();
            c.add(new Choice("-1", "§aLe plus rentable", "profit comparé au prix du craft", null));
            c.add(new Choice("0", "Maximum", "le plus haut tier de chaque minion", null));
            for (int t = 12; t >= 1; t--) c.add(new Choice(String.valueOf(t), "Tier " + MinionData.roman(t), t == 12 ? "ou XI pour ceux qui s'arrêtent là" : "", null));
            open("Tier du minion", c, String.valueOf(s.tier), v -> s.tier = Integer.parseInt(v));
        }));
        List<Choice> hz = List.of(new Choice("0", "Ignorer le craft", "seul le profit par jour compte", null), new Choice("7", "7 jours", "", null),
                new Choice("14", "14 jours", "", null), new Choice("30", "30 jours", "", null), new Choice("60", "60 jours", "", null),
                new Choice("90", "90 jours", "", null), new Choice("180", "6 mois", "", null), new Choice("365", "1 an", "", null));
        o.add(list("Rembourser en", nameOf(hz, String.valueOf(s.horizon)), null, () -> open("Le craft doit être remboursé en", hz, String.valueOf(s.horizon), v -> s.horizon = Integer.parseInt(v))));
        o.add(mod("Carburant", s.fuel, true, v -> s.fuel = v));
        o.add(mod("Upgrade 1", s.up1, false, v -> s.up1 = v));
        o.add(mod("Upgrade 2", s.up2, false, v -> s.up2 = v));
        String[] chests = {"Aucun", "Small Storage", "Medium Storage", "Large Storage", "X-Large Storage", "XX-Large Storage"};
        o.add(index("Coffre", chests, new String[]{"", "+3 cases", "+9 cases", "+15 cases", "+21 cases", "+27 cases"}, s.chest, v -> s.chest = v));
        o.add(index("Entonnoir", new String[]{"Aucun", "Golden Hopper", "Enchanted Hopper"},
                new String[]{"le surplus est perdu", "surplus vendu 50 % du prix NPC", "surplus vendu 70 % du prix NPC"}, s.hopper, v -> s.hopper = v));
        int[] hours = {1, 3, 6, 12, 24, 48, 72, 168};
        List<Choice> visits = new ArrayList<>();
        for (int v : hours) visits.add(new Choice(String.valueOf(v), every(v), "", null));
        o.add(list("Tu récoltes", every(s.visitH), null, () -> open("Tu récoltes", visits, String.valueOf(s.visitH), v -> s.visitH = Integer.parseInt(v))));
        List<Choice> sell = List.of(new Choice("INSTA", "Vente immédiate", "instant sell au Bazaar", null), new Choice("OFFER", "Ordre de vente", "sell order au Bazaar", null),
                new Choice("NPC", "NPC", "prix fixe chez les marchands", null));
        o.add(list("Vente", nameOf(sell, s.sell), null, () -> open("Comment tu vends", sell, s.sell, v -> s.sell = v)));
        o.add(count(s));
        return o;
    }

    private List<Opt> outside() {
        Setup s = setup();
        List<Opt> o = new ArrayList<>();
        String[] beacons = {"Aucune", "I", "II", "III", "IV", "V"};
        o.add(index("Balise", beacons, new String[]{"", "+2 %", "+4 %", "+6 %", "+8 %", "+10 %"}, s.beacon, v -> s.beacon = v));
        o.add(toggle("Scorched Power Crystal §8+1 %", s.scorched, () -> s.scorched = !s.scorched));
        o.add(toggle("Mithril Infusion §8+10 %", s.infusion, () -> s.infusion = !s.infusion));
        o.add(toggle("Free Will §8+10 %", s.freeWill, () -> s.freeWill = !s.freeWill));
        o.add(toggle("Postcard §8+5 %", s.postcard, () -> s.postcard = !s.postcard));
        o.add(index("Cristal de ferme", new String[]{"Aucun", "Farm Crystal", "Cornucopia"}, new String[]{"", "+10 % sur le farming", "+10 % et +1 % par type posé"},
                s.farmCrystal, v -> s.farmCrystal = v));
        if (s.farmCrystal == 2) {
            List<Choice> c = new ArrayList<>();
            for (int i = 1; i <= 16; i++) c.add(new Choice(String.valueOf(i), i + (i > 1 ? " types" : " type"), "+" + (10 + i) + " %", null));
            o.add(list("Types de farming", String.valueOf(s.uniqueFarming), null, () -> open("Minions de farming différents posés", c, String.valueOf(s.uniqueFarming), v -> s.uniqueFarming = Integer.parseInt(v))));
        }
        o.add(toggle("Mithril Crystal §8+10 % minage", s.mithrilCrystal, () -> s.mithrilCrystal = !s.mithrilCrystal));
        o.add(toggle("Woodcutting Crystal §8+10 % bois", s.woodCrystal, () -> s.woodCrystal = !s.woodCrystal));
        o.add(toggle("Winter Crystal §8+5 % neige, glace", s.winterCrystal, () -> s.winterCrystal = !s.winterCrystal));
        o.add(index("Potato", new String[]{"Aucun", "Potato Talisman", "Potato Ring"}, new String[]{"", "+5 % sur Potato", "+10 % sur Potato"}, s.potato, v -> s.potato = v));
        List<Choice> pets = new ArrayList<>();
        pets.add(new Choice(MinionProfit.NONE, "Aucun", "tu n'es pas sur l'île", null));
        String[] what = {"cultures", "bois et fleurs", "araignées", "Slime, Magma Cube", "Pig", "Red Sand"};
        int k = 0;
        for (String p : MinionProfit.PETS.keySet()) pets.add(new Choice(p, p, "+30 % · " + what[k++] + " · niveau 100", p + " Pet"));
        o.add(list("Pet équipé", nameOf(pets, s.pet), null, () -> open("Pet, si tu restes sur l'île", pets, s.pet, v -> s.pet = v)));
        List<Choice> mayors = List.of(new Choice(MinionProfit.AUTO, "Automatique", "le maire en place", null), new Choice(MinionProfit.NONE, "Sans effet", "", null),
                new Choice("COLE", "Cole", "Prospection : +25 % minage", null), new Choice("DERPY", "Derpy", "TURBO MINIONS : objets ×2", null));
        String now = mayor();
        String shown = MinionProfit.AUTO.equals(s.mayor) ? now.equals(MinionProfit.NONE) ? "Auto (sans effet)" : "Auto (" + now.charAt(0) + now.substring(1).toLowerCase(Locale.ROOT) + ")" : nameOf(mayors, s.mayor);
        o.add(list("Maire", shown, null, () -> open("Maire", mayors, s.mayor, v -> s.mayor = v)));
        o.add(toggle("Capsaicin Eyedrops §8Inferno", RateMod.config.minionEyedrops, () -> RateMod.config.minionEyedrops = !RateMod.config.minionEyedrops));
        return o;
    }

    private Opt count(Setup s) {
        List<Choice> c = new ArrayList<>();
        for (int i = 33; i >= 1; i--) c.add(new Choice(String.valueOf(i), i + (i > 1 ? " minions" : " minion"), "", null));
        return list("Nombre de minions", String.valueOf(s.count), null, () -> open("Combien de minions", c, String.valueOf(s.count), v -> s.count = Integer.parseInt(v)));
    }

    private static String days(int d) {
        return d >= 365 ? "1 an" : d == 180 ? "6 mois" : d + " jours";
    }

    /** « 12 j », « 3,4 j », « jamais ». */
    private static String payback(Result r) {
        double d = r.payback();
        if (d == Double.POSITIVE_INFINITY) return "jamais";
        if (d >= 3650) return "+10 ans";
        return d >= 10 ? Math.round(d) + " j" : String.format(Locale.FRANCE, "%.1f j", d);
    }

    /** Tout ce qui n'est pas en pièces est signalé par un « + ». */
    private static String invest(Result r) {
        return Stats.fmt(r.invest()) + (r.craft().extra().isEmpty() ? "" : "+");
    }

    private static String every(int h) {
        return h < 24 ? "toutes les " + (h == 1 ? "heures" : h + " h") : h == 24 ? "1 fois par jour" : "tous les " + h / 24 + " jours";
    }

    private static Opt toggle(String label, boolean on, Runnable r) {
        return new Opt(label, null, null, on, r);
    }

    private static Opt list(String label, String value, String icon, Runnable r) {
        return new Opt(label, value, icon, null, r);
    }

    private Opt index(String label, String[] names, String[] descs, int sel, java.util.function.IntConsumer set) {
        List<Choice> c = new ArrayList<>();
        for (int i = 0; i < names.length; i++) c.add(new Choice(String.valueOf(i), names[i], descs[i], null));
        int at = Math.max(0, Math.min(sel, names.length - 1));
        return list(label, names[at], null, () -> open(label, c, String.valueOf(at), v -> set.accept(Integer.parseInt(v))));
    }

    private Opt mod(String label, String id, boolean fuel, Consumer<String> set) {
        Mod m = MinionProfit.mod(id);
        String v = MinionProfit.AUTO.equals(id) ? "§aLe meilleur" : MinionProfit.AUTO_DAY.equals(id) ? "§aLe meilleur 24 h+" : MinionProfit.AUTO_PERM.equals(id) ? "§aLe meilleur illimité" : m == null ? "Aucun" : shortName(m);
        return list(label, v, m == null ? null : iconOf(m), () -> {
            List<Choice> c = new ArrayList<>();
            c.add(new Choice(MinionProfit.AUTO, "§aLe meilleur", "choisi pour chaque minion", null));
            if (fuel) {
                c.add(new Choice(MinionProfit.AUTO_DAY, "§aLe meilleur, 24 h ou plus", "à remettre au plus 1 fois par jour", null));
                c.add(new Choice(MinionProfit.AUTO_PERM, "§aLe meilleur illimité", "jamais à recharger", null));
            }
            c.add(new Choice(MinionProfit.NONE, "Aucun", "", null));
            for (Mod o : MinionProfit.mods(fuel)) c.add(new Choice(o.id, shortName(o), o.desc, iconOf(o)));
            open(label, c, id, set);
        });
    }

    private static String shortName(Mod m) {
        return m.grade > 0 ? m.name.replace("Inferno Fuel ", "") : m.name;
    }

    private static String iconOf(Mod m) {
        return m.grade > 0 ? "Inferno Minion Fuel" : m.name;
    }

    private static String nameOf(List<Choice> list, String id) {
        for (Choice c : list) if (c.id().equals(id)) return c.name();
        return id;
    }

    private void open(String title, List<Choice> list, String sel, Consumer<String> set) {
        pickTitle = title;
        choices = list;
        picked = sel;
        onPick = set;
        pickScroll = 0;
        for (int i = 0; i < list.size(); i++) if (list.get(i).id().equals(sel)) pickScroll = Math.max(0, i - 3);
    }

    // ---- à gauche : liste de choix

    private void picker(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        ui.button(x + 6, y + 6, 16, 14, "◀", false, () -> pickTitle = null);
        g.text(font, Ui.ellipsis(font, pickTitle, w - 36), x + 28, y + 9, Ui.ACCENT, false);
        int top = y + 25, visible = Math.max(1, (h - 29) / LINE);
        pickScroll = Math.max(0, Math.min(pickScroll, choices.size() - visible));
        for (int i = 0; i < visible && i + pickScroll < choices.size(); i++) {
            Choice c = choices.get(i + pickScroll);
            int ry = top + i * LINE;
            boolean sel = c.id().equals(picked), over = ui.hover(x + 4, ry, w - 10, LINE - 1);
            if (sel || over) Ui.round(g, x + 4, ry, w - 10, LINE - 1, sel ? Ui.ACCENT_BG : Ui.CARD_HOVER);
            if (c.icon() != null) ItemIcons.draw(g, c.icon(), 0x808080, x + 6, ry + 1);
            int tx = x + (c.icon() != null ? 26 : 10), tw = x + w - 10 - tx;
            boolean two = c.desc() != null && !c.desc().isEmpty();
            g.text(font, Ui.ellipsis(font, c.name(), tw), tx, ry + (two ? 1 : 6), sel ? Ui.ACCENT : Ui.TEXT, false);
            if (two) g.text(font, Ui.ellipsis(font, c.desc(), tw), tx, ry + 10, Ui.MUTED, false);
            ui.area(x + 4, ry, w - 10, LINE - 1, () -> {
                onPick.accept(c.id());
                pickTitle = null;
                RateMod.saveConfig();
            });
        }
        scrollbar(g, x + w - 4, top, visible * LINE, choices.size(), visible, pickScroll);
    }

    // ---- à gauche : détail d'un minion

    private void detail(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        ui.button(x + 6, y + 6, 16, 14, "◀", false, () -> detail = null);
        Result r = null;
        for (Result o : ranking) if (o.type().equals(detail)) r = o;
        if (r == null) return;
        MinionData.Type t = MinionData.type(r.type());
        ItemIcons.draw(g, t.name + " " + MinionData.roman(r.tier()), 0xFFB020, x + 26, y + 5);
        g.text(font, Ui.ellipsis(font, "§l" + t.shortName() + " " + MinionData.roman(r.tier()), w - 52), x + 46, y + 9, Ui.TEXT, false);
        ui.segmented(x + 6, y + 25, w - 12, new String[]{"Calcul", w < 200 ? "Tiers" : "Comparer les tiers"}, detailTab, i -> detailTab = i);
        if (detailTab == 1) {
            tiers(g, r, x, y + 46, w, y + h - 6);
            return;
        }
        int ry = y + 45, end = y + h - 6;
        for (Mod m : new Mod[]{r.fuel(), r.up1(), r.up2()}) {
            if (m != null) ItemIcons.draw(g, iconOf(m), 0x808080, x + 7, ry);
            g.text(font, m == null ? "§8emplacement vide" : Ui.ellipsis(font, shortName(m), w - 34), x + 27, ry + 4, Ui.TEXT, false);
            ry += 17;
        }
        ry += 2;
        Setup s = setup();
        ry = line(g, x, ry, w, "Une action", String.format(Locale.FRANCE, "%.2f s §8(+%.0f %%)", r.seconds(), r.speedPct()));
        ry = line(g, x, ry, w, "Plein en", r.fillH() == Double.POSITIVE_INFINITY ? "§aplus de " + s.visitH + " h" : String.format(Locale.FRANCE, "§e%.1f h", r.fillH()));
        if (r.lostPct() > 0) ry = line(g, x, ry, w, "Perdu, faute de place", String.format(Locale.FRANCE, "§c%.0f %%", r.lostPct() * 100));
        if (r.fuelCost() > 0 || r.noPrice()) ry = line(g, x, ry, w, "Carburant par jour", r.noPrice() ? "§eprix inconnu" : "§c−" + Stats.fmt(r.fuelCost()));
        if (r.fuel() != null && r.fuel().hours > 0) ry = line(g, x, ry, w, "À recharger", "§e" + r.fuel().desc.substring(r.fuel().desc.indexOf('·') + 2).split(" · ")[0] + " chacun");
        ry = line(g, x, ry, w, "Coût", "§f" + invest(r) + " §8remboursé en §e" + payback(r));
        ry = line(g, x, ry, w, "§fNet par minion", Ui.money(r.net()) + "§7/j");
        ry = line(g, x, ry, w, "§f× " + s.count + " minions", Ui.money(r.net() * s.count) + "§7/j");
        if (r.thin() && ry + 21 < end) {
            g.text(font, Ui.ellipsis(font, "§ePeu d'acheteurs ou prix instable :", w - 14), x + 8, ry, Ui.TEXT, false);
            g.text(font, Ui.ellipsis(font, "§etu vendras peut-être moins cher.", w - 14), x + 8, ry + 10, Ui.TEXT, false);
            ry += 21;
        }
        g.fill(x + 8, ry + 1, x + w - 8, ry + 2, Ui.BORDER);
        ry += 5;
        int shown = 0;
        for (MinionProfit.Line l : r.lines()) {
            if (ry + 10 > end - (shown < r.lines().size() - 1 ? 8 : 0)) break;
            String v = Stats.fmt(l.value());
            String n = "§7" + Stats.fmt(l.amount()) + " §f" + MinionProfit.itemName(l.id()) + (l.hopper() ? " §8(entonnoir)" : "");
            g.text(font, Ui.ellipsis(font, n, w - 24 - font.width(v)), x + 8, ry, Ui.TEXT, false);
            Ui.right(g, font, v, x + w - 8, ry, Ui.GOOD);
            ry += 10;
            shown++;
        }
        if (shown < r.lines().size()) g.text(font, "§8+ " + (r.lines().size() - shown) + " autres objets", x + 8, ry, Ui.FAINT, false);
    }

    /** Chaque tier avec le même équipement : ce qu'il coûte depuis le tier I, ce qu'il rapporte, et quand il est remboursé. */
    private void tiers(GuiGraphicsExtractor g, Result r, int x, int y, int w, int end) {
        Setup s = setup();
        String key = r.type() + done;
        if (!key.equals(tiersFor) && market != null) {
            tiers = MinionProfit.tiers(r, s, mayor(), RateMod.config.minionEyedrops, market);
            tiersFor = key;
        }
        int c1 = x + w / 2 - 8, c2 = x + w * 3 / 4 - 2, c3 = x + w - 8;
        g.text(font, "§8Tier", x + 8, y, Ui.FAINT, false);
        Ui.right(g, font, "§8Coût", c1, y, Ui.FAINT);
        Ui.right(g, font, "§8Net/j", c2, y, Ui.FAINT);
        Ui.right(g, font, "§8Remb.", c3, y, Ui.FAINT);
        Result best = null;
        for (Result o : tiers) if (best == null || o.score(s.horizon) > best.score(s.horizon)) best = o;
        int ry = y + 11, step = Math.max(9, Math.min(14, (end - ry - 24) / Math.max(1, tiers.size())));
        int room = Math.max(1, (end - ry) / step); // petit écran : les tiers les plus bas ne tiennent pas
        int from = Math.max(0, Math.min(tiers.size() - room, best == null ? 0 : best.tier() - 1));
        for (Result o : tiers.subList(from, tiers.size())) {
            if (ry + 9 > end) return;
            if (o == best) Ui.round(g, x + 4, ry - 2, w - 8, step, Ui.ACCENT_BG);
            g.text(font, MinionData.roman(o.tier()) + (o == best ? " §e★" : ""), x + 8, ry, o.tier() == r.tier() ? Ui.ACCENT : Ui.TEXT, false);
            Ui.right(g, font, invest(o), c1, ry, Ui.TEXT);
            Ui.right(g, font, Ui.money(o.net()), c2, ry, Ui.TEXT);
            Ui.right(g, font, payback(o), c3, ry, Ui.MUTED);
            ry += step;
        }
        if (ry + 12 < end && best != null) {
            g.text(font, Ui.ellipsis(font, s.horizon > 0 ? "§e★ §7le mieux si tu le gardes " + days(s.horizon) : "§e★ §7le plus gros profit", w - 14), x + 8, ry + 3, Ui.MUTED, false);
            if (!r.craft().extra().isEmpty() && ry + 23 < end) {
                g.text(font, Ui.ellipsis(font, "§7+ : " + String.join(", ", tiers.get(tiers.size() - 1).craft().extra()), w - 14), x + 8, ry + 14, Ui.MUTED, false);
            }
        }
    }

    private int line(GuiGraphicsExtractor g, int x, int y, int w, String label, String value) {
        g.text(font, Ui.ellipsis(font, label, w - 20 - font.width(value)), x + 8, y, Ui.MUTED, false);
        Ui.right(g, font, value, x + w - 8, y, Ui.TEXT);
        return y + 11;
    }

    // ---- à droite : classement

    private static boolean inCat(String type) {
        return switch (cat) {
            case 1 -> MinionProfit.has(type, "mining") || type.equals("CLAY");
            case 2 -> MinionProfit.has(type, "crop") || MinionProfit.has(type, "animal");
            case 3 -> MinionProfit.has(type, "combat") || type.equals("SPIDER");
            case 4 -> MinionProfit.has(type, "foraging");
            case 5 -> List.of("FISHING", "COD", "SALMON", "PUFFERFISH", "TROPICAL_FISH", "SQUID", "LILY_PAD", "SPONGE", "CLAY").contains(type);
            default -> true;
        };
    }

    private void ranking(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean busy) {
        ui.segmented(x, y, w, CATS, cat, i -> {
            cat = i;
            rankScroll = 0;
        });
        List<Result> all = ranking;
        List<Integer> rows = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) if (inCat(all.get(i).type())) rows.add(i);
        int top = y + 20, rowH = 22, visible = Math.max(1, (y + h - top) / rowH);
        if (rows.isEmpty()) {
            g.text(font, busy ? "§7Calcul en cours…" : "§7Aucun minion", x + 8, top + 8, Ui.MUTED, false);
            return;
        }
        rankScroll = Math.max(0, Math.min(rankScroll, rows.size() - visible));
        int n = setup().count;
        for (int i = 0; i < visible && i + rankScroll < rows.size(); i++) {
            Result r = all.get(rows.get(i + rankScroll));
            int ry = top + i * rowH, rank = i + rankScroll + 1;
            MinionData.Type t = MinionData.type(r.type());
            boolean sel = r.type().equals(detail) && pickTitle == null, over = ui.hover(x, ry, w - 5, rowH - 2);
            Ui.round(g, x, ry, w - 5, rowH - 2, sel ? Ui.ACCENT_BG : over ? Ui.CARD_HOVER : Ui.CARD);
            Ui.outline(g, x, ry, w - 5, rowH - 2, sel || rank == 1 ? Ui.ACCENT : over ? Ui.BORDER_HOVER : Ui.BORDER);
            String pos = String.valueOf(rank);
            Ui.right(g, font, pos, x + 17, ry + 6, rank <= 3 ? Ui.ACCENT : Ui.FAINT);
            ItemIcons.draw(g, t.name + " " + MinionData.roman(r.tier()), 0xFFB020, x + 21, ry + 2);
            String net = Ui.money(r.net()) + "§7/j", totalNet = setup().horizon > 0 ? "§8coût §7" + invest(r) + " §8· §7" + payback(r) : "§8×" + n + " : §7" + Stats.fmt(r.net() * n);
            int rw = Math.max(font.width(net), font.width(totalNet)), tw = w - 5 - 41 - rw - 10;
            Ui.right(g, font, net, x + w - 10, ry + 2, Ui.TEXT);
            Ui.right(g, font, totalNet, x + w - 10, ry + 11, Ui.MUTED);
            g.text(font, Ui.ellipsis(font, t.shortName() + " §7" + MinionData.roman(r.tier()) + (r.thin() ? " §e!" : ""), tw), x + 41, ry + 2, Ui.TEXT, false);
            StringBuilder sub = new StringBuilder();
            for (Mod m : new Mod[]{r.fuel(), r.up1(), r.up2()}) {
                if (m == null) continue;
                if (sub.length() > 0) sub.append(" · ");
                sub.append(tiny(m));
            }
            g.text(font, Ui.ellipsis(font, sub.length() == 0 ? "sans upgrade" : sub.toString(), tw), x + 41, ry + 11, Ui.FAINT, false);
            ui.area(x, ry, w - 5, rowH - 2, () -> {
                detail = r.type();
                pickTitle = null;
            });
        }
        scrollbar(g, x + w - 3, top, visible * rowH, rows.size(), visible, rankScroll);
    }

    /** Nom court pour le classement. */
    private static String tiny(Mod m) {
        return switch (m.id) {
            case "SUPER_COMPACTOR_3000" -> "SC3000";
            case "DWARVEN_COMPACTOR" -> "Dwarven SC";
            case "DIAMOND_SPREADING" -> "Diamond";
            case "FLYCATCHER_UPGRADE" -> "Flycatcher";
            case "MINION_EXPANDER" -> "Expander";
            case "ENCHANTED_LAVA_BUCKET" -> "Lava";
            case "PLASMA_BUCKET" -> "Plasma";
            case "MAGMA_BUCKET" -> "Magma";
            case "EVERBURNING_FLAME" -> "Everburning";
            case "LESSER_SOULFLOW_ENGINE" -> "Lesser Soulflow";
            case "SOULFLOW_ENGINE" -> "Soulflow";
            case "BERBERIS_FUEL_INJECTOR" -> "Berberis";
            default -> shortName(m);
        };
    }

    private static void scrollbar(GuiGraphicsExtractor g, int x, int y, int h, int size, int visible, int at) {
        if (size <= visible) return;
        int th = Math.max(8, h * visible / size);
        g.fill(x, y, x + 2, y + h, 0x40000000);
        int ty = y + (h - th) * at / Math.max(1, size - visible);
        g.fill(x, ty, x + 2, ty + th, Ui.BORDER_HOVER);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int d = scrollY > 0 ? -1 : 1;
        if (mouseX > leftEnd) rankScroll += d;
        else if (pickTitle != null) pickScroll += d;
        else if (detail == null) setupScroll += d;
        return true;
    }

    /** Pour les aperçus. */
    void show(int newTab, String type, String pick) {
        tab = newTab;
        detail = type;
        pickTitle = null;
        if (pick != null) for (Opt o : newTab == 0 ? inside() : outside()) if (o.label().equals(pick)) o.action().run();
    }
}

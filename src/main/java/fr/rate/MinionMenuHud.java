package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.InfernoModel;
import fr.rate.core.MinionBook;
import fr.rate.core.MinionData;
import fr.rate.core.MinionEstimate;
import fr.rate.core.MinionFuel;
import fr.rate.core.MinionMenu;
import fr.rate.core.MinionSpeed;
import fr.rate.core.Stats;
import fr.rate.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Panneau à côté du menu d'un minion. Par défaut, l'essentiel : ce qu'il rapporte par jour, ce qu'il y a à récolter,
 * quand il sera plein et quand son carburant sera fini. Le bouton « Détails » ajoute le calcul complet.
 */
final class MinionMenuHud {
    private static final Ui UI = new Ui();
    static final int W = 224;
    private static final int LINE = 11;

    private MinionMenuHud() {}

    /** Une ligne : texte à gauche, valeur à droite, icône facultative. */
    private record Row(String left, String right, String icon) {}

    static void render(GuiGraphicsExtractor g, int mouseX, int mouseY, int screenW, int screenH) {
        if (!RateMod.config.minionMenuHud) return;
        MinionMenu.Snapshot s = MinionWatch.current;
        if (s != null) {
            draw(g, s, RateMod.minions.minion(MinionWatch.currentKey), MinionWatch.interval, mouseX, mouseY, screenW, screenH);
            return;
        }
        Map<String, Long> chest = MinionWatch.chestNow;
        if (chest != null && MinionWatch.chestMinion != null) {
            drawChest(g, RateMod.minions.minion(MinionWatch.chestMinion), chest, MinionWatch.chestSlotsNow, MinionWatch.chestGain,
                    MinionWatch.chestRows, screenW, screenH);
        }
    }

    /** Panneau à côté du coffre de stockage d'un minion : ce qu'il contient, sa place, ce qui y est apparu. */
    static void drawChest(GuiGraphicsExtractor g, MinionBook.Minion m, Map<String, Long> chest, int slots, Map<String, Long> gain,
                          int rows, int screenW, int screenH) {
        Font font = Minecraft.getInstance().font;
        List<Row> out = new ArrayList<>();
        long n = 0;
        for (long v : chest.values()) n += v;
        out.add(new Row(Lang.t("§7Dedans : §f") + n + Lang.t(" objet") + (n > 1 ? "s" : ""), "§f≈ " + Stats.fmt(RateMod.prices.value(chest)), null));
        if (slots > 0) out.add(new Row(Lang.t("§7Place : §f") + (slots * 64 - Math.min(slots * 64L, n)) + Lang.t(" §7libres"), "§8" + slots + Lang.t(" cases"), null));
        if (gain == null) {
            out.add(new Row(Lang.t("§8Première ouverture : point de départ"), null, null));
        } else {
            long g2 = 0;
            for (long v : gain.values()) g2 += v;
            out.add(new Row(Lang.t("§7Depuis la dernière fois : §f+") + g2, g2 > 0 ? "§a≈ " + Stats.fmt(RateMod.prices.value(gain)) : null, null));
        }
        List<Map.Entry<String, Long>> items = new ArrayList<>(chest.entrySet());
        items.sort((a, b) -> Double.compare(b.getValue() * Math.max(0, RateMod.prices.price(b.getKey())),
                a.getValue() * Math.max(0, RateMod.prices.price(a.getKey()))));
        for (int i = 0; i < Math.min(6, items.size()); i++) {
            Map.Entry<String, Long> e = items.get(i);
            double p = Math.max(0, RateMod.prices.price(e.getKey()));
            out.add(new Row(Ui.ellipsis(font, e.getKey(), 110), "§f" + e.getValue() + (p > 0 ? " §8" + Stats.fmt(e.getValue() * p) : ""), e.getKey()));
        }

        int contentH = 18 + out.size() * LINE + 4;
        int imageH = 114 + Math.max(1, rows) * 18;
        int x = (screenW + 176) / 2 + 6, top = Math.max(2, (screenH - imageH) / 2);
        if (x + W > screenW - 2) x = Math.max(2, (screenW - 176) / 2 - 6 - W);
        g.pose().pushMatrix();
        g.pose().translate(x, top);
        Ui.round(g, 0, 0, W, contentH, 0xF0121620);
        Ui.outline(g, 0, 0, W, contentH, 0x90FFB020);
        MinionData.Type mt = m == null ? null : MinionData.type(m.type);
        String who = mt == null ? "minion" : mt.name + " " + MinionData.roman(m.tier);
        g.text(font, Lang.t("§6§lCoffre §7· ") + Ui.ellipsis(font, who, W - 70) + " §8· Rate", 6, 5, Ui.TEXT, false);
        int ly = 18;
        for (Row r : out) {
            int tx = 6;
            if (r.icon() != null) {
                g.pose().pushMatrix();
                g.pose().translate(6, ly - 1);
                g.pose().scale(0.625f, 0.625f);
                ItemIcons.draw(g, r.icon(), 0x808080, 0, 0);
                g.pose().popMatrix();
                tx = 19;
            }
            g.text(font, r.left(), tx, ly + 1, Ui.MUTED, false);
            if (r.right() != null) Ui.right(g, font, r.right(), W - 6, ly + 1, Ui.TEXT);
            ly += LINE;
        }
        g.pose().popMatrix();
    }

    /** Genre d'une ligne du panneau. */
    private enum Kind {
        TEXT(12), SUB(10), SECTION(15), BIG(21), BANNER(20), GAP(5), RULE(7);

        final int h;

        Kind(int h) {
            this.h = h;
        }
    }

    private record Line(Kind kind, String left, String right, String icon) {}

    private static Line text(String left, String right) {
        return new Line(Kind.TEXT, left, right, null);
    }

    private static Line sub(String left, String right) {
        return new Line(Kind.SUB, left, right, null);
    }

    private static Line section(String title) {
        return new Line(Kind.SECTION, title, null, null);
    }

    private static Line of(Kind k) {
        return new Line(k, null, null, null);
    }

    static void draw(GuiGraphicsExtractor g, MinionMenu.Snapshot s, MinionBook.Minion m, MinionBook.Interval iv,
                     int mouseX, int mouseY, int screenW, int screenH) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        UI.begin(g, font, mouseX, mouseY);
        boolean details = RateMod.config.minionMenuDetails;
        List<Line> lines = lines(s, m, iv, details);

        int contentH = 20 + 5;
        for (Line l : lines) contentH += l.kind().h;
        int x = (screenW + 176) / 2 + 6, top = Math.max(2, (screenH - 222) / 2);
        // panneau détaillé : on remonte si ça dépasse en bas, avant de réduire
        top = Math.max(2, Math.min(top, screenH - contentH - 24));
        if (x + W > screenW - 2) x = Math.max(2, (screenW - 176) / 2 - 6 - W);
        float scale = Math.min(1f, (screenH - top - 24f) / contentH);
        Runnable prices = () -> open(new MinionFuelScreen(null, s.fuel() == null ? null : s.fuel().key()));

        g.pose().pushMatrix();
        g.pose().translate(x, top);
        g.pose().scale(scale, scale);
        Ui.round(g, 0, 0, W, contentH, 0xF0121620);
        Ui.outline(g, 0, 0, W, contentH, 0x90FFB020);
        MinionData.Type mt = MinionData.type(s.type());
        g.text(font, "§6§l" + (mt == null ? s.type() : mt.name) + " " + MinionData.roman(s.tier()), 8, 7, Ui.TEXT, false);
        int ly = 20;
        for (Line l : lines) {
            switch (l.kind()) {
                case BIG -> { // le chiffre principal, en grand
                    g.pose().pushMatrix();
                    g.pose().translate(8, ly + 1);
                    g.pose().scale(2f, 2f);
                    g.text(font, l.left(), 0, 0, Ui.TEXT, false);
                    g.pose().popMatrix();
                    if (l.right() != null) g.text(font, l.right(), 8 + font.width(l.left()) * 2 + 6, ly + 8, Ui.MUTED, false);
                }
                case BANNER -> { // action à faire, cliquable
                    int bx = x + Math.round(7 * scale), by = top + Math.round(ly * scale);
                    int bw = Math.round((W - 14) * scale), bh = Math.round(16 * scale);
                    boolean over = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
                    Ui.round(g, 7, ly, W - 14, 16, Ui.ACCENT_BG);
                    Ui.outline(g, 7, ly, W - 14, 16, over ? 0xFFFFD166 : Ui.ACCENT);
                    g.centeredText(font, l.left(), W / 2, ly + 4, Ui.TEXT);
                    UI.area(bx, by, bw, bh, prices);
                }
                case SECTION -> g.text(font, "§6" + l.left(), 8, ly + 5, Ui.TEXT, false);
                case RULE -> g.fill(8, ly + 2, W - 8, ly + 3, Ui.BORDER);
                case GAP -> { }
                default -> {
                    int tx = l.kind() == Kind.SUB ? 14 : 8;
                    if (l.icon() != null) {
                        g.pose().pushMatrix();
                        g.pose().translate(8, ly);
                        g.pose().scale(0.625f, 0.625f);
                        ItemIcons.draw(g, l.icon(), 0x808080, 0, 0);
                        g.pose().popMatrix();
                        tx = 21;
                    }
                    int color = l.kind() == Kind.SUB ? Ui.FAINT : Ui.MUTED;
                    g.text(font, l.left(), tx, ly + 1, color, false);
                    if (l.right() != null) Ui.right(g, font, l.right(), W - 8, ly + 1, l.kind() == Kind.SUB ? Ui.FAINT : Ui.TEXT);
                }
            }
            ly += l.kind().h;
        }
        g.pose().popMatrix();

        // boutons (sans mise à l'échelle, sous le panneau)
        int by = top + (int) Math.ceil(contentH * scale) + 3;
        int full = (int) (W * scale), b1 = full * 30 / 100, b3 = full * 26 / 100, b2 = full - b1 - b3 - 8;
        UI.button(x, by, b1, 16, details ? Lang.t("Détails ▲") : Lang.t("Détails ▼"), details, () -> {
            RateMod.config.minionMenuDetails = !RateMod.config.minionMenuDetails;
            RateMod.saveConfig();
        });
        UI.button(x + b1 + 4, by, b2, 16, font.width(Lang.t("Prix & réglages")) + 8 <= b2 ? Lang.t("Prix & réglages") : Lang.t("Prix"), false, prices);
        UI.button(x + b1 + b2 + 8, by, b3, 16, "Stats", false, () -> open(new MinionTypeScreen(null, s.type())));
        UI.end();
    }

    private static void open(net.minecraft.client.gui.screens.Screen sc) {
        RateMod.openLater(() -> sc);
    }

    static boolean click(double x, double y) {
        return MinionWatch.current != null && RateMod.config.minionMenuHud && UI.click(x, y);
    }

    private static String shortName(String type) {
        MinionData.Type t = MinionData.type(type);
        return t == null ? type : t.shortName();
    }

    /**
     * L'essentiel d'abord : ce que le minion rapporte par jour, ce qu'il y a à récolter, quand il sera plein et quand
     * son carburant sera fini. Avec {@code details} : la production objet par objet, la vitesse, le mesuré, le stockage.
     */
    private static List<Line> lines(MinionMenu.Snapshot s, MinionBook.Minion m, MinionBook.Interval iv, boolean details) {
        List<Line> out = new ArrayList<>();
        Font font = Minecraft.getInstance().font;
        long now = System.currentTimeMillis();
        MinionFuel f = s.fuel();
        boolean inferno = "INFERNO".equals(s.type());
        String name = shortName(s.type());
        List<MinionBook.Minion> island = RateMod.minions.island();
        int count = RateMod.minions.count(s.type());
        MinionBook.Rates measured = MinionBook.rates(RateMod.minions.ledger(s.type()), RateMod.prices::price,
                java.time.LocalDate.now().minusDays(30));
        double fuelPrice = f == null ? 0 : RateMod.fuelPrice(f.key());
        boolean fuelUnknown = f != null && !f.permanent() && fuelPrice <= 0;

        // vitesse : le temps affiché dans le menu compte déjà tous les bonus de ce minion ; on en déduit ceux de l'île
        InfernoModel.Result calc = null;
        MinionData.Type type = MinionData.type(s.type());
        MinionData.Tier tier = type == null ? null : type.tier(s.tier());
        double base = tier != null ? tier.seconds() : 0;
        int infernos = Math.max(1, RateMod.minions.count("INFERNO"));
        double celsius = MinionSpeed.celsius(s.type(), infernos), own = MinionSpeed.sum(s.bonuses());
        double other = MinionSpeed.otherPct(base, s.seconds(), f, celsius, own);
        if (other < 0) other = own + MinionSpeed.islandPct(s.type(), island);
        if (inferno) {
            calc = InfernoModel.compute(s.tier(), base, f, infernos, other,
                    RateMod.config.minionEyedrops, s.superCompactor(), RateMod.prices::price, fuelPrice);
        }
        double itemsPerDay = 0;
        if (calc != null) itemsPerDay = calc.storedPerDay();
        else for (double v : measured.perDay().values()) itemsPerDay += v;

        // ---- 1. ce qu'il rapporte
        boolean known = calc != null || measured.enough();
        double net = calc != null ? calc.netPerDay() : measured.netPerDay();
        if (known) {
            out.add(text(net < 0 ? Lang.t("§7Ce minion te fait perdre") : Lang.t("§7Ce minion te rapporte"), calc != null ? Lang.t("§8estimation") : Lang.t("§8mesuré")));
            out.add(new Line(Kind.BIG, Ui.money(net), Lang.t("par jour"), null));
            double fuelDay = calc != null ? calc.fuelPerDay() : measured.fuelPerDay();
            if (!fuelUnknown && fuelDay > 0) {
                out.add(sub(Stats.fmt(net + fuelDay) + Lang.t(" d'objets − ") + Stats.fmt(fuelDay) + Lang.t(" de carburant"), null));
                double eye = f != null && InfernoModel.usesEyedrops(f.key(), RateMod.config.minionEyedrops) ? RateMod.priceOf(InfernoModel.EYEDROPS) : 0;
                if (eye > 0) out.add(sub(Lang.t("dont Capsaicin Eyedrops"), "−" + Stats.fmt(eye)));
                out.add(of(Kind.GAP));
            }
        } else {
            out.add(text(Lang.t("§fPas encore de chiffre pour ce minion"), null));
            out.add(sub(Lang.t("Rate mesure entre deux visites :"), null));
            out.add(sub(Lang.t("repasse dans quelques heures."), null));
            out.add(of(Kind.GAP));
        }
        if (fuelUnknown) out.add(new Line(Kind.BANNER, Lang.t("§eCarburant pas compté : mets son prix"), null, null));
        if (known && count > 1) {
            double all = fr.rate.core.MinionEstimate.islandNet(s.type(), island, measured, RateMod.config, RateMod.prices::price, RateMod::fuelPrice);
            out.add(text(Lang.t("Tes ") + count + " " + name, Ui.money(all) + Lang.t(" §7par jour")));
            int unread = inferno ? MinionSpeed.unread(s.type(), island) : 0;
            if (unread > 0) out.add(sub(unread + Lang.t(" à ouvrir une fois : bonus pas encore lus"), null));
            if (!fuelUnknown && inferno && otherFuelUnknown(island)) out.add(sub(Lang.t("sans le carburant de certains : prix inconnu"), null));
        }

        // ---- 2. ce qu'il y a à faire : récolter, vider, remettre du carburant
        out.add(of(Kind.RULE));
        boolean chestKnown = m != null && m.chestKey != null && m.lastChestClose > 0;
        double inMinion = RateMod.prices.value(s.storage()), inChest = chestKnown ? RateMod.prices.value(m.chest) : 0;
        double coins = Math.max(0, s.heldCoins());
        out.add(text(Lang.t("À récolter maintenant"), "§f" + Stats.fmt(inMinion + inChest + coins)));
        double free = Math.max(0, s.maxStorage() - s.stored());
        if (chestKnown && m.chestSlots > 0) free += Math.max(0, m.chestSlots * 64L - m.chestStored());
        long used = 0;
        for (long v : s.storage().values()) used += (v + 63) / 64;
        boolean noSlot = s.storageSlots() > 0 && used >= s.storageSlots(); // il reste de la place dans les piles, mais plus aucune case libre
        if (noSlot && !s.full() && (!chestKnown || m.chestFull)) {
            out.add(text(Lang.t("Stockage"), Lang.t("§etoutes les cases prises")));
        } else if (s.full() && (!chestKnown || m.chestFull)) {
            out.add(text(Lang.t("Stockage"), Lang.t("§cplein, vide-le")));
        } else if (itemsPerDay > 0 && s.maxStorage() > 0) {
            double h = free / (itemsPerDay / 24.0);
            out.add(text(chestKnown ? Lang.t("Minion + coffre pleins dans") : Lang.t("Stockage plein dans"), (h < 3 ? "§e" : "§f") + about(h)));
        }
        if (f == null) out.add(text(Lang.t("Carburant"), Lang.t("§8aucun")));
        else if (f.permanent()) out.add(text(Lang.t("Carburant"), Lang.t("§fillimité")));
        else if (f.remainingH() >= 0) out.add(text(Lang.t("Remettre du carburant dans"), (f.remainingH() < 3 ? "§e" : "§f") + about(f.remainingH())));
        if (!s.upgrades().isEmpty()) {
            int ok = 0;
            for (String u : s.upgrades()) if (upgradeEffect(u, s, inferno) != null) ok++;
            int n = s.upgrades().size();
            out.add(text(Lang.t("Améliorations"), ok == n ? "§a" + n + Lang.t(" comptée") + (n > 1 ? "s" : "") : "§e" + ok + Lang.t(" comptée") + (ok > 1 ? "s" : "") + Lang.t(" sur ") + n));
        }
        if (!chestKnown && MinionWatch.chestNearby != null) out.add(text(Lang.t("§eOuvre le coffre d'à côté pour le compter"), null));
        if (MinionWatch.currentKey == null && m == null) out.add(text(Lang.t("§cVise le minion quand tu l'ouvres"), null));
        if (!details) return out;

        // ---- 3. détails
        out.add(of(Kind.RULE));
        if (calc != null) {
            out.add(section(Lang.t("Ce qu'il produit par jour")));
            for (Map.Entry<String, Double> e : calc.itemsPerDay().entrySet()) {
                double p = Math.max(0, RateMod.prices.price(e.getKey()));
                out.add(item(font, e.getKey(), e.getValue(), p));
            }
        } else if (measured.minionDays() > 0) {
            out.add(section(Lang.t("Ce qu'il produit par jour")));
            List<Map.Entry<String, Double>> top = new ArrayList<>(measured.perDay().entrySet());
            top.sort((a, b) -> Double.compare(b.getValue() * Math.max(0, RateMod.prices.price(b.getKey())),
                    a.getValue() * Math.max(0, RateMod.prices.price(a.getKey()))));
            for (int i = 0; i < Math.min(6, top.size()); i++) {
                Map.Entry<String, Double> e = top.get(i);
                double p = Math.max(0, RateMod.prices.price(e.getKey()));
                out.add(item(font, e.getKey(), e.getValue(), p));
            }
        }

        if (!s.upgrades().isEmpty()) {
            out.add(section(Lang.t("Ses améliorations")));
            for (String u : s.upgrades()) {
                String effect = upgradeEffect(u, s, inferno);
                out.add(sub(Ui.ellipsis(font, u, 122), effect != null ? effect : Lang.t("§epas compté")));
            }
        }
        if (base > 0 && s.seconds() > 0) {
            out.add(section(Lang.t("Sa vitesse et ses bonus")));
            out.add(text(Lang.t("Une action toutes les"), "§f" + secs(s.seconds())));
            out.add(sub(Lang.t("sans aucun bonus"), secs(base)));
            if (f != null && f.inferno()) out.add(sub(Lang.t("carburant ") + MinionFuel.GRADES[f.infernoGrade()], "×" + Math.round(1 + f.speedPct() / 100)));
            else if (f != null && f.speedPct() > 0) out.add(sub(Ui.ellipsis(font, f.key(), 130), "+" + Math.round(f.speedPct()) + " %"));
            if (inferno) out.add(sub(Lang.t("tes ") + infernos + " Inferno (Rising Celsius)", "+" + Math.round(celsius) + " %"));
            for (Map.Entry<String, Double> e : s.bonuses().entrySet()) {
                out.add(sub(Ui.ellipsis(font, e.getKey(), 130), "+" + Math.round(e.getValue()) + " %"));
            }
            if (other - own >= 1) out.add(sub(Lang.t("ton île (balise, postcard…)"), "≈ +" + Math.round(other - own) + " %"));
        }

        out.add(section(Lang.t("Ce que tu as vraiment gagné (30 jours)")));
        if (measured.minionDays() <= 0) {
            out.add(text(Lang.t("§8Rien encore : repasse dans quelques heures"), null));
        } else {
            out.add(text(Lang.t("Par minion et par jour"), Ui.money(measured.netPerDay())));
            out.add(sub("sur " + measured.intervals() + Lang.t(" visites (") + tracked(measured.minionDays()) + ")", null));
            if (fuelUnknown) out.add(sub(Lang.t("carburant pas encore compté"), null));
        }

        out.add(section(Lang.t("Ce qu'il y a dedans")));
        out.add(text("Minion §8" + s.stored() + " / " + s.maxStorage(), "§f" + Stats.fmt(inMinion)));
        if (chestKnown) {
            out.add(text(Lang.t("Coffre §8") + m.chestStored() + (m.chestSlots > 0 ? " / " + (m.chestSlots * 64) : "")
                    + Lang.t(", vu il y a ") + Stats.duration(now - m.lastChestClose), "§f" + Stats.fmt(inChest)));
        }
        if (s.heldCoins() >= 0) out.add(text(Lang.t("Entonnoir"), "§6" + Stats.fmt(s.heldCoins()) + Lang.t(" pièces")));
        if (iv != null && iv.ms() >= 60_000) {
            long n = 0;
            for (long v : iv.items().values()) n += Math.max(0, v);
            out.add(sub(n + Lang.t(" objet") + (n > 1 ? "s" : "") + Lang.t(" de plus en ") + Stats.duration(iv.ms()),
                    "+" + Stats.fmt(RateMod.prices.value(iv.items()) + iv.coins())));
        }
        return out;
    }

    /** Comment une amélioration entre dans le calcul, ou null si Rate ne la compte pas. */
    private static String upgradeEffect(String upgrade, MinionMenu.Snapshot s, boolean inferno) {
        Double speed = s.bonuses().get(upgrade);
        if (speed != null) return "+" + Math.round(speed) + Lang.t(" % vitesse");
        if (!inferno) return Lang.t("dans le mesuré"); // tout ce que le minion range est mesuré, amélioration comprise
        return upgrade.contains("Super Compactor") ? Lang.t("compacte par 192") : null;
    }

    /** Ligne d'un objet : icône, nom (coupé selon la place libre), fréquence, valeur par jour. */
    private static Line item(Font font, String name, double perDay, double price) {
        String right = "§f" + often(perDay) + (price > 0 ? " §7" + Stats.fmt(perDay * price) : Lang.t(" §8sans prix"));
        return new Line(Kind.TEXT, Ui.ellipsis(font, name, W - 8 - 21 - 4 - font.width(right)), right, name);
    }

    /** Un de tes Inferno Minions utilise un carburant dont on ne connaît pas le prix. */
    private static boolean otherFuelUnknown(List<MinionBook.Minion> island) {
        for (MinionBook.Minion o : island) {
            if (!"INFERNO".equals(o.type)) continue;
            MinionFuel of = fr.rate.core.MinionEstimate.infernoFuel(o, island);
            if (of != null && !of.permanent() && RateMod.fuelPrice(of.key()) <= 0) return true;
        }
        return false;
    }

    /** Durée arrondie, facile à lire : « 21 h », « 2.5 jours », « 40 min ». */
    static String about(double h) {
        if (h < 0) return "?";
        if (h >= 48) return String.format(Locale.ROOT, "%.1f", h / 24).replace(".0", "") + Lang.t(" jours");
        if (h >= 1) return Math.round(h) + " h";
        return Math.max(1, Math.round(h * 60)) + Lang.t(" min");
    }

    /** Quantité par jour ; les objets rares sont donnés en « 1 tous les N jours » plutôt qu'en 0.0012. */
    static String often(double perDay) {
        if (perDay >= 0.95) return "×" + qty(perDay).replace(".0", "");
        if (perDay <= 0) return "×0";
        double d = 1 / perDay;
        if (d >= 365) return Lang.t("1 tous les ") + String.format(Locale.ROOT, "%.1f", d / 365).replace(".0", "") + Lang.t(" ans");
        return Lang.t("1 tous les ") + (d < 10 ? String.format(Locale.ROOT, "%.1f", d).replace(".0", "") : String.valueOf(Math.round(d))) + Lang.t(" j");
    }

    private static String tracked(double minionDays) {
        if (minionDays >= 2) return Math.round(minionDays) + Lang.t(" jours");
        return minionDays * 24 >= 1 ? Math.round(minionDays * 24) + " h" : Math.max(1, Math.round(minionDays * 1440)) + Lang.t(" min");
    }

    static String hours(double h) {
        if (h < 0) return "?";
        if (h >= 48) return String.format(Locale.ROOT, Lang.t("%.1f j"), h / 24);
        long min = Math.round(h * 60);
        if (min >= 60) return (min / 60) + " h" + (min % 60 == 0 ? "" : " " + String.format("%02d", min % 60));
        return min + Lang.t(" min");
    }

    static String secs(double s) {
        return s >= 100 ? Math.round(s) + " s" : String.format(Locale.ROOT, "%.1f s", s);
    }

    /** Quantité par jour lisible : 1 413, 10.4, 0.24, 0.0021. */
    static String qty(double v) {
        if (v >= 100) return Stats.fmt(v);
        if (v >= 1) return String.format(Locale.ROOT, "%.1f", v);
        if (v >= 0.01) return String.format(Locale.ROOT, "%.2f", v);
        return String.format(Locale.ROOT, "%.4f", v);
    }
}

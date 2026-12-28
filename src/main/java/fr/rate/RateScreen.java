package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.HtmlExporter;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Statistiques d'une activité : graphique par session, par maire ou calendrier, totaux et drops.
 * On y arrive depuis le menu ({@link HubScreen}) ; pour les slayers, des onglets passent d'un boss à l'autre.
 */
public class RateScreen extends BaseScreen {
    private static final int MAX_BARS = 30;
    private static int metricIndex = 0;
    /** 0 = par session, 1 = par maire, 2 = calendrier. */
    private static int view = 0;
    private static java.time.YearMonth month = java.time.YearMonth.now();
    private static final String[] MONTHS = {"Janvier", "Février", "Mars", "Avril", "Mai", "Juin", "Juillet", "Août",
            "Septembre", "Octobre", "Novembre", "Décembre"};
    private String activityId;
    private long resetConfirm;

    public RateScreen(String activityId, net.minecraft.client.gui.screens.Screen parent) {
        super("Rate", parent);
        this.activityId = activityId;
    }

    @Override
    protected String category() {
        return activity().group == null ? activity().id : activity().group;
    }

    @Override
    protected String heading() {
        RateConfig.Activity a = activity();
        return "§7· " + ("slayer".equals(a.group) ? "Slayer · " : "fishing".equals(a.group) ? "Fishing · " : fr.rate.core.Mining.is(a) ? "Mining · " : "") + a.name;
    }

    /** Onglets : les activités du même groupe (les 6 slayers), sinon aucun. */
    private List<RateConfig.Activity> siblings() {
        RateConfig.Activity a = activity();
        List<RateConfig.Activity> out = new ArrayList<>();
        if (a.group == null) return out;
        for (RateConfig.Activity o : RateMod.config.activities) {
            if (!a.group.equals(o.group)) continue;
            // pêche : 12 lieux, on ne garde que ceux où tu as pêché (et le lieu affiché)
            if ("fishing".equals(a.group) && !o.id.equals(a.id) && !hasData(o)) continue;
            if (fr.rate.core.AllFishing.ID.equals(o.id)) out.add(0, o);
            else out.add(o);
        }
        return out;
    }

    private RateConfig.Activity activity() {
        RateConfig.Activity a = RateMod.config.activity(activityId);
        return a != null ? a : RateMod.config.activities.get(0);
    }

    static boolean hasData(RateConfig.Activity a) {
        return !RateMod.history.of(a.id).isEmpty() || RateMod.tracker.current(a.id) != null;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        RateConfig.Activity a = activity();
        tipSession = null;
        List<Stats.Metric> metrics = Stats.metrics(a, RateMod.prices, RateMod.history.of(a.id));
        if (metricIndex >= metrics.size()) metricIndex = 0;
        Stats.Metric metric = metrics.get(metricIndex);

        // ---- ligne 1 : retour, boss (slayers), vue
        int tx = x;
        ui.button(tx, y, 52, 16, "◀ Menu", false, this::onClose);
        tx += 58;
        List<RateConfig.Activity> sib = siblings();
        int segW = Math.min(216, w / 3);
        int tabSpace = x + w - segW - 6 - tx;
        for (RateConfig.Activity o : sib) {
            int tw = Math.min(font.width(o.name) + 14, tabSpace / Math.max(1, sib.size()) - 2);
            String label = hasData(o) ? o.name : "§8" + o.name;
            ui.tab(tx, y, tw, label, o.id.equals(a.id), () -> {
                activityId = o.id;
                metricIndex = 0;
            });
            tx += tw + 2;
        }
        ui.segmented(x + w - segW, y, segW, new String[]{Lang.t("Par session"), Lang.t("Par maire"), Lang.t("Calendrier")}, view, i -> view = i);

        // ---- ligne 2 : métriques
        int mx = x, my = y + 22;
        for (int i = 0; i < metrics.size(); i++) {
            final int idx = i;
            int bw = font.width(metrics.get(i).label()) + 12;
            if (mx + bw > x + w) {
                mx = x;
                my += 18;
            }
            ui.button(mx, my, bw, 15, metrics.get(i).label(), i == metricIndex, () -> metricIndex = idx);
            mx += bw + 4;
        }

        // ---- données
        List<Session> all = new ArrayList<>(RateMod.history.of(a.id));
        Session liveRaw = RateMod.tracker.current(a.id);
        Session live = null;
        if (liveRaw != null) {
            live = Stats.total(List.of(liveRaw), a.id);
            live.start = liveRaw.start;
            live.mayor = liveRaw.mayor;
            live.minister = liveRaw.minister;
            live.dropValue = RateMod.prices.value(liveRaw.drops);
            all.add(live);
        }

        // ---- graphique
        int actionsH = 20;
        int cardsH = view == 2 ? Math.max(58, (int) ((h - (my - y) - actionsH) * 0.26))
                : Math.max(70, (int) ((h - (my - y) - actionsH) * 0.42));
        int cy = my + 22;
        int ch = y + h - actionsH - cardsH - 8 - cy;
        Ui.card(g, x, cy, w, ch);
        List<Session> scope = all;
        String scopeName = "Total";
        if (view == 2) {
            scope = drawCalendar(g, a, metric, all, x + 8, cy + 6, w - 16, ch - 12, mouseX, mouseY);
            scopeName = Lang.t(MONTHS[month.getMonthValue() - 1]);
        } else {
            g.text(font, metric.label() + (view == 1 ? Lang.t(" par maire") : a.virtual ? Lang.t(" par session") : Lang.t(" par session §8· clic droit sur une barre pour l'effacer")), x + 8, cy + 6, Ui.TEXT, false);
            drawChart(g, a, metric, all, live, x + 8, cy + 18, w - 16, ch - 30, mouseX, mouseY);
        }

        // ---- cartes du bas
        int by = cy + ch + 6;
        Session t = Stats.total(scope, a.id);
        boolean corpses = fr.rate.core.Mining.CORPSE.equals(a.id);
        int half = corpses ? (w - 12) * 30 / 100 : (w - 6) / 2;
        if (corpses) {
            int kw = (w - 12) * 34 / 100;
            drawCorpses(g, t, x + half + 6, by, kw, cardsH);
            drawDrops(g, a, t, x + half + kw + 12, by, w - half - kw - 12, cardsH);
        } else {
            drawDrops(g, a, t, x + half + 6, by, w - half - 6, cardsH);
        }
        drawTotals(g, a, t, scope.size(), scopeName, x, by, half, cardsH);

        // ---- actions
        int ay = y + h - 16;
        int bx = x;
        if (!a.virtual && RateMod.tracker.current(a.id) != null) { // remise à zéro de la session en cours (deux clics)
            boolean confirm = System.currentTimeMillis() < resetConfirm;
            bx = action(bx, ay, confirm ? Lang.t("§cConfirmer le reset") : "Reset session", () -> {
                if (System.currentTimeMillis() < resetConfirm) {
                    RateMod.tracker.discard(a.id);
                    resetConfirm = 0;
                    toast(Lang.t("Session remise à zéro (l'historique est gardé)"));
                } else {
                    resetConfirm = System.currentTimeMillis() + 3000;
                }
            });
        }
        if ("slayer".equals(a.group)) bx = action(bx, ay, Lang.t("Profit & coûts"), () -> minecraft.gui.setScreen(new ProfitScreen(this, a.id)));
        if ("fishing".equals(a.group)) bx = action(bx, ay, "Mobs & loots", () -> minecraft.gui.setScreen(new MobLootScreen(this, a.id)));
        bx = action(bx, ay, Lang.t("Prix des objets"), () -> minecraft.gui.setScreen(new PricesScreen(this, a.id)));
        bx = action(bx, ay, "Animations", () -> minecraft.gui.setScreen(new AnimationScreen(this)));
        action(bx, ay, "Dyes", () -> minecraft.gui.setScreen(new DyeScreen(this)));
        String eraseLabel = Lang.t("§cEffacer ") + a.name;
        int ew = font.width(eraseLabel) + 14;
        if (!a.virtual) ui.button(x + w - ew, ay, ew, 16, eraseLabel, false, () -> minecraft.gui.setScreen(HardResetScreen.activity(this, a)));
        if (tipSession != null) drawTip(g, a, mouseX, mouseY); // en dernier : par-dessus tout
    }

    // ------------------------------------------------------------------ détail au survol

    /** Session, jour ou maire sous la souris (null = rien). */
    private Session tipSession;
    private String tipTitle, tipHint;

    private void tip(Session s, String title, String hint) {
        tipSession = s;
        tipTitle = title;
        tipHint = hint;
    }

    private record TipCell(String left, String right, String icon) {}

    /** Fenêtre au survol : profit, compteurs, mobs et drops de la session, du jour ou du maire. */
    private void drawTip(GuiGraphicsExtractor g, RateConfig.Activity a, int mouseX, int mouseY) {
        Session s = tipSession;
        int w = Math.min(380, width - 12), col = (w - 24) / 2, maxH = height - 8;

        List<TipCell> drops = new ArrayList<>();
        List<Map.Entry<String, Long>> ds = new ArrayList<>();
        for (Map.Entry<String, Long> d : s.drops.entrySet()) if (a.isLoot(d.getKey())) ds.add(d);
        ds.sort((p, q) -> {
            double vp = Math.max(0, RateMod.prices.price(p.getKey())) * p.getValue(), vq = Math.max(0, RateMod.prices.price(q.getKey())) * q.getValue();
            return vp != vq ? Double.compare(vq, vp) : Long.compare(q.getValue(), p.getValue());
        });
        for (Map.Entry<String, Long> d : ds) {
            double v = Math.max(0, RateMod.prices.price(d.getKey())) * d.getValue();
            drops.add(new TipCell(d.getKey(), "§fx" + d.getValue() + (v > 0 ? " §a" + Stats.fmt(v) : ""), d.getKey()));
        }
        List<TipCell> mobs = new ArrayList<>();
        List<Map.Entry<String, Long>> ms = new ArrayList<>();
        for (Map.Entry<String, Long> c : s.counters.entrySet()) if (c.getKey().startsWith("mob:") || c.getKey().startsWith("corpse:") || c.getKey().startsWith("boss:")) ms.add(c);
        ms.sort(Stats.RAREST);
        for (Map.Entry<String, Long> c : ms) mobs.add(new TipCell(c.getKey().startsWith("corpse:") ? Stats.pretty(c.getKey()) + " Corpse" : c.getKey().substring(c.getKey().indexOf(':') + 1), "§f" + c.getValue(), null));

        // place : l'en-tête, 3 rangées de mobs au plus, le reste pour les drops
        fr.rate.core.BaitCraft.Hourly whale = "fishing".equals(a.group) ? fr.rate.core.BaitCraft.hourly(s, RateMod.prices) : null;
        boolean crafts = whale != null && whale.boxes() > 0;
        int extra = whale == null ? 0 : crafts ? 36 : 24;
        int mobRows = Math.min(3, (mobs.size() + 1) / 2), fixed = 48 + extra + (mobRows > 0 ? 14 + mobRows * 11 : 0) + 14 + (tipHint == null ? 4 : 15);
        int dropRows = Math.max(1, Math.min((drops.size() + 1) / 2, (maxH - fixed) / 13));
        int h = fixed + dropRows * 13;
        int x = mouseX + 12, y = mouseY + 12;
        if (x + w > width - 4) x = mouseX - 12 - w;
        x = Math.max(4, Math.min(x, width - 4 - w));
        y = Math.max(4, Math.min(y, height - 4 - h));

        Ui.round(g, x, y, w, h, 0xFA141925);
        Ui.outline(g, x, y, w, h, Ui.ACCENT);
        g.text(font, Ui.ellipsis(font, tipTitle, w - 16), x + 8, y + 7, Ui.ACCENT, false);
        g.text(font, Stats.duration(s.activeMs) + " · " + s.get(a.rateBase) + " " + Stats.pretty(a.rateBase).toLowerCase(Locale.ROOT)
                + " §8(" + Stats.fmt(Stats.perHour(s, a.rateBase)) + "/h)", x + 8, y + 20, Ui.TEXT, false);
        boolean counted = crafts && fr.rate.core.BaitCraft.bonus(s.drops, RateMod.prices) > 0; // le profit du haut compte déjà le craft
        g.text(font, "Profit " + Ui.money(Stats.profit(s, RateMod.prices)) + " §8(" + Stats.fmt(Stats.profitPerHour(s, RateMod.prices)) + "/h)" + (counted ? Lang.t(" §8· craft compris") : ""),
                x + 8, y + 32, Ui.MUTED, false);
        int ly = y + 45 + extra;
        if (whale != null) { // plusieurs façons de lire le profit de la session
            int wy = y + 44;
            if (crafts) {
                g.text(font, Lang.t("Sans craft §8(tout vendu tel quel)"), x + 8, wy, Ui.MUTED, false);
                Ui.right(g, font, Ui.money(whale.sold()) + "§7/h", x + w - 8, wy, Ui.TEXT);
                wy += 12;
            }
            String boxes = whale.boxes() == 0 ? Lang.t("Aucune Whale Box à craft") : Lang.t("Avec ") + whale.boxes() + " Whale Box §8(" + whale.boxes() * fr.rate.core.BaitCraft.BAITS + " baits)";
            g.text(font, boxes, x + 8, wy, Ui.MUTED, false);
            double gain = whale.profit() - whale.sold();
            Ui.right(g, font, (crafts ? (gain >= 0 ? "§a(+" : "§c(-") + Stats.fmt(Math.abs(gain)) + ") " : "") + Ui.money(whale.profit()) + "§7/h", x + w - 8, wy, Ui.TEXT);
            g.text(font, Lang.t("Pareil, sans les Hydra Head §8(x") + whale.heads() + ")", x + 8, wy + 12, Ui.MUTED, false);
            Ui.right(g, font, Ui.money(whale.noHead()) + "§7/h", x + w - 8, wy + 12, Ui.TEXT);
        }
        if (mobRows > 0) {
            g.text(font, (fr.rate.core.Mining.is(a) ? "Corpses" : "Mobs") + (mobs.size() > mobRows * 2 ? " §8(" + mobs.size() + Lang.t(" différents)") : ""), x + 8, ly, Ui.ACCENT, false);
            ly = cells(g, mobs, mobRows, 11, x + 8, ly + 12, col) + 2;
        }
        int hidden = drops.size() - dropRows * 2;
        g.text(font, "Drops" + (hidden > 0 ? " §8(+" + hidden + Lang.t(" autres moins chers)") : ""), x + 8, ly, Ui.ACCENT, false);
        ly += 12;
        if (drops.isEmpty()) {
            g.text(font, Lang.t("Aucun drop"), x + 8, ly, Ui.FAINT, false);
            ly += 13;
        } else {
            ly = cells(g, drops, dropRows, 13, x + 8, ly, col);
        }
        if (tipHint != null) g.text(font, tipHint, x + 8, ly + 3, Ui.FAINT, false);
    }

    /** Liste sur deux colonnes, lue de gauche à droite. */
    private int cells(GuiGraphicsExtractor g, List<TipCell> list, int rows, int rowH, int x, int y, int col) {
        for (int i = 0; i < Math.min(list.size(), rows * 2); i++) {
            TipCell c = list.get(i);
            int cx = x + (i % 2) * (col + 8), cy = y + (i / 2) * rowH, tx = cx;
            if (c.icon() != null) {
                g.pose().pushMatrix();
                g.pose().translate(cx, cy - 1);
                g.pose().scale(0.625f, 0.625f);
                ItemIcons.draw(g, c.icon(), 0x808080, 0, 0);
                g.pose().popMatrix();
                tx += 13;
            }
            g.text(font, Ui.ellipsis(font, c.left(), col - (tx - cx) - font.width(c.right()) - 4), tx, cy, Ui.MUTED, false);
            Ui.right(g, font, c.right(), cx + col, cy, Ui.TEXT);
        }
        return y + rows * rowH;
    }

    private int action(int x, int y, String label, Runnable r) {
        int w = font.width(label) + 14;
        ui.button(x, y, w, 16, label, false, r);
        return x + w + 4;
    }

    private void drawChart(GuiGraphicsExtractor g, RateConfig.Activity a, Stats.Metric metric, List<Session> all, Session live,
                           int x, int y, int w, int h, int mouseX, int mouseY) {
        List<Session> bars = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<String> infos = new ArrayList<>();
        if (view == 1) {
            for (Stats.MayorGroup grp : Stats.byMayor(all, a.id)) {
                bars.add(grp.total());
                labels.add(grp.label());
                infos.add(grp.label() + " · " + grp.sessions() + " sessions · " + Stats.duration(grp.total().activeMs));
            }
        } else {
            List<Session> recent = all.size() > MAX_BARS ? all.subList(all.size() - MAX_BARS, all.size()) : all;
            for (Session s : recent) {
                bars.add(s);
                labels.add(s == live ? Lang.t("en cours") : Stats.date(s.start).substring(0, 5));
                infos.add((s == live ? Lang.t("En cours") : Stats.date(s.start)) + " · " + Stats.duration(s.activeMs) + " · " + s.mayorLabel());
            }
        }
        if (bars.isEmpty() || h < 20) {
            g.text(font, Lang.t("Aucune session pour l'instant — joue un peu ou importe tes logs."), x, y + 6, Ui.MUTED, false);
            return;
        }
        double max = 0, min = 0, sum = 0;
        boolean profit = metric.label().startsWith("Profit"), partial = false;
        for (Session s : bars) {
            double v = metric.fn().applyAsDouble(s);
            max = Math.max(max, v);
            min = Math.min(min, v);
            sum += v;
            partial |= profit && Stats.missingSacks(s, a);
        }
        if (max <= 0 && min >= 0) max = 1;
        double high = max * 1.12, low = min * 1.12, range = high - low;
        int left = x + 34, plotW = w - 34, plotH = h - 12;
        if (partial) {
            Ui.right(g, font, Ui.ellipsis(font, Lang.t("§8barres grises : loot des sacks absent des vieux logs, vrai profit plus haut"), w / 2 + 60), x + w, y - 12, Ui.FAINT);
        }

        // grille ; zéro n'est tout en bas que si rien n'est négatif
        int zero = y + (int) Math.round(plotH * high / range);
        for (int i = 0; i <= 4; i++) {
            int gy = y + plotH - (int) Math.round(plotH * i / 4.0);
            if (min < 0 && Math.abs(gy - zero) < 9) continue;
            g.fill(left, gy, left + plotW, gy + 1, 0x30FFFFFF);
            String v = fmt(low + range * i / 4, metric);
            g.text(font, v, left - 4 - font.width(v), gy - 4, Ui.FAINT, false);
        }
        g.fill(left, zero, left + plotW, zero + 1, Ui.BORDER_HOVER);
        String nil = fmt(0, metric);
        g.text(font, nil, left - 4 - font.width(nil), zero - 4, Ui.FAINT, false);
        // moyenne
        double avg = sum / bars.size();
        int ay = y + (int) Math.round(plotH * (high - avg) / range);
        for (int dx = 0; dx < plotW; dx += 6) g.fill(left + dx, ay, left + Math.min(plotW, dx + 3), ay + 1, 0x90FFB020);

        int slot = Math.max(3, plotW / bars.size());
        int bw = Math.max(2, Math.min(28, slot - 3));
        int every = Math.max(1, (int) Math.ceil(36.0 / slot));
        for (int i = 0; i < bars.size(); i++) {
            Session s = bars.get(i);
            double v = metric.fn().applyAsDouble(s);
            int bx = left + i * slot + (slot - bw) / 2;
            int bh = Math.max(1, (int) Math.round(plotH * Math.abs(v) / range));
            int top = v < 0 ? zero + 1 : zero - bh;
            boolean isLive = s == live, sacks = profit && Stats.missingSacks(s, a);
            boolean over = mouseX >= left + i * slot && mouseX < left + (i + 1) * slot && mouseY >= y && mouseY < y + plotH;
            int color = isLive ? Ui.GOOD : over ? 0xFFFFD166 : sacks ? 0xFF6B7385 : v < 0 ? Ui.BAD : Ui.ACCENT;
            Ui.round(g, bx, top, bw, bh, color);
            if (bh > 3 && v > 0) g.fill(bx + 1, top + 1, bx + bw - 1, top + 2, 0x50FFFFFF); // reflet
            if (bw >= 24) {
                String vs = fmt(v, metric);
                // un négatif trop bas pour écrire dessous : son montant passe au-dessus de la ligne zéro
                int ty = v >= 0 ? top - 9 : top + bh + 10 <= y + plotH ? top + bh + 2 : zero - 9;
                g.text(font, vs, bx + (bw - font.width(vs)) / 2, ty, Ui.TEXT, false);
            }
            if (i % every == 0 || i == bars.size() - 1) {
                String lab = Ui.ellipsis(font, labels.get(i), Math.max(30, slot * every - 4));
                g.text(font, lab, bx, y + plotH + 3, isLive ? Ui.GOOD : Ui.FAINT, false);
            }
            if (over) {
                tip(s, infos.get(i) + (sacks ? Lang.t(" · sacks non comptés") : ""), view == 0 && !a.virtual ? Lang.t("clic droit : effacer cette session") : null);
            }
            if (view == 0 && s.start > 0 && !a.virtual) { // vue par session : clic droit sur une barre = effacer cette session
                final long start = s.start;
                ui.rightArea(left + i * slot, y, slot, plotH, () -> minecraft.gui.setScreen(HardResetScreen.session(this, a, start)));
            }
        }
    }

    private void drawTotals(GuiGraphicsExtractor g, RateConfig.Activity a, Session t, int sessions, String title, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        g.text(font, title, x + 8, y + 6, Ui.ACCENT, false);
        g.text(font, sessions + " sessions · " + Stats.duration(t.activeMs), x + 8 + font.width(title) + 6, y + 6, Ui.FAINT, false);
        int ly = y + 20;
        ly = row(g, x, ly, w, Stats.pretty(a.rateBase), count(t.get(a.rateBase)) + "  §8" + Stats.fmt(Stats.perHour(t, a.rateBase)) + "/h", y + h);
        for (String k : a.hudKeys) {
            if (k.equals(a.rateBase)) continue;
            ly = row(g, x, ly, w, Stats.pretty(k), count(t.get(k)) + "  §8" + Stats.fmt(Stats.perHour(t, k)) + "/h", y + h);
        }
        if ("fishing".equals(a.group)) {
            double cpc = Stats.castsPerCatch(t);
            ly = row(g, x, ly, w, Lang.t("§bLancers par SC"), cpc > 0 ? String.format(Locale.ROOT, "%.1f", cpc) : "§8—", y + h);
            ly = row(g, x, ly, w, "§bDouble hook", String.format(Locale.ROOT, "%.1f%%", Stats.doubleHookPct(t)), y + h);
            ly = row(g, x, ly, w, "§bLoot share", t.get("lootShare") + "  §8" + Stats.fmt(Stats.perHour(t, "lootShare")) + "/h", y + h);
        }
        if (fr.rate.core.Mining.is(a)) {
            for (Map.Entry<String, Long> p : fr.rate.core.Mining.powder(t).entrySet()) {
                ly = row(g, x, ly, w, "§2" + p.getKey() + " Powder", Stats.fmt(p.getValue()) + "  §8" + Stats.fmt(p.getValue() / t.hours()) + "/h", y + h);
            }
        }
        List<Map.Entry<String, Long>> shafts = new ArrayList<>();
        for (Map.Entry<String, Long> e : t.counters.entrySet()) if (e.getKey().startsWith("shaft:")) shafts.add(e);
        shafts.sort((p, q) -> Long.compare(q.getValue(), p.getValue()));
        for (Map.Entry<String, Long> e : shafts) {
            fr.rate.core.Shafts.Type type = fr.rate.core.Shafts.type(e.getKey().substring(6));
            ly = row(g, x, ly, w, type.color() + type.name(), e.getValue() + "  §8" + Stats.pct(e.getValue(), t.get("shafts")), y + h);
        }
        if (t.get("cocooned") > 0 || "fishing".equals(a.group)) {
            ly = row(g, x, ly, w, "§bCocooned", t.get("cocooned") + "  §8" + Stats.fmt(Stats.perHour(t, "cocooned")) + "/h", y + h);
        }
        ly = row(g, x, ly, w, a.group != null ? Lang.t("Profit net") : "Profit", Ui.money(Stats.profit(t, RateMod.prices)) + "  §8"
                + Stats.fmt(Stats.profitPerHour(t, RateMod.prices)) + "/h", y + h);
        for (RateConfig.Ratio r : a.ratios) {
            ly = row(g, x, ly, w, "§d" + r.label, t.get(r.num) + "  §8" + Stats.pct(t.get(r.num), t.get(r.den)), y + h);
        }
    }

    private static String count(long n) {
        return n >= 100_000 ? Stats.fmt(n) : String.valueOf(n);
    }

    /** Corpses : nombre et part par type, clés dépensées, valeur du loot, profit par corpse. */
    private void drawCorpses(GuiGraphicsExtractor g, Session t, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        long all = t.get("corpses");
        g.text(font, "Corpses", x + 8, y + 6, Ui.ACCENT, false);
        g.text(font, all + "  " + Stats.fmt(Stats.perHour(t, "corpses")) + "/h", x + 8 + font.width("Corpses") + 6, y + 6, Ui.FAINT, false);
        double[] keys = fr.rate.core.Mining.keys(t, RateMod.prices);
        double loot = RateMod.prices.value(t.drops);
        int ly = y + 20;
        ly = row(g, x, ly, w, Lang.t("Profit par corpse"), all > 0 ? "§a" + Stats.fmt((loot - keys[1]) / all) : "—", y + h);
        ly = row(g, x, ly, w, Lang.t("Valeur du loot"), Stats.fmt(loot), y + h);
        ly = row(g, x, ly, w, Lang.t("Clés §8(") + (long) keys[0] + (t.get("keysSaved") > 0 ? ", " + t.get("keysSaved") + Lang.t(" gardées") : "") + ")", keys[1] > 0 ? "§c-" + Stats.fmt(keys[1]) : "0", y + h);
        for (String c : fr.rate.core.Mining.CORPSES) {
            long n = t.get("corpse:" + c);
            if (n == 0 && all > 0) continue;
            String key = fr.rate.core.Mining.key(c);
            double p = key == null ? 0 : RateMod.prices.price(key);
            ly = row(g, x, ly, w, Stats.pretty("corpse:" + c) + (key == null ? "" : Lang.t(" §8clé ") + (p > 0 ? Stats.fmt(p) : "?")), n + "  §8" + Stats.pct(n, all), y + h);
        }
    }

    private int row(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int limit) {
        if (y > limit - 11) return y;
        g.text(font, label, x + 8, y, Ui.MUTED, false);
        Ui.right(g, font, value, x + w - 8, y, Ui.TEXT);
        return y + 11;
    }

    private void drawDrops(GuiGraphicsExtractor g, RateConfig.Activity a, Session t, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        g.text(font, "Drops", x + 8, y + 6, Ui.ACCENT, false);
        g.text(font, fr.rate.core.Mining.is(a) ? Lang.t("par heure") : "fishing".equals(a.group) ? Lang.t("% par sea creature") : Lang.t("% sur le mob qui le donne"), x + 8 + font.width("Drops") + 6, y + 6, Ui.FAINT, false);
        int ly = y + 23;
        if (t.drops.isEmpty()) {
            g.text(font, Lang.t("Aucun drop"), x + 8, ly + 2, Ui.FAINT, false);
            return;
        }
        List<Map.Entry<String, Long>> drops = new ArrayList<>();
        for (Map.Entry<String, Long> d : t.drops.entrySet()) if (a.isLoot(d.getKey())) drops.add(d);
        // les plus gros gains d'abord (valeur totale), puis les plus rares
        drops.sort((p, q) -> {
            double vp = Math.max(0, RateMod.prices.price(p.getKey())) * p.getValue();
            double vq = Math.max(0, RateMod.prices.price(q.getKey())) * q.getValue();
            return vp != vq ? Double.compare(vq, vp) : Long.compare(p.getValue(), q.getValue());
        });
        for (Map.Entry<String, Long> d : drops) {
            if (ly > y + h - 15) break;
            ItemIcons.draw(g, d.getKey(), 0x808080, x + 6, ly - 4);
            double mf = t.avgMf(d.getKey());
            double value = RateMod.prices.price(d.getKey()) * d.getValue();
            String right = "§f" + count(d.getValue()) + " §8" + (fr.rate.core.Mining.is(a) ? Stats.fmt(d.getValue() / t.hours()) + "/h" : Stats.pct(d.getValue(), t.get(a.sourceOf(d.getKey()))))
                    + (mf >= 0 ? " §d✯" + Math.round(mf) : "") + (value > 0 ? " §a" + Stats.fmt(value) : "");
            int rw = font.width(right);
            g.text(font, Ui.ellipsis(font, d.getKey(), w - 34 - rw), x + 26, ly, Ui.TEXT, false);
            Ui.right(g, font, right, x + w - 8, ly, Ui.TEXT);
            ly += 17;
        }
    }

    /**
     * Calendrier du mois : chaque jour = toutes ses sessions additionnées (temps total, total des boss),
     * donc le taux du jour = total / temps passé, sans être faussé par les petites sessions.
     * @return les sessions du mois affiché (pour les totaux du bas)
     */
    private List<Session> drawCalendar(GuiGraphicsExtractor g, RateConfig.Activity a, Stats.Metric metric, List<Session> all,
                                       int x, int y, int w, int h, int mouseX, int mouseY) {
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.util.TreeMap<java.time.LocalDate, Session> days = Stats.byDay(all, a.id, zone);
        List<Session> inMonth = new ArrayList<>();
        for (Session s : all) {
            if (s.start > 0 && java.time.YearMonth.from(java.time.Instant.ofEpochMilli(s.start).atZone(zone)).equals(month)) inMonth.add(s);
        }

        // en-tête : ◀ Mois Année ▶
        String title = Lang.t(MONTHS[month.getMonthValue() - 1]) + " " + month.getYear();
        ui.icon(x, y, "◀", () -> month = month.minusMonths(1));
        g.text(font, title, x + 22, y + 4, Ui.TEXT, false);
        ui.icon(x + 26 + font.width(title), y, "▶", () -> month = month.plusMonths(1));
        Session mt = Stats.total(inMonth, a.id);
        String sum = metric.label() + Lang.t(" du mois : §f") + fmt(metric.fn().applyAsDouble(mt), metric)
                + " §8· " + mt.get(a.rateBase) + " " + Stats.pretty(a.rateBase).toLowerCase(Locale.ROOT) + Lang.t(" en ") + Stats.duration(mt.activeMs);
        Ui.right(g, font, sum, x + w, y + 4, Ui.MUTED);
        String hint = Lang.t("§8clic droit sur un jour pour l'effacer");
        int hx = x + 26 + font.width(title) + 24;
        if (hx + font.width(hint) < x + w - font.width(sum) - 10) g.text(font, hint, hx, y + 4, Ui.FAINT, false);

        // grille 7 × 6
        String[] head = Lang.french ? new String[]{"L", "M", "M", "J", "V", "S", "D"} : new String[]{"M", "T", "W", "T", "F", "S", "S"};
        int gy = y + 22, cw = w / 7;
        int rows = 6, chh = Math.max(14, (h - 34) / rows);
        for (int i = 0; i < 7; i++) {
            Ui.round(g, x + i * cw + 1, gy, cw - 2, 11, 0xFF2E5A8C);
            g.text(font, head[i], x + i * cw + (cw - font.width(head[i])) / 2, gy + 2, Ui.TEXT, false);
        }
        double max = 0;
        for (Map.Entry<java.time.LocalDate, Session> e : days.entrySet()) {
            if (java.time.YearMonth.from(e.getKey()).equals(month)) max = Math.max(max, metric.fn().applyAsDouble(e.getValue()));
        }
        java.time.LocalDate first = month.atDay(1);
        int offset = first.getDayOfWeek().getValue() - 1; // lundi = 0
        java.time.LocalDate today = java.time.LocalDate.now(zone);
        int ty0 = gy + 13;
        for (int cell = 0; cell < rows * 7; cell++) {
            int day = cell - offset + 1;
            if (day < 1 || day > month.lengthOfMonth()) continue;
            int cx = x + (cell % 7) * cw + 1, cy = ty0 + (cell / 7) * chh;
            java.time.LocalDate date = month.atDay(day);
            Session d = days.get(date);
            double v = d == null ? 0 : metric.fn().applyAsDouble(d);
            boolean over = mouseX >= cx && mouseX < cx + cw - 2 && mouseY >= cy && mouseY < cy + chh - 2;
            int bg = d == null ? 0xFF1B212D : heat(max <= 0 ? 0 : v / max);
            Ui.round(g, cx, cy, cw - 2, chh - 2, over ? 0xFF2A3348 : bg);
            Ui.outline(g, cx, cy, cw - 2, chh - 2, date.equals(today) ? Ui.ACCENT : over ? Ui.BORDER_HOVER : 0xFF262D3B);
            g.text(font, String.valueOf(day), cx + 3, cy + 2, d == null ? Ui.FAINT : Ui.MUTED, false);
            if (d != null) {
                String vs = fmt(v, metric);
                if (chh >= 24) {
                    g.text(font, vs, cx + (cw - 2 - font.width(vs)) / 2, cy + chh / 2 - 3, Ui.TEXT, true);
                } else {
                    Ui.right(g, font, vs, cx + cw - 5, cy + 2, Ui.TEXT);
                }
                ui.rightArea(cx, cy, cw - 2, chh - 2, () -> minecraft.gui.setScreen(HardResetScreen.day(this, a, date)));
                if (over) {
                    int n = 0;
                    for (Session o : inMonth) if (java.time.Instant.ofEpochMilli(o.start).atZone(zone).toLocalDate().equals(date)) n++;
                    tip(d, date.getDayOfMonth() + " " + (Lang.french ? MONTHS[date.getMonthValue() - 1].toLowerCase(Locale.ROOT) : Lang.t(MONTHS[date.getMonthValue() - 1])) + " " + date.getYear()
                            + " · " + n + " session" + (n > 1 ? "s" : ""), Lang.t("clic droit : effacer ce jour"));
                }
            }
        }
        return inMonth;
    }

    /** Fond d'une case : du bleu sombre (faible) au doré (meilleur jour du mois). */
    private static int heat(double f) {
        f = Math.max(0, Math.min(1, f));
        int r = (int) (0x22 + (0x8A - 0x22) * f), gr = (int) (0x2A + (0x62 - 0x2A) * f), b = (int) (0x3A + (0x10 - 0x3A) * f);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    private static String fmt(double v, Stats.Metric m) {
        return m.percent() ? String.format(Locale.ROOT, "%.2f%%", v) : Stats.fmt(v);
    }
}

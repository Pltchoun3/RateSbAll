package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.MinionBook;
import fr.rate.core.MinionFuel;
import fr.rate.core.Prices;
import fr.rate.core.RateConfig;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Prix de tes carburants de minion et réglages.
 * Une ligne par carburant : ceux de tes minions d'abord (★), les 15 carburants Inferno sur demande.
 * Tu tapes dans « Ton prix » ce que tu as payé le carburant (ou ce que son craft t'a coûté) ; vide = prix du marché.
 */
public class MinionFuelScreen extends BaseScreen {
    private static final int ROW = 22;
    private static final String EYE = fr.rate.core.InfernoModel.EYEDROPS;
    private static boolean showAll;
    /** Carburant mis en avant (ouvert depuis le menu d'un minion), ou null. */
    private final String focusKey;
    private final Map<String, EditBox> boxes = new LinkedHashMap<>();
    private final Map<String, Integer> usedBy = new LinkedHashMap<>();
    private final List<String> rows = new ArrayList<>();
    private int scroll;

    public MinionFuelScreen(Screen parent) {
        this(parent, null);
    }

    public MinionFuelScreen(Screen parent, String focusKey) {
        super("Rate", parent);
        this.focusKey = focusKey;
    }

    @Override
    protected String heading() {
        return Lang.t("§7· Minions : prix du carburant & réglages");
    }

    private int leftW(int w) {
        return Math.min(390, (int) (w * 0.6));
    }

    @Override
    protected void init() {
        boxes.clear();
        usedBy.clear();
        rows.clear();
        for (MinionBook.Minion m : RateMod.minions.island()) {
            if (m.fuelKey != null && m.fuelDurationH > 0) usedBy.merge(m.fuelKey, 1, Integer::sum);
        }
        List<String> used = new ArrayList<>(usedBy.keySet());
        used.sort((a, b) -> usedBy.get(b) - usedBy.get(a));
        if (focusKey != null && !used.contains(focusKey)) used.add(0, focusKey);
        rows.addAll(used);
        if (RateMod.config.minionEyedrops) rows.add(EYE);
        if (showAll || used.isEmpty()) {
            for (int gr = 3; gr >= 1; gr--) {
                for (String sp : MinionFuel.SPECIALTIES) {
                    String key = MinionFuel.infernoKey(gr, sp);
                    if (!rows.contains(key)) rows.add(key);
                }
            }
        }
        for (String key : rows) {
            EditBox b = new EditBox(font, 0, 0, 74, 10, Component.literal(key));
            b.setBordered(false);
            b.setMaxLength(14);
            double v = RateMod.manualFuelPrice(key);
            b.setValue(v > 0 ? Stats.fmt(v).toLowerCase(Locale.ROOT) : "");
            b.setResponder(text -> RateMod.setManualFuelPrice(key, PricesScreen.parsePrice(text)));
            addRenderableWidget(b);
            boxes.put(key, b);
        }
        EditBox f = focusKey == null ? null : boxes.get(focusKey);
        if (f != null) setFocused(f);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        ui.button(x, y, 52, 16, Lang.t("◀ Retour"), false, this::onClose);

        // ---- prix des carburants
        int lw = leftW(w), ly = y + 24, lh = h - 24;
        Ui.card(g, x, ly, lw, lh);
        g.text(font, Lang.t("Prix de ton carburant"), x + 8, ly + 6, Ui.ACCENT, false);
        g.text(font, Lang.t("§fClique dans « Ton prix » et tape ce que tu as payé"), x + 8, ly + 20, Ui.TEXT, false);
        g.text(font, Lang.t("§fton carburant (ou ce que son craft t'a coûté)."), x + 8, ly + 30, Ui.TEXT, false);
        g.text(font, Lang.t("§8Ex : 2400000, 2.4m, 650k · case vide = prix du marché"), x + 8, ly + 41, Ui.FAINT, false);

        int boxX = x + lw - 8 - 84;
        int hy = ly + 58;
        g.text(font, Lang.t("§7Carburant"), x + 8, hy, Ui.MUTED, false);
        Ui.right(g, font, Lang.t("§7Marché"), boxX - 8, hy, Ui.MUTED);
        g.text(font, Lang.t("§7Ton prix"), boxX + 2, hy, Ui.MUTED, false);
        g.fill(x + 8, hy + 10, x + lw - 8, hy + 11, Ui.BORDER);

        int top = hy + 14, bottom = ly + lh - 26;
        int visible = Math.max(1, (bottom - top) / ROW);
        scroll = Math.max(0, Math.min(scroll, rows.size() - visible));
        for (int i = 0; i < rows.size(); i++) {
            String key = rows.get(i);
            EditBox b = boxes.get(key);
            int idx = i - scroll;
            boolean shown = idx >= 0 && idx < visible;
            if (b != null) b.visible = shown;
            if (!shown) continue;
            int ry = top + idx * ROW;
            if (key.equals(focusKey)) {
                Ui.round(g, x + 4, ry, lw - 8, ROW - 2, Ui.ACCENT_BG);
                Ui.outline(g, x + 4, ry, lw - 8, ROW - 2, Ui.ACCENT);
            }
            String[] label = label(key);
            g.text(font, Ui.ellipsis(font, label[0], boxX - x - 70), x + 10, ry + 2, Ui.TEXT, false);
            int n = usedBy.getOrDefault(key, 0);
            String sub = label[1] + (n > 0 ? Lang.t(" §e★ sur ") + n + " minion" + (n > 1 ? "s" : "") : "");
            g.text(font, sub, x + 10, ry + 11, Ui.FAINT, false);
            double market = RateMod.prices.quote(key, Prices.Source.AUTO).price();
            Ui.right(g, font, market > 0 ? "§f" + Stats.fmt(market) : "§8—", boxX - 8, ry + 6, Ui.TEXT);
            Ui.field(g, boxX, ry + 2, 84, 15, b != null && b.isFocused());
            if (b != null) {
                b.setX(boxX + 5);
                b.setY(ry + 6);
            }
        }
        if (rows.size() > visible) {
            g.text(font, Lang.t("§8molette : ") + (scroll + 1) + "–" + Math.min(rows.size(), scroll + visible) + Lang.t(" sur ") + rows.size(),
                    x + 8, bottom + 2, Ui.FAINT, false);
        }
        if (!usedBy.isEmpty()) {
            String lab = showAll ? Lang.t("Voir seulement tes carburants") : Lang.t("Voir les 15 carburants Inferno");
            int bw = font.width(lab) + 14;
            ui.button(x + lw - 8 - bw, ly + lh - 22, bw, 16, lab, false, () -> {
                showAll = !showAll;
                scroll = 0;
                rebuildWidgets();
            });
        } else {
            g.text(font, Lang.t("§8Aucun carburant vu sur tes minions : ouvre le menu d'un minion"), x + 8, ly + lh - 20, Ui.FAINT, false);
            g.text(font, Lang.t("§8qui en a, sa ligne passera en haut (★)."), x + 8, ly + lh - 11, Ui.FAINT, false);
        }

        // ---- réglages
        int rx = x + lw + 8, rw = w - lw - 8;
        Ui.card(g, rx, ly, rw, lh);
        g.text(font, Lang.t("Réglages"), rx + 8, ly + 6, Ui.ACCENT, false);
        RateConfig c = RateMod.config;
        int ry = ly + 22;
        ui.toggle(rx + 8, ry, rw - 16, Lang.t("Calcul dans le menu du minion"), c.minionMenuHud, () -> c.minionMenuHud = !c.minionMenuHud);
        hint(g, rx, ry + 14, rw, Lang.t("le panneau à côté du menu d'un minion"));
        ry += 32;
        ui.toggle(rx + 8, ry, rw - 16, Lang.t("HUD des minions proches"), c.minionHudEnabled, () -> c.minionHudEnabled = !c.minionHudEnabled);
        hint(g, rx, ry + 14, rw, Lang.t("sur ton île : nombre de minions et profit"));
        ry += 32;
        stepper(g, rx, ry, rw, Lang.t("Distance du HUD"), c.minionHudRange + Lang.t(" blocs"),
                () -> c.minionHudRange = Math.max(5, c.minionHudRange - 5), () -> c.minionHudRange = Math.min(64, c.minionHudRange + 5));
        ry += 24;
        ui.toggle(rx + 8, ry, rw - 16, "Capsaicin Eyedrops", c.minionEyedrops, () -> {
            c.minionEyedrops = !c.minionEyedrops;
            rebuildWidgets();
        });
        hint(g, rx, ry + 14, rw, Lang.t("+30 % de rares, et leur prix retiré du profit"));
        ry += 34;
        for (String l : new String[]{
                Lang.t("§7Bonus de vitesse : rien à régler"),
                Lang.t("§8Rate les lit dans le menu de chaque minion"),
                Lang.t("§8(infusion, Free Will, Flycatcher, balise…)."),
                Lang.t("§8Ouvre chaque minion une fois.")}) {
            if (ry > ly + lh - 10) break;
            g.text(font, Ui.ellipsis(font, l, rw - 16), rx + 8, ry, Ui.MUTED, false);
            ry += 10;
        }
    }

    /** {nom affiché, détail} d'un carburant. */
    private static String[] label(String key) {
        if (key.equals(EYE)) return new String[]{"§9" + EYE, Lang.t("1 par Inferno Hypergolic et par jour")};
        for (int gr = 1; gr <= 3; gr++) {
            for (String sp : MinionFuel.SPECIALTIES) {
                if (!MinionFuel.infernoKey(gr, sp).equals(key)) continue;
                String color = gr == 3 ? "§6" : gr == 2 ? "§5" : "§9";
                int mult = gr == 3 ? 20 : gr == 2 ? 15 : 10;
                return new String[]{color + "Inferno Fuel " + mult + "x §7· " + sp, MinionFuel.GRADES[gr] + Lang.t(" · dure 24 h")};
            }
        }
        MinionBook.Minion with = null;
        for (MinionBook.Minion m : RateMod.minions.island()) if (key.equals(m.fuelKey)) with = m;
        String dur = with == null ? "" : Lang.t("dure ") + MinionMenuHud.hours(with.fuelDurationH);
        return new String[]{"§f" + key, dur};
    }

    private void hint(GuiGraphicsExtractor g, int rx, int y, int rw, String text) {
        g.text(font, Ui.ellipsis(font, "§8" + text, rw - 16), rx + 8, y, Ui.FAINT, false);
    }

    private void stepper(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, Runnable minus, Runnable plus) {
        g.text(font, label, x + 8, y + 4, Ui.TEXT, false);
        ui.icon(x + w - 86, y, "−", minus);
        g.text(font, value, x + w - 46 - font.width(value) / 2, y + 4, Ui.TEXT, false);
        ui.icon(x + w - 24, y, "+", plus);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int margin = Math.max(6, Math.min(24, width / 30));
        int x = margin + 10, w = width - margin * 2 - 20;
        if (mx >= x && mx < x + leftW(w)) {
            scroll += sy < 0 ? 1 : -1;
            if (scroll < 0) scroll = 0;
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }
}

package fr.rate;

import fr.rate.core.DyeTracking;
import fr.rate.core.RateConfig;
import fr.rate.core.Stats;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * Éditeur des HUD (/rate edit) : le HUD des rates et le HUD des dyes.
 * Clic pour sélectionner, glisser pour déplacer, molette pour la taille. Enregistré en quittant.
 */
public class HudEditorScreen extends Screen {
    private static final float MIN_SCALE = 0.5f, MAX_SCALE = 3.0f;
    private static final int SNAP = 6;

    /** Une boîte déplaçable. */
    private interface Box {
        int x();
        int y();
        void move(int x, int y);
        float scale();
        void setScale(float s);
        int w();
        int h();
        void draw(GuiGraphicsExtractor g);
        String name();
    }

    private final Screen parent;

    /** Une des 3 parties du HUD des rates. */
    private final class PartBox implements Box {
        private final String key, label;

        PartBox(String key, String label) {
            this.key = key;
            this.label = label;
        }

        private RateHud.Placed placed() {
            for (RateHud.Placed p : current) if (p.key().equals(key)) return p;
            return null;
        }

        public int x() { RateHud.Placed p = placed(); return p == null ? 0 : p.x(); }
        public int y() { RateHud.Placed p = placed(); return p == null ? 0 : p.y(); }
        public void move(int x, int y) {
            RateConfig.HudPart part = cfg().hudPart(key);
            part.x = x;
            part.y = y;
            if (key.equals("general")) { cfg().hudX = x; cfg().hudY = y; }
            refresh();
        }
        public float scale() { return cfg().hudPart(key).scale; }
        public void setScale(float s) { cfg().hudPart(key).scale = s; refresh(); }
        public int w() { RateHud.Placed p = placed(); return p == null ? 0 : p.w(); }
        public int h() { RateHud.Placed p = placed(); return p == null ? 0 : p.h(); }
        public void draw(GuiGraphicsExtractor g) {
            RateHud.Placed p = placed();
            if (p != null) RateHud.draw(g, p.layout(), p.x(), p.y(), p.scale(), true);
        }
        public String name() { return label; }
        boolean visible() { return placed() != null; }
    }

    private final PartBox general = new PartBox("general", "Général");
    private final PartBox mobs = new PartBox("mobs", "Mobs");
    private final PartBox loot = new PartBox("loot", "Loot");
    private final Box rates = general;
    private List<RateHud.Placed> current = List.of();

    private void refresh() {
        current = RateHud.placed(true, false);
    }
    private final Box dyes = new Box() {
        public int x() { return cfg().dyeHudX; }
        public int y() { return cfg().dyeHudY; }
        public void move(int x, int y) { cfg().dyeHudX = x; cfg().dyeHudY = y; }
        public float scale() { return cfg().dyeHudScale; }
        public void setScale(float s) { cfg().dyeHudScale = s; }
        public int w() { return DyeHud.width(); }
        public int h() { return DyeHud.height(Math.max(1, DyeTracking.hudDyes(cfg()).size())); }
        public void draw(GuiGraphicsExtractor g) {
            List<DyeTracking.Row> rows = DyeHud.rows();
            if (!rows.isEmpty()) DyeHud.draw(g, rows, x(), y(), true);
            else g.fill(x(), y(), x() + w(), y() + h(), 0x60000000);
        }
        public String name() { return "Dyes"; }
    };

    private final Box minionBox = new Box() {
        public int x() { return cfg().minionHudX; }
        public int y() { return cfg().minionHudY; }
        public void move(int x, int y) { cfg().minionHudX = x; cfg().minionHudY = y; }
        public float scale() { return cfg().minionHudScale; }
        public void setScale(float s) { cfg().minionHudScale = s; }
        public int w() { return MinionHud.W; }
        public int h() {
            List<MinionScan.Group> gr = MinionScan.groups.isEmpty() ? MinionHud.sample() : MinionScan.groups;
            return MinionHud.height(gr.size());
        }
        public void draw(GuiGraphicsExtractor g) {
            boolean live = !MinionScan.groups.isEmpty();
            List<MinionScan.Group> gr = live ? MinionScan.groups : MinionHud.sample();
            MinionHud.draw(g, gr, live ? MinionScan.nearby.size() : 13, live ? MinionScan.totalNet : 9_980_000,
                    live ? MinionScan.totalFuel : 24_000_000, true, x(), y(), true);
        }
        public String name() { return "Minions"; }
    };

    /** Animation des drops rares et roulette : la place est gardée en part de l'écran (centre de l'objet). */
    private final Box animBox = new Box() {
        public int x() { return Math.round(width * cfg().animX) - w() / 2; }
        public int y() { return Math.round(height * cfg().animY) - Math.round(RareDropAnimation.BOX_UP * scale()); }
        public void move(int x, int y) {
            cfg().animX = (x + w() / 2) / (float) Math.max(1, width);
            cfg().animY = (y + Math.round(RareDropAnimation.BOX_UP * scale())) / (float) Math.max(1, height);
        }
        public float scale() { return cfg().animScale; }
        public void setScale(float s) { cfg().animScale = s; }
        public int w() { return Math.round(RareDropAnimation.BOX_W * scale()); }
        public int h() { return Math.round((RareDropAnimation.BOX_UP + RareDropAnimation.BOX_DOWN) * scale()); }
        public void draw(GuiGraphicsExtractor g) {
            RareDropAnimation.drawSample(g, font, width, height, selected == this);
        }
        public String name() { return "Animation"; }
    };

    private Box selected = rates;
    private boolean dragging;
    private double grabX, grabY;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("Rate — éditeur du HUD"));
        this.parent = parent;
    }

    private RateConfig cfg() {
        return RateMod.config;
    }

    private List<Box> boxes() {
        List<Box> out = new java.util.ArrayList<>();
        if (cfg().rareAnimation) out.add(animBox); // en dessous : les HUD restent faciles à attraper
        for (PartBox p : List.of(general, mobs, loot)) if (p.visible()) out.add(p);
        if (cfg().dyeHudEnabled) out.add(dyes);
        if (cfg().minionHudEnabled) out.add(minionBox);
        return out;
    }

    private final fr.rate.ui.Ui ui = new fr.rate.ui.Ui();

    private void reset() {
        RateConfig d = RateConfig.defaults();
        cfg().hudX = d.hudX;
        cfg().hudY = d.hudY;
        cfg().hudScale = d.hudScale;
        cfg().hudBackground = d.hudBackground;
        cfg().hudShowRatios = d.hudShowRatios;
        cfg().hudShowDrops = d.hudShowDrops;
        cfg().hudShowProfit = d.hudShowProfit;
        cfg().hudColumns = d.hudColumns;
        cfg().hudParts.clear();
        cfg().hudHidden.clear();
        cfg().hudStyle = d.hudStyle;
        cfg().dyeHudX = d.dyeHudX;
        cfg().dyeHudY = d.dyeHudY;
        cfg().dyeHudScale = d.dyeHudScale;
        cfg().dyeHudEnabled = d.dyeHudEnabled;
        cfg().minionHudX = d.minionHudX;
        cfg().minionHudY = d.minionHudY;
        cfg().minionHudScale = d.minionHudScale;
        cfg().minionHudEnabled = d.minionHudEnabled;
        cfg().animX = d.animX;
        cfg().animY = d.animY;
        cfg().animScale = d.animScale;
        selected = rates;
    }

    private void setScale(float s) {
        selected.setScale(Math.round(Math.max(MIN_SCALE, Math.min(MAX_SCALE, s)) * 10f) / 10f);
        clamp(selected);
    }

    /** Barre d'outils flottante en bas de l'écran. */
    private void toolbar(GuiGraphicsExtractor g) {
        int tw = barW(), th = BAR_H;
        int tx = (width - tw) / 2, ty = height - th - 8;
        ui.area(tx, ty, tw, th, () -> {}); // un clic à côté d'un bouton ne traverse pas la barre
        fr.rate.ui.Ui.round(g, tx, ty, tw, th, 0xF0121620);
        fr.rate.ui.Ui.outline(g, tx, ty, tw, th, fr.rate.ui.Ui.BORDER);

        // les 3 parties du HUD, à afficher ou non une par une
        int col = (tw - 16) / 5;
        String[] keys = {"general", "mobs", "loot"};
        String[] labels = {"Général", "Mobs", "Loot"};
        for (int i = 0; i < 3; i++) {
            RateConfig.HudPart part = cfg().hudPart(keys[i]);
            ui.toggle(tx + 8 + col * i, ty + 6, col - 8, labels[i], part.enabled, () -> {
                part.enabled = !part.enabled;
                refresh();
            });
        }
        ui.toggle(tx + 8 + col * 3, ty + 6, col - 8, "Profit", cfg().hudShowProfit, () -> {
            cfg().hudShowProfit = !cfg().hudShowProfit;
            if (cfg().hudShowProfit) cfg().hudHidden.removeIf(h -> h.endsWith("/g:profit")); // rallumé ici = on veut le revoir
            refresh();
        });
        ui.toggle(tx + 8 + col * 4, ty + 6, col - 8, "Fond", cfg().hudBackground, () -> cfg().hudBackground = !cfg().hudBackground);

        int r2 = ty + 24;
        String[] styles = {"CARDS", "TEXT", "COMPACT", "LIST"};
        int ssel = Math.max(0, java.util.Arrays.asList(styles).indexOf(cfg().hudStyle));
        ui.segmented(tx + 8, r2, 190, new String[]{"Cartes", "Texte", "Compact", "Liste"}, ssel, i -> {
            cfg().hudStyle = styles[i];
            refresh();
        });
        ui.toggle(tx + 206, r2, 60, "Dyes", cfg().dyeHudEnabled, () -> {
            cfg().dyeHudEnabled = !cfg().dyeHudEnabled;
            if (!cfg().dyeHudEnabled && selected == dyes) selected = rates;
        });
        ui.toggle(tx + 272, r2, 74, "Minions", cfg().minionHudEnabled, () -> {
            cfg().minionHudEnabled = !cfg().minionHudEnabled;
            if (!cfg().minionHudEnabled && selected == minionBox) selected = rates;
        });
        int stepX = tx + tw - 8 - 68;
        fr.rate.ui.Ui.right(g, font, selected.name(), stepX - 5, r2 + 4, fr.rate.ui.Ui.ACCENT);
        ui.icon(stepX, r2, "−", () -> setScale(selected.scale() - 0.1f));
        String pct = Math.round(selected.scale() * 100) + "%";
        g.text(font, pct, stepX + 34 - font.width(pct) / 2, r2 + 4, fr.rate.ui.Ui.TEXT, false);
        ui.icon(stepX + 52, r2, "+", () -> setScale(selected.scale() + 0.1f));

        // quelle activité regarder, et les lignes masquées
        int r3 = ty + 43;
        activityPicker(g, tx + 8, r3);
        int n = cfg().hudHidden.size();
        ui.button(tx + tw - 8 - 126, r3, 126, 16, "Lignes masquées (" + n + ")", listOpen, () -> listOpen = !listOpen);

        int r4 = ty + 62;
        ui.button(tx + tw - 116, r4, 50, 16, "Réinit.", false, () -> { reset(); refresh(); });
        ui.button(tx + tw - 58, r4, 50, 16, "Terminé", true, this::onClose);
        int hw = tw - 8 - 124;
        if (hint != null) {
            g.text(font, fr.rate.ui.Ui.ellipsis(font, hint, hw), tx + 8, r4 + 4, 0xFFFF8080, false);
        } else if (lastHidden != null && cfg().hudHidden.contains(lastHidden)) {
            String t = fr.rate.ui.Ui.ellipsis(font, "« " + Stats.hiddenName(lastHidden) + " » masqué", hw - 56);
            g.text(font, t, tx + 8, r4 + 4, fr.rate.ui.Ui.TEXT, false);
            ui.button(tx + 14 + font.width(t), r4, 48, 16, "Annuler", false, () -> restore(lastHidden));
        } else if (selected == animBox) { // réglage propre à l'animation, à la place de l'aide
            ui.toggle(tx + 8, r4, 130, "Son de l'animation", cfg().rareSound, () -> {
                cfg().rareSound = !cfg().rareSound;
                if (cfg().rareSound) RareDropAnimation.playSound(); // petit aperçu en le rallumant
            });
            if (hw > 250) g.text(font, fr.rate.ui.Ui.ellipsis(font, cfg().rareSound ? "roulette et drop" : "coupé", hw - 146), tx + 148, r4 + 4, fr.rate.ui.Ui.FAINT, false);
        } else {
            g.text(font, fr.rate.ui.Ui.ellipsis(font, "Croix : retirer une ligne · glisser : déplacer · molette : taille", hw),
                    tx + 8, r4 + 4, fr.rate.ui.Ui.FAINT, false);
        }
    }

    private static final int BAR_H = 84;

    private int barW() {
        return Math.min(width - 16, 520);
    }

    /** La souris est sur la barre ou la liste : on ne montre pas le survol des lignes dessous. */
    private boolean overUi(double mx, double my) {
        int tw = barW(), tx = (width - tw) / 2;
        if (mx >= tx && mx < tx + tw && my >= height - BAR_H - 8 && my < height - 8) return true;
        return listOpen && mx >= listX && mx < listX + LIST_W && my >= listY && my < listY + listH;
    }

    // ------------------------------------------------------------------ activité montrée

    private static final int SEG_W = 54;
    private static final String[] GROUPS = {"diana", "slayer", "fishing"};

    private static String group(RateConfig.Activity a) {
        return a.group == null || a.group.isEmpty() ? a.id : a.group;
    }

    private List<RateConfig.Activity> inGroup(String g) {
        List<RateConfig.Activity> out = new java.util.ArrayList<>();
        for (RateConfig.Activity a : cfg().activities) if (group(a).equals(g)) out.add(a);
        return out;
    }

    /** Activité jouée le plus récemment parmi celles-ci (la première si aucune n'a d'historique). */
    private static String recent(List<RateConfig.Activity> list) {
        String best = list.isEmpty() ? null : list.get(0).id;
        long at = 0;
        for (RateConfig.Activity a : list) {
            for (fr.rate.core.Session s : RateMod.history.of(a.id)) {
                if (s.start > at) {
                    at = s.start;
                    best = a.id;
                }
            }
        }
        return best;
    }

    private void activityPicker(GuiGraphicsExtractor g, int x, int y) {
        boolean live = RateHud.active();
        if (!live && RateHud.previewActivity == null) RateHud.previewActivity = recent(cfg().activities);
        RateConfig.Activity a = RateHud.previewActivity == null ? null : cfg().activity(RateHud.previewActivity);
        int off = live ? 1 : 0;
        String[] names = live ? new String[]{"En cours", "Diana", "Slayers", "Pêche"} : new String[]{"Diana", "Slayers", "Pêche"};
        int sel = a == null ? 0 : java.util.Arrays.asList(GROUPS).indexOf(group(a)) + off;
        ui.segmented(x, y, names.length * SEG_W, names, sel, i -> {
            RateHud.previewActivity = live && i == 0 ? null : recent(inGroup(GROUPS[i - off]));
            refresh();
        });
        if (a == null) return;
        List<RateConfig.Activity> list = inGroup(group(a));
        if (list.size() < 2) return;
        int px = x + names.length * SEG_W + 6, idx = list.indexOf(a), n = list.size();
        ui.icon(px, y, "<", () -> { RateHud.previewActivity = list.get((idx + n - 1) % n).id; refresh(); });
        String name = fr.rate.ui.Ui.ellipsis(font, a.name, 62);
        g.text(font, name, px + 50 - font.width(name) / 2, y + 4, fr.rate.ui.Ui.TEXT, false);
        ui.icon(px + 84, y, ">", () -> { RateHud.previewActivity = list.get((idx + 1) % n).id; refresh(); });
    }

    // ------------------------------------------------------------------ croix et lignes masquées

    /** Dernière ligne masquée (bouton Annuler) ; explication de la croix survolée. */
    private String lastHidden, hint;
    private boolean listOpen;
    private int listX, listY, listH, listScroll;
    private static final int LIST_W = 230, LIST_ROW = 15, LIST_MAX = 9;

    private void restore(String key) {
        cfg().hudHidden.remove(key);
        refresh();
    }

    /** Une petite croix juste après le texte de chaque ligne des 3 parties : clic = la ligne disparaît du HUD. */
    private void crosses(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        hint = null;
        boolean blocked = dragging || overUi(mouseX, mouseY);
        for (RateHud.Placed p : current) {
            float lineH = RateHud.lineHeight() * p.scale();
            for (RateHud.Piece piece : p.layout().pieces()) {
                for (int i = 0; i < piece.lines().size(); i++) {
                    String key = piece.keys().get(i);
                    if (key == null) continue;
                    int cx = Math.min(p.x() + Math.round((piece.dx() + font.width(piece.lines().get(i))) * p.scale()), width - CROSS_W);
                    int y0 = Math.round(p.y() + piece.dy() * p.scale() + i * lineH) - 1, y1 = Math.round(p.y() + piece.dy() * p.scale() + (i + 1) * lineH) - 1;
                    boolean over = !blocked && mouseX >= cx && mouseX < cx + CROSS_W && mouseY >= y0 && mouseY < y1;
                    if (over) {
                        g.fill(p.x(), y0, p.x() + p.w(), y1, 0x50FF4040);
                        g.fill(cx, y0, cx + CROSS_W, y1, 0xFFD03030);
                    } else {
                        g.fill(cx + 1, y0, cx + CROSS_W, y1, 0xD0121620);
                    }
                    int ix = cx + (CROSS_W - 5) / 2, iy = y0 + (y1 - y0 - 5) / 2, color = over ? 0xFFFFFFFF : 0xFFFF5555;
                    for (int k = 0; k < 5; k++) {
                        g.fill(ix + k, iy + k, ix + k + 1, iy + k + 1, color);
                        g.fill(ix + 4 - k, iy + k, ix + 5 - k, iy + k + 1, color);
                    }
                    if (key.equals("part")) {
                        if (over) hint = "Retirer toute la partie " + partName(p.key());
                        ui.area(cx, y0, CROSS_W, y1 - y0, () -> {
                            cfg().hudPart(p.key()).enabled = false; // se rallume avec l'interrupteur du même nom
                            refresh();
                        });
                    } else {
                        String hidden = Stats.hideKey(piece.activity(), key);
                        if (over) hint = "Retirer « " + Stats.hiddenName(hidden) + " » (" + Stats.hiddenGroup(hidden) + ")";
                        ui.area(cx, y0, CROSS_W, y1 - y0, () -> {
                            cfg().hudHidden.add(hidden);
                            lastHidden = hidden;
                            refresh();
                        });
                    }
                }
            }
        }
    }

    private static final int CROSS_W = 9;

    private static String partName(String key) {
        return switch (key) {
            case "mobs" -> "Mobs";
            case "loot" -> "Loot";
            default -> "Général";
        };
    }

    /** Liste des lignes masquées, au-dessus de la barre : clic sur une ligne = elle revient. */
    private void hiddenList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        List<String> hidden = new java.util.ArrayList<>(cfg().hudHidden);
        java.util.Collections.reverse(hidden); // les dernières masquées d'abord
        int rows = Math.max(1, Math.min(LIST_MAX, hidden.size()));
        listScroll = Math.max(0, Math.min(listScroll, hidden.size() - rows));
        listH = 26 + rows * LIST_ROW + 4;
        listX = (width - barW()) / 2 + barW() - LIST_W;
        listY = height - BAR_H - 8 - 4 - listH;
        ui.area(listX, listY, LIST_W, listH, () -> {});
        fr.rate.ui.Ui.round(g, listX, listY, LIST_W, listH, 0xF8121620);
        fr.rate.ui.Ui.outline(g, listX, listY, LIST_W, listH, fr.rate.ui.Ui.ACCENT);
        g.text(font, "Clique pour remettre", listX + 8, listY + 9, fr.rate.ui.Ui.MUTED, false);
        if (hidden.isEmpty()) {
            g.text(font, "Aucune ligne masquée", listX + 8, listY + 29, fr.rate.ui.Ui.FAINT, false);
            return;
        }
        ui.button(listX + LIST_W - 88, listY + 5, 80, 16, "Tout remettre", false, () -> {
            cfg().hudHidden.clear();
            refresh();
        });
        for (int i = 0; i < rows; i++) {
            String h = hidden.get(i + listScroll);
            int y = listY + 26 + i * LIST_ROW;
            boolean over = mouseX >= listX + 4 && mouseX < listX + LIST_W - 4 && mouseY >= y && mouseY < y + LIST_ROW;
            if (over) fr.rate.ui.Ui.round(g, listX + 4, y, LIST_W - 8, LIST_ROW, fr.rate.ui.Ui.CARD_HOVER);
            String right = over ? "+ remettre" : Stats.hiddenGroup(h);
            fr.rate.ui.Ui.right(g, font, right, listX + LIST_W - 8, y + 4, over ? fr.rate.ui.Ui.ACCENT : fr.rate.ui.Ui.FAINT);
            g.text(font, fr.rate.ui.Ui.ellipsis(font, Stats.hiddenName(h), LIST_W - 24 - font.width(right)), listX + 8, y + 4, fr.rate.ui.Ui.TEXT, false);
            ui.area(listX + 4, y, LIST_W - 8, LIST_ROW, () -> restore(h));
        }
        if (hidden.size() > rows) { // petite barre de défilement
            int bh = rows * LIST_ROW, th = Math.max(8, bh * rows / hidden.size());
            int y = listY + 26 + (bh - th) * listScroll / Math.max(1, hidden.size() - rows);
            g.fill(listX + LIST_W - 3, y, listX + LIST_W - 1, y + th, fr.rate.ui.Ui.BORDER_HOVER);
        }
    }

    // ------------------------------------------------------------------ rendu

    /** Pas de flou : on veut voir le jeu et les HUD des autres mods pour placer les nôtres. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x30000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        refresh();
        ui.begin(g, font, mouseX, mouseY);
        boolean live = !RateMod.tracker.openSessions().isEmpty();
        g.centeredText(font, live && RateHud.previewActivity == null ? "§7Aperçu de ta session en cours" : "§7Aperçu : choisis l'activité en bas",
                width / 2, 8, 0xFFFFFFFF);

        for (Box b : boxes()) {
            b.draw(g);
            boolean over = inside(b, mouseX, mouseY);
            int border = b == selected ? (dragging ? 0xFFFFAA00 : 0xFFFFDD55) : over ? 0xFFFFFFFF : 0x80FFFFFF;
            int x = b.x(), y = b.y(), w = b.w(), h = b.h();
            g.fill(x - 1, y - 1, x + w + 1, y, border);
            g.fill(x - 1, y + h, x + w + 1, y + h + 1, border);
            g.fill(x - 1, y, x, y + h, border);
            g.fill(x + w, y, x + w + 1, y + h, border);
            if (b == selected || over) {
                g.text(font, String.format(Locale.ROOT, "%s · x %d  y %d  ·  %d%%", b.name(), x, y, Math.round(b.scale() * 100)),
                        x, Math.min(y + h + 3, height - BAR_H - 20), 0xFFFFAA00, true);
            }
        }
        crosses(g, mouseX, mouseY);
        toolbar(g);
        if (listOpen) hiddenList(g, mouseX, mouseY);
        ui.end();
    }

    private static boolean inside(Box b, double mx, double my) {
        return mx >= b.x() && mx < b.x() + b.w() && my >= b.y() && my < b.y() + b.h();
    }

    /** Boîte sous la souris (la dernière dessinée est au-dessus). */
    private Box boxAt(double mx, double my) {
        List<Box> list = boxes();
        for (int i = list.size() - 1; i >= 0; i--) if (inside(list.get(i), mx, my)) return list.get(i);
        return null;
    }

    // ------------------------------------------------------------------ souris

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && ui.click(event.x(), event.y())) return true;
        Box b = event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT ? boxAt(event.x(), event.y()) : null;
        if (b != null) {
            selected = b;
            dragging = true;
            grabX = event.x() - b.x();
            grabY = event.y() - b.y();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging) {
            int w = selected.w(), h = selected.h();
            int nx = (int) Math.round(event.x() - grabX);
            int ny = (int) Math.round(event.y() - grabY);
            // Aimantation aux bords et au centre de l'écran.
            if (Math.abs(nx) < SNAP) nx = 0;
            if (Math.abs(ny) < SNAP) ny = 0;
            if (Math.abs(nx + w - width) < SNAP) nx = width - w;
            if (Math.abs(ny + h - height) < SNAP) ny = height - h;
            if (Math.abs(nx + w / 2 - width / 2) < SNAP) nx = width / 2 - w / 2;
            selected.move(nx, ny);
            clamp(selected);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging && event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (overUi(mouseX, mouseY)) {
            if (listOpen) listScroll -= (int) Math.signum(scrollY);
            return true;
        }
        Box b = boxAt(mouseX, mouseY);
        if (b != null) {
            selected = b;
            setScale(b.scale() + (scrollY > 0 ? 0.1f : -0.1f));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void clamp(Box b) {
        int nx = Math.max(0, Math.min(b.x(), width - b.w()));
        int ny = Math.max(0, Math.min(b.y(), height - b.h()));
        b.move(nx, ny);
    }

    // ------------------------------------------------------------------ fermeture

    @Override
    public void onClose() {
        RateHud.previewActivity = null;
        RateMod.saveConfig();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

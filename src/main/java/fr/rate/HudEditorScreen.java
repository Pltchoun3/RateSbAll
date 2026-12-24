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

    /** L'éditeur montre une animation à la fois : celle des drops, ou celle des dyes. */
    private static boolean showDyeAnim;
    private final Box dyeAnimBox = new Box() {
        public int x() { return Math.round(width * cfg().dyeAnimX) - w() / 2; }
        public int y() { return Math.round(height * cfg().dyeAnimY) - Math.round(RareDropAnimation.DYE_UP * scale()); }
        public void move(int x, int y) {
            cfg().dyeAnimX = (x + w() / 2) / (float) Math.max(1, width);
            cfg().dyeAnimY = (y + Math.round(RareDropAnimation.DYE_UP * scale())) / (float) Math.max(1, height);
        }
        public float scale() { return cfg().dyeAnimScale; }
        public void setScale(float s) { cfg().dyeAnimScale = s; }
        public int w() { return Math.round(RareDropAnimation.DYE_W * scale()); }
        public int h() { return Math.round((RareDropAnimation.DYE_UP + RareDropAnimation.DYE_DOWN) * scale()); }
        public void draw(GuiGraphicsExtractor g) {
            RareDropAnimation.drawDyeSample(g, font, width, height, selected == this);
        }
        public String name() { return "Anim. dyes"; }
    };

    /** Ouvre l'éditeur directement sur l'animation des dyes. */
    static HudEditorScreen onDyes(Screen parent) {
        HudEditorScreen s = new HudEditorScreen(parent);
        showDyeAnim = true;
        s.selected = s.dyeAnimBox;
        return s;
    }

    /** Barre d'options affichée dans l'inventaire (portée, tri, nombre d'objets, reset). */
    private final Box optionsBox = new Box() {
        private OptionsBar.Spot spot() { return OptionsBar.spot(font, current, width, height); }
        public int x() { return spot().x(); }
        public int y() { return spot().y(); }
        public void move(int x, int y) { cfg().barX = Math.max(0, x); cfg().barY = Math.max(0, y); }
        public float scale() { return cfg().barScale; }
        public void setScale(float s) {
            OptionsBar.Spot at = spot(); // fixée à sa place actuelle : elle ne saute pas en changeant de taille
            cfg().barX = at.x();
            cfg().barY = at.y();
            cfg().barScale = s;
        }
        public int w() { return spot().w(); }
        public int h() { return spot().h(); }
        public void draw(GuiGraphicsExtractor g) { OptionsBar.draw(g, font, spot(), -9999, -9999, null); }
        public String name() { return "Barre"; }
    };

    private Box selected = rates;
    private final RowDrag row = new RowDrag();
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
        if (showDyeAnim) out.add(dyeAnimBox);
        else if (cfg().rareAnimation || cfg().dyeAnimation) out.add(animBox); // en dessous : les HUD restent faciles à attraper
        for (PartBox p : List.of(general, mobs, loot)) if (p.visible()) out.add(p);
        if (cfg().dyeHudEnabled) out.add(dyes);
        if (cfg().minionHudEnabled) out.add(minionBox);
        if (cfg().hudEnabled) out.add(optionsBox); // au-dessus : petite, elle doit rester facile à attraper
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
        cfg().hudPlaces.clear();
        cfg().hudStyle = d.hudStyle;
        cfg().dyeHudX = d.dyeHudX;
        cfg().dyeHudY = d.dyeHudY;
        cfg().dyeHudScale = d.dyeHudScale;
        cfg().dyeHudEnabled = d.dyeHudEnabled;
        cfg().minionHudX = d.minionHudX;
        cfg().minionHudY = d.minionHudY;
        cfg().minionHudScale = d.minionHudScale;
        cfg().minionHudEnabled = d.minionHudEnabled;
        cfg().barX = d.barX;
        cfg().barY = d.barY;
        cfg().barScale = d.barScale;
        cfg().dyeAnimX = d.dyeAnimX;
        cfg().dyeAnimY = d.dyeAnimY;
        cfg().dyeAnimScale = d.dyeAnimScale;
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
        ui.button(tx + tw - 8 - 126, r3, 126, 16, "Lignes masquées (" + n + ")", lines.open, () -> lines.open = !lines.open);

        int r4 = ty + 62;
        ui.button(tx + tw - 116, r4, 50, 16, "Réinit.", false, () -> { reset(); refresh(); });
        ui.button(tx + tw - 58, r4, 50, 16, "Terminé", true, this::onClose);
        int hw = tw - 8 - 124;
        if (lines.hint != null) {
            g.text(font, fr.rate.ui.Ui.ellipsis(font, lines.hint, hw), tx + 8, r4 + 4, 0xFFFF8080, false);
        } else if (lines.canUndo()) {
            String t = fr.rate.ui.Ui.ellipsis(font, "« " + Stats.hiddenName(lines.last) + " » masqué", hw - 56);
            g.text(font, t, tx + 8, r4 + 4, fr.rate.ui.Ui.TEXT, false);
            ui.button(tx + 14 + font.width(t), r4, 48, 16, "Annuler", false, () -> restore(lines.last));
        } else if (!cfg().hudPlaces.isEmpty() && selected instanceof PartBox) {
            ui.button(tx + 8, r4, 86, 16, "Ordre d'origine", false, () -> { cfg().hudPlaces.clear(); refresh(); });
            g.text(font, fr.rate.ui.Ui.ellipsis(font, "Glisse une ligne où tu veux · titre : la colonne", hw - 94), tx + 100, r4 + 4, fr.rate.ui.Ui.FAINT, false);
        } else if (selected == animBox || selected == dyeAnimBox) { // réglages propres aux animations, à la place de l'aide
            ui.segmented(tx + 8, r4, 120, new String[]{"Drops", "Dyes"}, showDyeAnim ? 1 : 0, i -> {
                showDyeAnim = i == 1;
                selected = showDyeAnim ? dyeAnimBox : animBox;
            });
            ui.toggle(tx + 138, r4, 60, "Son", cfg().rareSound, () -> {
                cfg().rareSound = !cfg().rareSound;
                if (cfg().rareSound) RareDropAnimation.playSound(); // petit aperçu en le rallumant
            });
            if (hw > 290) g.text(font, fr.rate.ui.Ui.ellipsis(font, "glisser · molette : taille", hw - 206), tx + 208, r4 + 4, fr.rate.ui.Ui.FAINT, false);
        } else {
            g.text(font, fr.rate.ui.Ui.ellipsis(font, "Glisse une ligne où tu veux · titre ou bord : toute la colonne · molette : taille", hw),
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
        return lines.overList(mx, my);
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

    private final HudLines lines = new HudLines();

    private void restore(String key) {
        lines.restore(key);
        refresh();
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
        lines.crosses(ui, g, font, current, mouseX, mouseY, dragging || row.moving() || overUi(mouseX, mouseY), width, this::refresh);
        toolbar(g);
        if (lines.open) lines.list(ui, g, font, (width - barW()) / 2 + barW() - HudLines.LIST_W, height - BAR_H - 12, true, mouseX, mouseY, this::refresh);
        row.render(g, font, current, mouseX, mouseY, dragging || overUi(mouseX, mouseY) || !(boxAt(mouseX, mouseY) instanceof PartBox));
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
            if (b instanceof PartBox && row.press(current, event.x(), event.y())) return true;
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
        if (row.held() && event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            if (row.release(current, event.x(), event.y())) refresh();
            return true;
        }
        if (dragging && event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (overUi(mouseX, mouseY)) {
            if (lines.open) lines.scroll(scrollY);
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

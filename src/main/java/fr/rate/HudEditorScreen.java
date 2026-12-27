package fr.rate;

import fr.rate.core.Lang;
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

    private final PartBox general = new PartBox("general", Lang.t("Général"));
    private final PartBox mobs = new PartBox("mobs", "Mobs");
    private final PartBox loot = new PartBox("loot", "Loot");
    private final Box rates = general;
    private List<RateHud.Placed> current = List.of();

    private void refresh() {
        current = RateHud.placed(true, false);
    }
    private final Box dyes = new Box() {
        public int x() { return cfg().hudPart("dyes").x; }
        public int y() { return cfg().hudPart("dyes").y; }
        public void move(int x, int y) { cfg().hudPart("dyes").x = x; cfg().hudPart("dyes").y = y; }
        public float scale() { return cfg().hudPart("dyes").scale; }
        public void setScale(float s) { cfg().hudPart("dyes").scale = s; }
        public int w() { return DyeHud.width(); }
        public int h() { return DyeHud.height(Math.max(1, DyeHud.current().size())); }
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

    /** Commissions, pity, froid… */
    private final Box mineBox = new Box() {
        private final List<MineHud.Line> lines = MineHud.lines(true);
        private RateConfig.HudPart part() { return cfg().hudPart("mine"); }
        public int x() { return part().x; }
        public int y() { return part().y; }
        public void move(int x, int y) { part().x = x; part().y = y; }
        public float scale() { return part().scale; }
        public void setScale(float s) { part().scale = s; }
        public int w() { return Math.round(MineHud.width(font, lines) * scale()); }
        public int h() { return Math.round(MineHud.height(lines) * scale()); }
        public void draw(GuiGraphicsExtractor g) { MineHud.draw(g, font, lines, x(), y(), scale()); }
        public String name() { return Lang.t("Infos minage"); }
    };

    /** Barres de vie des sea creatures. */
    private final Box hpBox = new Box() {
        private RateConfig.HudPart part() { return cfg().hudPart("fishhp"); }
        public int x() { return FishHud.x(part()); }
        public int y() { return part().y; }
        public void move(int x, int y) { part().x = Math.max(0, x); part().y = y; }
        public float scale() { return part().scale; }
        public void setScale(float s) { part().scale = s; }
        public int w() { return Math.round(FishHud.width() * scale()); }
        public int h() { return Math.round(FishHud.height(FishHud.sample()) * scale()); }
        public void draw(GuiGraphicsExtractor g) { FishHud.draw(g, font, FishHud.sample(), x(), y(), scale()); }
        public String name() { return Lang.t("Barres de vie"); }
    };

    /** Aide pendant un boss de slayer. */
    private final Box slayBox = new Box() {
        private final List<MineHud.Line> lines = SlayerHud.lines(true);
        private final String title = SlayerHud.title(true);
        private RateConfig.HudPart part() { return cfg().hudPart("slayerhelp"); }
        public int x() { return SlayerHud.x(part(), MineHud.width(font, lines, title)); }
        public int y() { return part().y; }
        public void move(int x, int y) { part().x = Math.max(0, x); part().y = y; }
        public float scale() { return part().scale; }
        public void setScale(float s) { part().scale = s; }
        public int w() { return Math.round(MineHud.width(font, lines, title) * scale()); }
        public int h() { return Math.round(MineHud.height(lines) * scale()); }
        public void draw(GuiGraphicsExtractor g) { MineHud.draw(g, font, lines, x(), y(), scale(), "slayerhelp", title); }
        public String name() { return Lang.t("Aide slayer"); }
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
        public String name() { return Lang.t("Anim. dyes"); }
    };

    /** Ouvre l'éditeur directement sur l'animation des dyes. */
    static HudEditorScreen onDyes(Screen parent) {
        HudEditorScreen s = new HudEditorScreen(parent, "anim");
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
        public String name() { return Lang.t("Barre"); }
    };

    private Box selected = rates;
    private final RowDrag row = new RowDrag();
    private boolean dragging;
    private double grabX, grabY;

    public HudEditorScreen(Screen parent) {
        this(parent, "all");
    }

    /** @param mode seul HUD montré : diana, slayer, fishing, dyes, minions, anim, bar, ou all */
    public HudEditorScreen(Screen parent, String mode) {
        super(Component.literal("Rate"));
        this.parent = parent;
        this.mode = mode;
        selected = switch (mode) {
            case "dyes" -> dyes;
            case "minions" -> minionBox;
            case "mineinfo" -> mineBox;
            case "fishhp" -> hpBox;
            case "slayerhelp" -> slayBox;
            case "anim" -> showDyeAnim ? dyeAnimBox : animBox;
            case "bar" -> optionsBox;
            default -> rates;
        };
        if (rates() || mode.equals("mineinfo") || mode.equals("fishhp") || mode.equals("slayerhelp")) RateHud.previewActivity = recent(inGroup(group()));
        else if (mode.equals("bar") || mode.equals("all")) RateHud.previewActivity = RateHud.active() ? null : recent(cfg().activities);
    }

    private final String mode;
    /** Lieu où tu étais en ouvrant l'éditeur : on y revient en sortant. */
    private final String zoneBefore = RateMod.config.hudZone;

    /** Nom du lieu dont on règle les places, ou null si elles valent partout. */
    private String zoneName() {
        String z = cfg().hudZone;
        if (z == null || !rates() && !mode.equals("all") && !mode.equals("dyes") && !mode.equals("mineinfo") && !mode.equals("fishhp") && !mode.equals("slayerhelp")) return null;
        RateConfig.Activity a = cfg().activity(z);
        return a == null ? "Slayers" : a.name;
    }

    /** Un des HUD de suivi : Diana, slayers ou pêche. */
    private boolean rates() {
        return java.util.Arrays.asList(GROUPS).contains(mode);
    }

    /** HUD dont le fond se règle ici, ou null. */
    private String look() {
        return rates() || mode.equals("dyes") || mode.equals("minions") || mode.equals("mineinfo") || mode.equals("slayerhelp") ? mode : null;
    }

    /** Lieux entre lesquels on peut choisir ici. */
    private String group() {
        return mode.equals("mineinfo") ? "mining" : mode.equals("fishhp") ? "fishing" : mode.equals("slayerhelp") ? "slayer" : mode;
    }

    private RateConfig cfg() {
        return RateMod.config;
    }

    private List<Box> boxes() {
        List<Box> out = new java.util.ArrayList<>();
        boolean all = mode.equals("all");
        if (all || mode.equals("anim")) { // en dessous : les HUD restent faciles à attraper
            if (showDyeAnim) out.add(dyeAnimBox);
            else if (mode.equals("anim") || cfg().rareAnimation || cfg().dyeAnimation) out.add(animBox);
        }
        if (all || rates()) for (PartBox p : List.of(general, mobs, loot)) if (p.visible()) out.add(p);
        if (mode.equals("dyes") || all && cfg().dyeHudEnabled) out.add(dyes);
        if (mode.equals("minions") || all && cfg().minionHudEnabled) out.add(minionBox);
        if (mode.equals("mineinfo") || all && cfg().mineHudEnabled) out.add(mineBox);
        if (mode.equals("fishhp") || all && !"OFF".equals(cfg().fishHp)) out.add(hpBox);
        if (mode.equals("slayerhelp") || all && cfg().slayerHelp && SlayerHud.on("hud")) out.add(slayBox);
        if (mode.equals("bar") || all && cfg().hudEnabled) out.add(optionsBox); // au-dessus : petite, elle doit rester facile à attraper
        return out;
    }

    private final fr.rate.ui.Ui ui = new fr.rate.ui.Ui();

    /** Remet à zéro le HUD affiché seulement (tous avec « Tout voir »). */
    private void reset() {
        RateConfig d = RateConfig.defaults();
        boolean all = mode.equals("all");
        if (all || rates()) {
            cfg().hudX = d.hudX;
            cfg().hudY = d.hudY;
            cfg().hudScale = d.hudScale;
            cfg().hudShowRatios = d.hudShowRatios;
            cfg().hudShowDrops = d.hudShowDrops;
            cfg().hudShowProfit = d.hudShowProfit;
            cfg().hudColumns = d.hudColumns;
            if (all) {
                cfg().hudParts.clear();
                cfg().hudZones.clear();
                cfg().hudLast.clear();
            } else {
                cfg().resetHudZone(d);
            }
            cfg().hudHidden.removeIf(k -> all || k.startsWith(mode + "/"));
            cfg().hudPlaces.keySet().removeIf(k -> all || k.startsWith(mode + "/"));
            cfg().hudStyle = d.hudStyle;
        }
        if (all || mode.equals("dyes")) {
            cfg().hudPart("dyes").x = d.dyeHudX;
            cfg().hudPart("dyes").y = d.dyeHudY;
            cfg().hudPart("dyes").scale = d.dyeHudScale;
            cfg().dyeHudEnabled = d.dyeHudEnabled;
        }
        if (all || mode.equals("fishhp")) {
            cfg().hudPart("fishhp").x = -1;
            cfg().hudPart("fishhp").y = 24;
            cfg().hudPart("fishhp").scale = 1;
        }
        if (all || mode.equals("slayerhelp")) {
            cfg().hudPart("slayerhelp").x = -1;
            cfg().hudPart("slayerhelp").y = 40;
            cfg().hudPart("slayerhelp").scale = 1;
        }
        if (all || mode.equals("mineinfo")) {
            cfg().hudPart("mine").x = 4;
            cfg().hudPart("mine").y = 150;
            cfg().hudPart("mine").scale = 1;
        }
        if (all || mode.equals("minions")) {
            cfg().minionHudX = d.minionHudX;
            cfg().minionHudY = d.minionHudY;
            cfg().minionHudScale = d.minionHudScale;
            cfg().minionHudEnabled = d.minionHudEnabled;
        }
        if (all || mode.equals("bar")) {
            cfg().barX = d.barX;
            cfg().barY = d.barY;
            cfg().barScale = d.barScale;
        }
        if (all || mode.equals("anim")) {
            cfg().dyeAnimX = d.dyeAnimX;
            cfg().dyeAnimY = d.dyeAnimY;
            cfg().dyeAnimScale = d.dyeAnimScale;
            cfg().animX = d.animX;
            cfg().animY = d.animY;
            cfg().animScale = d.animScale;
        }
        if (all) {
            cfg().hudBackground = d.hudBackground;
            cfg().hudLooks.clear();
        } else if (look() != null) {
            cfg().hudLooks.remove(look());
        }
    }

    private void setScale(float s) {
        selected.setScale(Math.round(Math.max(MIN_SCALE, Math.min(MAX_SCALE, s)) * 10f) / 10f);
        clamp(selected);
    }

    /** Barre d'outils flottante en bas de l'écran. */
    private void toolbar(GuiGraphicsExtractor g) {
        int tw = barW(), th = BAR_H;
        int tx = (width - tw) / 2, ty = barY();
        ui.area(tx, ty, tw, th, () -> {}); // un clic à côté d'un bouton ne traverse pas la barre
        fr.rate.ui.Ui.round(g, tx, ty, tw, th, 0xF0121620);
        fr.rate.ui.Ui.outline(g, tx, ty, tw, th, fr.rate.ui.Ui.BORDER);

        boolean all = mode.equals("all"), tracker = all || rates();
        int r1 = ty + 6, r2 = ty + 24, r3 = ty + 43, r4 = ty + 62;

        // ---- ligne 1 : quoi afficher
        if (tracker) {
            int col = (tw - 16) / 4;
            String[] keys = {"general", "mobs", "loot"};
            String[] labels = {Lang.t("Général"), "Mobs", "Loot"};
            for (int i = 0; i < 3; i++) {
                RateConfig.HudPart part = cfg().hudPart(keys[i]);
                ui.toggle(tx + 8 + col * i, r1, col - 8, labels[i], part.enabled, () -> {
                    part.enabled = !part.enabled;
                    refresh();
                });
            }
            ui.toggle(tx + 8 + col * 3, r1, col - 8, "Profit", cfg().hudShowProfit, () -> {
                cfg().hudShowProfit = !cfg().hudShowProfit;
                if (cfg().hudShowProfit) cfg().hudHidden.removeIf(h -> h.endsWith("/g:profit")); // rallumé ici = on veut le revoir
                refresh();
            });
        } else if (mode.equals("dyes")) {
            ui.toggle(tx + 8, r1, 130, Lang.t("Afficher ce HUD"), cfg().dyeHudEnabled, () -> cfg().dyeHudEnabled = !cfg().dyeHudEnabled);
        } else if (mode.equals("minions")) {
            ui.toggle(tx + 8, r1, 130, Lang.t("Afficher ce HUD"), cfg().minionHudEnabled, () -> cfg().minionHudEnabled = !cfg().minionHudEnabled);
        } else if (mode.equals("mineinfo")) {
            ui.toggle(tx + 8, r1, 130, Lang.t("Afficher ce HUD"), cfg().mineHudEnabled, () -> cfg().mineHudEnabled = !cfg().mineHudEnabled);
        } else if (mode.equals("slayerhelp")) {
            ui.toggle(tx + 8, r1, 130, Lang.t("Afficher ce HUD"), SlayerHud.on("hud"), () -> {
                if (!cfg().slayerOff.remove("hud")) cfg().slayerOff.add("hud");
            });
        } else if (mode.equals("fishhp")) {
            ui.toggle(tx + 8, r1, 130, Lang.t("Afficher ce HUD"), !"OFF".equals(cfg().fishHp), () -> cfg().fishHp = "OFF".equals(cfg().fishHp) ? "LEGENDARY" : "OFF");
        } else if (mode.equals("anim")) {
            ui.toggle(tx + 8, r1, 130, Lang.t("Drops rares"), cfg().rareAnimation, () -> cfg().rareAnimation = !cfg().rareAnimation);
            ui.toggle(tx + 150, r1, 90, "Dyes", cfg().dyeAnimation, () -> cfg().dyeAnimation = !cfg().dyeAnimation);
            ui.toggle(tx + 252, r1, 70, Lang.t("Son"), cfg().rareSound, () -> {
                cfg().rareSound = !cfg().rareSound;
                if (cfg().rareSound) RareDropAnimation.playSound(); // petit aperçu en le rallumant
            });
        }

        // ---- ligne 2 : style et taille de ce qui est sélectionné
        if (tracker) {
            String[] styles = {"CARDS", "TEXT", "COMPACT", "LIST"};
            int ssel = Math.max(0, java.util.Arrays.asList(styles).indexOf(cfg().hudStyle));
            ui.segmented(tx + 8, r2, 212, new String[]{Lang.t("Cartes"), Lang.t("Texte"), "Compact", Lang.t("Liste")}, ssel, i -> {
                cfg().hudStyle = styles[i];
                refresh();
            });
            if (rates() && inGroup(mode).size() > 1 && !mode.equals("slayer") && tw > 450) copyButton(tx + 236, r2);
        } else if (mode.equals("mineinfo") || mode.equals("fishhp")) {
            copyButton(tx + 236, r2);
        } else if (mode.equals("anim")) {
            ui.segmented(tx + 8, r2, 120, new String[]{"Drops", "Dyes"}, showDyeAnim ? 1 : 0, i -> {
                showDyeAnim = i == 1;
                selected = showDyeAnim ? dyeAnimBox : animBox;
            });
        }
        step(g, tx + tw - 8, r2, Lang.t("Taille"), Math.round(selected.scale() * 100) + "%", () -> setScale(selected.scale() - 0.1f), () -> setScale(selected.scale() + 0.1f));

        // ---- ligne 3 : fond de ce HUD, lieu ou boss montré, lignes masquées
        String look = look();
        if (look != null) {
            boolean on = cfg().hudBackground(look) && !(rates() && "TEXT".equals(cfg().hudStyle) && cfg().hudLook(look).background == null);
            ui.toggle(tx + 8, r3, 92, Lang.t("Fond"), on, () -> cfg().hudLook(look).background = !on);
            if (on) {
                int now = cfg().hudOpacity(look, !rates() || "CARDS".equals(cfg().hudStyle) ? 78 : "LIST".equals(cfg().hudStyle) ? 47 : 69);
                step(g, tx + 228, r3, Lang.t("Opacité"), now + "%", () -> cfg().hudLook(look).opacity = Math.max(10, (now - 1) / 10 * 10),
                        () -> cfg().hudLook(look).opacity = Math.min(100, (now + 10) / 10 * 10));
            }
        }
        if (all) {
            ui.toggle(tx + 8, r3, 60, "Dyes", cfg().dyeHudEnabled, () -> {
                cfg().dyeHudEnabled = !cfg().dyeHudEnabled;
                if (!cfg().dyeHudEnabled && selected == dyes) selected = rates;
            });
            ui.toggle(tx + 78, r3, 80, "Minions", cfg().minionHudEnabled, () -> {
                cfg().minionHudEnabled = !cfg().minionHudEnabled;
                if (!cfg().minionHudEnabled && selected == minionBox) selected = rates;
            });
        }
        if (tracker) {
            if (rates()) activityPicker(g, tx + 236, r3, tx + tw - 8 - 126 - 6);
            int n = cfg().hudHidden.size();
            ui.button(tx + tw - 8 - 126, r3, 126, 16, Lang.t("Lignes masquées (") + n + ")", lines.open, () -> lines.open = !lines.open);
        }

        if (mode.equals("mineinfo") || mode.equals("fishhp")) activityPicker(g, tx + 236, r3, tx + tw - 8);

        // ---- ligne 4 : aide, et sortie
        ui.button(tx + tw - 116, r4, 50, 16, Lang.t("Réinit."), false, () -> { reset(); refresh(); });
        ui.button(tx + tw - 58, r4, 50, 16, Lang.t("Terminé"), true, this::onClose);
        int hw = tw - 8 - 124;
        if (lines.hint != null) {
            g.text(font, fr.rate.ui.Ui.ellipsis(font, lines.hint, hw), tx + 8, r4 + 4, 0xFFFF8080, false);
        } else if (lines.canUndo()) {
            String t = fr.rate.ui.Ui.ellipsis(font, "« " + Stats.hiddenName(lines.last) + Lang.t(" » masqué"), hw - 56);
            g.text(font, t, tx + 8, r4 + 4, fr.rate.ui.Ui.TEXT, false);
            ui.button(tx + 14 + font.width(t), r4, 48, 16, Lang.t("Annuler"), false, () -> restore(lines.last));
        } else if (tracker && !cfg().hudPlaces.isEmpty()) {
            ui.button(tx + 8, r4, 90, 16, Lang.t("Ordre d'origine"), false, () -> {
                cfg().hudPlaces.keySet().removeIf(k -> all || k.startsWith(mode + "/"));
                refresh();
            });
            g.text(font, fr.rate.ui.Ui.ellipsis(font, Lang.t("Glisse une ligne où tu veux · titre : la colonne"), hw - 98), tx + 104, r4 + 4, fr.rate.ui.Ui.FAINT, false);
        } else {
            g.text(font, fr.rate.ui.Ui.ellipsis(font, tracker ? Lang.t("Glisse une ligne où tu veux · titre ou bord : toute la colonne · molette : taille")
                    : Lang.t("Glisse pour déplacer · molette : taille"), hw), tx + 8, r4 + 4, fr.rate.ui.Ui.FAINT, false);
        }
    }

    /** « Taille − 100% + », calé à droite. */
    private void step(GuiGraphicsExtractor g, int right, int y, String label, String value, Runnable less, Runnable more) {
        int x = right - 68;
        fr.rate.ui.Ui.right(g, font, label, x - 5, y + 4, fr.rate.ui.Ui.MUTED);
        ui.icon(x, y, "−", less);
        g.text(font, value, x + 34 - font.width(value) / 2, y + 4, fr.rate.ui.Ui.TEXT, false);
        ui.icon(x + 52, y, "+", more);
    }

    private long copiedUntil;

    private void copyButton(int x, int y) {
        boolean done = System.currentTimeMillis() < copiedUntil;
        ui.button(x, y, 130, 16, done ? Lang.t("Copié partout") : Lang.t("Copier aux autres lieux"), done, () -> {
            cfg().copyHudToGroup(group());
            copiedUntil = System.currentTimeMillis() + 2000;
        });
    }

    private boolean barTop;

    /** En bas de l'écran, ou en haut si elle cacherait le HUD choisi (pas pendant qu'on le déplace). */
    private int barY() {
        if (!rates() && !mode.equals("all") && !dragging) {
            int tx = (width - barW()) / 2;
            barTop = selected.y() + selected.h() > height - BAR_H - 8 && selected.x() < tx + barW() && selected.x() + selected.w() > tx
                    && selected.y() > BAR_H + 24;
        }
        return barTop ? 20 : height - BAR_H - 8;
    }

    private static final int BAR_H = 84;

    private int barW() {
        return Math.min(width - 16, 520);
    }

    /** La souris est sur la barre ou la liste : on ne montre pas le survol des lignes dessous. */
    private boolean overUi(double mx, double my) {
        int tw = barW(), tx = (width - tw) / 2;
        if (mx >= tx && mx < tx + tw && my >= barY() && my < barY() + BAR_H) return true;
        return lines.overList(mx, my);
    }

    // ------------------------------------------------------------------ activité montrée

    private static final String[] GROUPS = {"diana", "slayer", "fishing", "mining"};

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

    /** « < Hub > » : lieu de pêche ou slayer montré dans l'aperçu. */
    private void activityPicker(GuiGraphicsExtractor g, int x, int y, int right) {
        List<RateConfig.Activity> list = inGroup(group());
        RateConfig.Activity a = cfg().activity(RateHud.previewActivity);
        if (list.size() < 2 || a == null || right - x < 60) return;
        int idx = list.indexOf(a), n = list.size(), w = Math.min(right - x, 120);
        ui.icon(x, y, "<", () -> { RateHud.previewActivity = list.get((idx + n - 1) % n).id; refresh(); });
        String name = fr.rate.ui.Ui.ellipsis(font, a.name, w - 36);
        g.text(font, name, x + w / 2 - font.width(name) / 2, y + 4, fr.rate.ui.Ui.TEXT, false);
        ui.icon(x + w - 16, y, ">", () -> { RateHud.previewActivity = list.get((idx + 1) % n).id; refresh(); });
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
        String zone = zoneName();
        g.centeredText(font, zone == null ? Lang.t("§7Seul le HUD choisi est affiché · Échap pour revenir")
                : Lang.t("§7Places enregistrées pour :") + " §6" + zone + Lang.t(" §7· Échap pour revenir"), width / 2, 8, 0xFFFFFFFF);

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
                        x, Math.min(y + h + 3, barTop ? height - 10 : height - BAR_H - 20), 0xFFFFAA00, true);
            }
        }
        if (rates() || mode.equals("all")) lines.crosses(ui, g, font, current, mouseX, mouseY, dragging || row.moving() || overUi(mouseX, mouseY), width, this::refresh);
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
        cfg().hudZone = zoneBefore;
        RateMod.saveConfig();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

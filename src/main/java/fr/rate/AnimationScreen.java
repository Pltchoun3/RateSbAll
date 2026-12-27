package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.OtherMods;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;

/** Animations des drops rares : activée ou non par activité, seuil de valeur, drops RNGesus. */
public class AnimationScreen extends BaseScreen {
    private static final double[] VALUES = {0, 100_000, 500_000, 1_000_000, 5_000_000, 10_000_000};
    private static final String[] LABELS = {"Off", "100k", "500k", "1M", "5M", "10M"};

    private static final int[] SPINS = {3000, 5000, 8000}, DYE_MS = {10_000, 15_000, 25_000};

    /** Une version précédente de Rate coupait déjà des animations : elles restent coupées. */
    private final boolean mutedBefore = RateMod.dir != null && OtherMods.enabled(null, RateMod.dir.getParent());

    public AnimationScreen(Screen parent) {
        super("Rate", parent);
    }

    /** Ferme tous les menus : l'animation se joue dans le jeu, pas derrière un écran. */
    private void backToGame() {
        RateMod.saveConfig();
        minecraft.gui.setScreen(null);
    }

    @Override
    protected String heading() {
        return Lang.t("§7· animations des drops rares");
    }

    private static RateConfig cfg() {
        return RateMod.config;
    }

    /** Règle modifiable (créée à partir des valeurs par défaut au premier changement). */
    private static RateConfig.AnimRule rule(RateConfig.Activity a) {
        RateConfig.AnimRule r = cfg().animations.computeIfAbsent(a.id, k -> cfg().animRule(a));
        if (fr.rate.core.Mining.is(a)) for (RateConfig.Activity o : cfg().activities) if (fr.rate.core.Mining.is(o)) cfg().animations.put(o.id, r);
        if ("fishing".equals(a.group)) { // la même règle (même objet) pour tous les lieux de pêche
            for (RateConfig.Activity o : cfg().activities) if ("fishing".equals(o.group)) cfg().animations.put(o.id, r);
        }
        return r;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        ui.button(x, y, 52, 16, Lang.t("◀ Retour"), false, this::onClose);
        int gx = x + 62;
        ui.toggle(gx, y + 1, 150, "Animations", cfg().rareAnimation, () -> cfg().rareAnimation = !cfg().rareAnimation);
        ui.toggle(gx + 166, y + 1, 90, Lang.t("Son"), cfg().rareSound, () -> cfg().rareSound = !cfg().rareSound);
        ui.button(x + w - 70, y, 70, 16, Lang.t("Tester"), false, () -> {
            Session fake = new Session();
            fake.activity = "diana";
            fake.counters.put("mobs", 11219L);
            fake.drops.put("Chimera I", 25L);
            RateMod.pendingAnimation = new fr.rate.core.DropEvent("diana", "Chimera I", 1, 309, "RNGESUS INCARNATE! CRAZY RARE DROP!", fake);
            backToGame();
        });

        // roulette des slayers : activée ou non, durée, test
        int r2 = y + 22;
        ui.toggle(gx, r2 + 1, 150, "Roulette (slayers)", cfg().slayerRoulette, () -> cfg().slayerRoulette = !cfg().slayerRoulette);
        int dsel = 0;
        for (int i = 0; i < SPINS.length; i++) if (Math.abs(SPINS[i] - cfg().rouletteMs) < 500) dsel = i;
        ui.segmented(gx + 166, r2, 210, new String[]{Lang.t("Courte 3 s"), Lang.t("Normale 5 s"), Lang.t("Longue 8 s")}, dsel, i -> cfg().rouletteMs = SPINS[i]);
        ui.button(x + w - 110, r2, 110, 16, Lang.t("Tester la roulette"), false, () -> {
            RateMod.pendingTest = () -> RareDropAnimation.test(null);
            backToGame();
        });

        // dyes : animation à part (jamais la roulette)
        int rd = y + 44;
        ui.toggle(gx, rd + 1, 150, "Dyes", cfg().dyeAnimation, () -> cfg().dyeAnimation = !cfg().dyeAnimation);
        int lsel = 0;
        for (int i = 0; i < DYE_MS.length; i++) if (Math.abs(DYE_MS[i] - cfg().dyeAnimMs) < 500) lsel = i;
        ui.segmented(gx + 166, rd, 170, new String[]{"10 s", "15 s", "25 s"}, lsel, i -> cfg().dyeAnimMs = DYE_MS[i]);
        ui.button(x + w - 170, rd, 56, 16, Lang.t("Placer"), false, () -> minecraft.gui.setScreen(HudEditorScreen.onDyes(this)));
        ui.button(x + w - 110, rd, 110, 16, Lang.t("Tester une dye"), false, () -> {
            RateMod.pendingTest = () -> RareDropAnimation.testDye(null);
            backToGame();
        });

        // animations de drop des autres mods : gardées, sauf si l'utilisateur les coupe (effet au prochain lancement)
        boolean mute = cfg().muteOtherMods != null ? cfg().muteOtherMods : mutedBefore;
        int r3 = y + 66, ox = gx, ow = (x + w - gx) / OtherMods.ALL.size();
        g.text(font, Lang.t("Animations des autres mods §8(changement au prochain lancement du jeu)"), gx, r3, Ui.MUTED, false);
        for (OtherMods.Mod m : OtherMods.ALL) {
            boolean kept = !mute || cfg().keepAnimations.contains(m.id());
            ui.toggle(ox, r3 + 12, ow - 10, m.name(), kept, () -> {
                if (!mute) { // première coupure : seulement ce mod-là
                    for (OtherMods.Mod o : OtherMods.ALL) cfg().keepAnimations.add(o.id());
                }
                cfg().muteOtherMods = true;
                if (!cfg().keepAnimations.remove(m.id())) cfg().keepAnimations.add(m.id());
            });
            ox += ow;
        }

        // en-tête du tableau
        int ty = y + 98;
        int cName = x + 10, cOn = x + w * 24 / 100, cVal = x + w * 38 / 100, cRng = x + w - 150;
        Ui.card(g, x, ty, w, h - (ty - y));
        g.text(font, Lang.t("Activité"), cName, ty + 7, Ui.FAINT, false);
        g.text(font, "Animation", cOn, ty + 7, Ui.FAINT, false);
        g.text(font, Lang.t("Si le drop vaut au moins"), cVal, ty + 7, Ui.FAINT, false);
        g.text(font, Lang.t("Drops RNGesus"), cRng, ty + 7, Ui.FAINT, false);
        g.fill(x + 6, ty + 18, x + w - 6, ty + 19, Ui.BORDER);

        // une seule ligne pour toute la pêche (elle règle tous les lieux d'un coup)
        List<RateConfig.Activity> acts = new ArrayList<>();
        boolean fishingAdded = false, miningAdded = false;
        for (RateConfig.Activity o : cfg().activities) {
            if (fr.rate.core.Mining.is(o)) {
                if (miningAdded) continue;
                miningAdded = true;
            }
            if ("fishing".equals(o.group)) {
                if (fishingAdded) continue;
                fishingAdded = true;
            }
            acts.add(o);
        }
        int ry = ty + 24, rowH = Math.max(18, Math.min(26, (h - (ry - y) - 24) / Math.max(1, acts.size())));
        String lastGroup = null;
        for (RateConfig.Activity a : acts) {
            RateConfig.AnimRule r = cfg().animRule(a);
            String label = "slayer".equals(a.group) ? "Slayer · " + a.name : "fishing".equals(a.group) ? Lang.t("Fishing (tous les lieux)") : fr.rate.core.Mining.is(a) ? Lang.t("Minage (tous les lieux)") : a.name;
            boolean off = !r.enabled || !cfg().rareAnimation;
            if (a.group != null && !a.group.equals(lastGroup) && lastGroup == null && ry > ty + 24) {
                g.fill(x + 6, ry - 4, x + w - 6, ry - 3, 0x30FFFFFF);
            }
            lastGroup = a.group;
            g.text(font, label, cName, ry + 4, off ? Ui.MUTED : Ui.TEXT, false);
            ui.toggle(cOn, ry + 1, 60, "", r.enabled, () -> rule(a).enabled = !rule(a).enabled);
            int sel = 0;
            for (int i = 0; i < VALUES.length; i++) if (Math.abs(VALUES[i] - r.minValue) < 1) sel = i;
            int segW = Math.min(cRng - cVal - 16, 270);
            ui.segmented(cVal, ry, segW, LABELS, sel, i -> rule(a).minValue = VALUES[i]);
            ui.toggle(cRng, ry + 1, 140, "Pray to RNGesus", r.rngesus, () -> rule(a).rngesus = !rule(a).rngesus);
            ry += rowH;
        }
        if (ry < y + h - 12) g.text(font, Ui.ellipsis(font, Lang.t("Animation si le drop vaut au moins la valeur choisie, ou s'il est annoncé PRAY TO RNGESUS / RNGESUS INCARNATE."), w - 20),
                x + 10, y + h - 12, Ui.FAINT, false);
    }
}

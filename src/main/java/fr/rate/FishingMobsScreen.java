package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.FishingData;
import fr.rate.core.Party;
import fr.rate.core.RateConfig;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.Set;

/** Pêche : contour du lootshare autour des mobs, et sea creatures rendues invisibles. */
public class FishingMobsScreen extends FishingMessagesScreen {
    private static final String[] OUTLINE = {"OFF", "COMMON", "EPIC", "LEGENDARY"}, WHEN = {"NEVER", "PARTY", "ALWAYS"};

    public FishingMobsScreen(Screen parent) {
        super(parent);
    }

    @Override
    protected String category() {
        return fr.rate.core.Rivals.FISHING;
    }

    @Override
    protected String heading() {
        return Lang.t("§7· pêche : mobs à l'écran");
    }

    @Override
    protected Set<String> hidden() {
        return RateMod.config.hiddenMobs;
    }

    @Override
    protected String help() {
        return Lang.t("Allumé = visible, éteint = invisible (toujours frappable)");
    }

    @Override
    protected int options(GuiGraphicsExtractor g, int x, int y, int w) {
        RateConfig cfg = RateMod.config;
        g.text(font, Lang.t("Contour lootshare"), x, y + 4, Ui.TEXT, false);
        ui.segmented(x + 110, y, 270, new String[]{Lang.t("Éteint"), Lang.t("Tous"), Lang.t("Épique+"), Lang.t("Légendaire+")}, index(OUTLINE, cfg.shareOutline), i -> cfg.shareOutline = OUTLINE[i]);
        g.text(font, Ui.ellipsis(font, Lang.t("§cpas encore §8· §aassuré"), w - 390), x + 390, y + 4, Ui.MUTED, false);
        g.text(font, Lang.t("Compteur de joueurs"), x, y + 23, Ui.TEXT, false);
        ui.segmented(x + 110, y + 19, 270, new String[]{Lang.t("Éteint"), Lang.t("Tous"), Lang.t("Épique+"), Lang.t("Légendaire+")}, index(OUTLINE, cfg.shareCount), i -> cfg.shareCount = OUTLINE[i]);
        g.text(font, Ui.ellipsis(font, Lang.t("§e3§7/5 LS §8= 3 ont tapé, 5 à portée"), w - 390), x + 390, y + 23, Ui.MUTED, false);
        y += 19;
        g.text(font, Lang.t("Cacher les mobs"), x, y + 23, Ui.TEXT, false);
        ui.segmented(x + 110, y + 19, 180, new String[]{Lang.t("Jamais"), Lang.t("En party"), Lang.t("Toujours")}, index(WHEN, cfg.hideMobsWhen), i -> cfg.hideMobsWhen = WHEN[i]);
        ui.toggle(x + 300, y + 20, 130, Lang.t("Garder les miens"), cfg.keepOwnMobs, () -> cfg.keepOwnMobs = !cfg.keepOwnMobs);
        if ("PARTY".equals(cfg.hideMobsWhen)) g.text(font, Ui.ellipsis(font, Party.in() ? Lang.t("§aen party") : Lang.t("§8pas en party"), w - 442), x + 442, y + 23, Ui.MUTED, false);
        y += 38;
        String[] min = {"OFF", "EPIC", "LEGENDARY", "MYTHIC"}, names = {Lang.t("Éteint"), Lang.t("Épique+"), Lang.t("Légendaire+"), Lang.t("Mythique")};
        g.text(font, Lang.t("Alerte de la party"), x, y + 4, Ui.TEXT, false);
        ui.segmented(x + 110, y, 270, names, index(min, cfg.fishAlert), i -> cfg.fishAlert = min[i]);
        ui.toggle(x + 390, y + 1, 110, Lang.t("Les miens aussi"), cfg.fishAlertOwn, () -> cfg.fishAlertOwn = !cfg.fishAlertOwn);
        y += 19;
        g.text(font, Lang.t("Barres de vie"), x, y + 4, Ui.TEXT, false);
        ui.segmented(x + 110, y, 270, names, index(min, cfg.fishHp), i -> cfg.fishHp = min[i]);
        ui.button(x + 390, y, 90, 16, Lang.t("Placer le HUD"), false, () -> minecraft.gui.setScreen(new HudEditorScreen(this, "fishhp")));
        y += 19;
        ui.toggle(x, y + 1, 380, Lang.t("Prévenir si l'aura de ma Blaze armor ne donne plus de lootshare"), cfg.shareLost, () -> cfg.shareLost = !cfg.shareLost);
        ui.toggle(x + 390, y + 1, Math.min(190, w - 390), Lang.t("Mobs shuriken en bleu ciel"), cfg.shurikenTint, () -> cfg.shurikenTint = !cfg.shurikenTint);
        return 116;
    }

    private static int index(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i;
        return 0;
    }
}

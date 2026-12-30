package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** Réglages de l'aide des slayers : ce qui vaut pour tous, puis boss par boss. */
public final class SlayerHelpScreen extends BaseScreen {
    public SlayerHelpScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String heading() {
        return Lang.t("§7· aide des slayers");
    }

    @Override
    protected String category() {
        return fr.rate.core.Rivals.SLAYER;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        RateConfig c = RateMod.config;
        ui.button(x, y, 52, 16, "◀ Menu", false, this::onClose);
        ui.button(x + 58, y, 110, 16, Lang.t("Placer le HUD"), false, () -> minecraft.gui.setScreen(new HudEditorScreen(this, "slayerhelp")));
        ui.toggle(x + 180, y + 1, 130, Lang.t("Aide allumée"), c.slayerHelp, () -> c.slayerHelp = !c.slayerHelp);
        ui.toggle(x + 330, y + 1, Math.min(230, w - 330), Lang.t("Cacher les autres mobs"), c.slayerHide, () -> c.slayerHide = !c.slayerHide);
        int gap = 8, cw = (w - gap * 2) / 3, top = y + 24, ch = h - 24, a = x + 8, tw = cw - 16;
        for (int i = 0; i < 3; i++) Ui.card(g, x + i * (cw + gap), top, cw, ch);
        int step = Math.max(13, Math.min(18, (ch - 20) / 16));

        int r = part(g, a, top + 6, tw, step, "HUD", new String[][]{{"hud", Lang.t("Afficher ce HUD")}, {"hud:progress", Lang.t("Progression de la quête")}, {"hud:steps", Lang.t("Toutes les étapes du boss")}, {"hud:time", Lang.t("Temps et record")}, {"hud:clock", Lang.t("Temps avant qu'il parte")}});
        r = part(g, a, r, tw, step, Lang.t("Alertes à l'écran"), new String[][]{{"alert", Lang.t("Afficher les alertes")}, {"alert:sound", Lang.t("Son")}, {"soon", Lang.t("Boss bientôt (90 %)")}, {Lang.t("boss"), Lang.t("Boss apparu")}, {"mini", "Mini-boss"}});
        part(g, a, r, tw, step, Lang.t("Repères"), new String[][]{{"mark:boss", Lang.t("Entourer mon boss")}, {"mark:mini", Lang.t("Entourer les mini-boss")}, {"msg:time", Lang.t("Temps du boss dans le chat")}});

        int b = a + cw + gap;
        r = part(g, b, top + 6, tw, step, "Inferno", new String[][]{{"inferno:shield", Lang.t("Bouclier et bonne dague")}, {"inferno:pillar", Lang.t("Pilier de feu")}, {"inferno:mark", Lang.t("Repère sur le pilier")}, {"inferno:pits", Lang.t("Feu au sol (dernier tiers)")}});
        r = part(g, b, r, tw, step, "Sven", new String[][]{{"sven:soul", Lang.t("V : loup possédé, vulnérable")}, {"sven:frenzy", "V : Bloodfrenzy"}, {"sven:pups", Lang.t("Appel des loups")}});
        r = part(g, b, r, tw, step, "Revenant", new String[][]{{"rev:boom", "V : BOOM"}, {"rev:rage", Lang.t("III et IV : enragé")}});
        part(g, b, r, tw, step, Lang.t("Lignes depuis le viseur"), new String[][]{{"line", Lang.t("Allumées (pilier, loup, œufs…)")}, {"line:boss", Lang.t("Vers mon boss")}, {"line:mini", Lang.t("Vers les mini-boss")}});

        int d = b + cw + gap;
        r = part(g, d, top + 6, tw, step, "Voidgloom", new String[][]{{"void:hits", Lang.t("Bouclier (coups)")}, {"void:laser", "Laser"}, {"void:glyph", "Yang Glyph"}, {"void:heads", "Nukekubi"}});
        r = part(g, d, r, tw, step, "Tarantula", new String[][]{{"tara:eggs", Lang.t("Œufs à tirer")}, {"tara:hatch", Lang.t("Petits à tuer")}});
        r = part(g, d, r, tw, step, "Riftstalker", new String[][]{{"vamp:claws", "Twinclaws"}, {"vamp:mania", "Mania"}, {"vamp:steak", "Steak Stake"}});
        part(g, d, r, tw, step, Lang.t("Infos sur le mob"), new String[][]{{"tag", Lang.t("Vie et étape sur mon boss")}, {"tag:others", Lang.t("Mini-boss et démons")}});
    }

    private int part(GuiGraphicsExtractor g, int x, int y, int w, int step, String title, String[][] rows) {
        g.text(font, title, x, y + 2, Ui.ACCENT, false);
        y += step;
        for (String[] k : rows) {
            ui.toggle(x, y, w, Ui.ellipsis(font, k[1], w - 26), SlayerHud.on(k[0]), () -> {
                if (!RateMod.config.slayerOff.remove(k[0])) RateMod.config.slayerOff.add(k[0]);
            });
            y += step;
        }
        return y + 4;
    }
}

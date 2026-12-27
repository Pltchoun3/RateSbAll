package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** Réglages du minage : lignes du HUD, alertes et aides. Un clic allume ou éteint. */
public final class MineScreen extends BaseScreen {
    public MineScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String category() {
        return fr.rate.core.Rivals.MINING;
    }

    @Override
    protected String heading() {
        return Lang.t("§7· réglages du minage");
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        RateConfig c = RateMod.config;
        ui.button(x, y, 52, 16, "◀ Menu", false, this::onClose);
        ui.button(x + 58, y, 110, 16, Lang.t("Placer le HUD"), false, () -> minecraft.gui.setScreen(new HudEditorScreen(this, "mineinfo")));
        ui.button(x + 172, y, 74, 16, "Waypoints", false, () -> minecraft.gui.setScreen(new WaypointScreen(this)));
        int gap = 8, cw = (w - gap * 2) / 3, top = y + 24, ch = h - 24;
        for (int i = 0; i < 3; i++) Ui.card(g, x + i * (cw + gap), top, cw, ch);
        int a = x + 8, b = a + cw + gap, d = b + cw + gap, tw = cw - 16;

        head(g, a, top, Lang.t("HUD"));
        ui.toggle(a, top + 20, tw, Lang.t("Afficher ce HUD"), c.mineHudEnabled, () -> c.mineHudEnabled = !c.mineHudEnabled);
        String[][] hud = {{"hud:comms", "Commissions"}, {"hud:pity", Lang.t("Pity du mineshaft")}, {"hud:last", Lang.t("Dernier mineshaft")}, {"hud:cave", Lang.t("Fermeture de l'entrée")},
                {"hud:cold", "Cold"}, {"hud:ability", Lang.t("Capacité de la pioche")}, {"hud:event", Lang.t("Événement en cours")}, {"hud:skymall", "Sky Mall"}};
        list(a, top + 42, tw, hud);

        head(g, b, top, Lang.t("Alertes à l'écran"));
        ui.toggle(b, top + 20, tw, Lang.t("Son"), MineHud.on("alert:sound"), () -> flip("alert:sound"));
        String[][] alerts = {{"alert:shaft", "Mineshaft"}, {"alert:scrap", "Suspicious Scrap"}, {"alert:goblin", "Golden / Diamond Goblin"}, {"alert:comm", Lang.t("Commission finie")},
                {"alert:event", Lang.t("Événements")}, {"alert:ability", Lang.t("Capacité prête")}, {"alert:cold", "Cold"}};
        list(b, top + 42, tw, alerts);
        int cy = top + 42 + alerts.length * 20;
        g.text(font, Lang.t("Cold à partir de"), b, cy + 4, Ui.MUTED, false);
        String v = String.valueOf(c.coldAlert);
        ui.icon(b + tw - 60, cy, "−", () -> c.coldAlert = Math.max(5, c.coldAlert - 5));
        g.text(font, v, b + tw - 30 - font.width(v) / 2, cy + 4, Ui.TEXT, false);
        ui.icon(b + tw - 16, cy, "+", () -> c.coldAlert = Math.min(95, c.coldAlert + 5));

        head(g, d, top, Lang.t("Aides"));
        String[][] help = {{"help:places", Lang.t("Lieux des commissions")}, {"help:emissary", Lang.t("Émissaires (commission finie)")}, {"help:fetchur", "Fetchur"}, {"help:puzzler", "Puzzler"}};
        list(d, top + 20, tw, help);
        int ty = top + 26 + help.length * 20;
        for (String s : new String[]{Lang.t("Commissions, pity et capacité"), Lang.t("sont lues dans le Tab : active"), Lang.t("ces widgets avec /tab.")}) {
            g.text(font, Ui.ellipsis(font, s, tw), d, ty, Ui.FAINT, false);
            ty += 11;
        }
    }

    private void head(GuiGraphicsExtractor g, int x, int y, String s) {
        g.text(font, s, x, y + 7, Ui.ACCENT, false);
    }

    private void list(int x, int y, int w, String[][] rows) {
        for (String[] r : rows) {
            ui.toggle(x, y, w, Ui.ellipsis(font, r[1], w - 26), MineHud.on(r[0]), () -> flip(r[0]));
            y += 20;
        }
    }

    private static void flip(String key) {
        if (!RateMod.config.mineOff.remove(key)) RateMod.config.mineOff.add(key);
    }
}

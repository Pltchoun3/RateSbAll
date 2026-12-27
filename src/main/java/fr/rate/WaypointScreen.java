package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** Réglages des repères des mineshafts et de la party. */
public final class WaypointScreen extends BaseScreen {
    public WaypointScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String heading() {
        return "§7· waypoints";
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        RateConfig c = RateMod.config;
        ui.button(x, y, 52, 16, "◀ Menu", false, this::onClose);
        int cw = Math.min(400, w), cx = x + (w - cw) / 2, cy = y + 24;
        Ui.card(g, cx, cy, cw, 146);
        row(g, cx, cy + 8, cw, Lang.t("Endroits possibles des corpses"), Lang.t("selon le type de mineshaft ; retirés quand tu vois qu'il n'y a rien"), c.corpseSpots, () -> c.corpseSpots = !c.corpseSpots);
        row(g, cx, cy + 42, cw, Lang.t("Corpses trouvés"), Lang.t("ceux que tu as vus, avec un bouton pour l'envoyer à la party"), c.corpseFound, () -> c.corpseFound = !c.corpseFound);
        row(g, cx, cy + 76, cw, Lang.t("Positions de la party"), Lang.t("« x: 1, y: 2, z: 3 » dans le chat de la party"), c.partyWaypoints, () -> c.partyWaypoints = !c.partyWaypoints);
        row(g, cx, cy + 110, cw, Lang.t("Partage entre joueurs de Rate"), Lang.t("corpses trouvés par les autres dans le même mineshaft, sans chat"), c.corpseSync, () -> c.corpseSync = !c.corpseSync);
        g.text(font, Lang.t("/rate share envoie le corpse à côté de toi, ou ta position, à la party."), cx + 4, cy + 154, Ui.FAINT, false);
    }

    private void row(GuiGraphicsExtractor g, int x, int y, int w, String label, String hint, boolean on, Runnable action) {
        ui.toggle(x + 10, y, w - 20, label, on, action);
        g.text(font, Ui.ellipsis(font, hint, w - 60), x + 10, y + 14, Ui.FAINT, false);
    }
}

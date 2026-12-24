package fr.rate;

import fr.rate.core.Lang;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** Rouage de /rate : langue, version installée, dernière version, GitHub et Discord. */
public class SettingsScreen extends BaseScreen {
    private static final String[] LANGS = {Lang.AUTO, Lang.EN, Lang.FR};

    public SettingsScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String heading() {
        return Lang.t("§7· Réglages");
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        ui.button(x, y, 52, 16, "◀ Menu", false, this::onClose);
        int cw = Math.min(360, w), cx = x + (w - cw) / 2, cy = y + 24;

        Ui.card(g, cx, cy, cw, 50);
        g.text(font, Lang.t("Langue"), cx + 10, cy + 8, Ui.ACCENT, false);
        int sel = Math.max(0, java.util.Arrays.asList(LANGS).indexOf(RateMod.config.language));
        ui.segmented(cx + 10, cy + 24, cw - 20, new String[]{Lang.t("Automatique"), "English", "Français"}, sel, i -> {
            RateMod.config.language = LANGS[i];
            RateMod.applyLanguage();
            RateMod.saveConfig();
        });

        cy += 58;
        Ui.card(g, cx, cy, cw, 72);
        g.text(font, "Version", cx + 10, cy + 8, Ui.ACCENT, false);
        g.text(font, Lang.t("Installée"), cx + 10, cy + 23, Ui.MUTED, false);
        Ui.right(g, font, (Updates.outdated() ? "§c" : "§a") + Updates.installed(), cx + cw - 10, cy + 23, Ui.TEXT);
        g.text(font, Lang.t("Dernière sur GitHub"), cx + 10, cy + 35, Ui.MUTED, false);
        Ui.right(g, font, Updates.latest == null ? Lang.t("§8pas de réponse") : "§a" + Updates.latest, cx + cw - 10, cy + 35, Ui.TEXT);
        if (Updates.outdated()) ui.button(cx + 10, cy + 50, cw - 20, 16, Lang.t("Télécharger la dernière version"), true, () -> Links.open(Links.RELEASES));
        else if (Updates.latest != null) g.text(font, Lang.t("§aTu as la dernière version"), cx + 10, cy + 53, Ui.TEXT, false);

        cy += 80;
        int half = (cw - 6) / 2;
        link(g, cx, cy, half, "GitHub", "code, versions, bugs", 0xFFFFFFFF, Links.GITHUB, Logo.GITHUB, mouseX, mouseY);
        link(g, cx + half + 6, cy, half, "Discord", Lang.t("aide, idées, nouveautés"), 0xFF8B9BFF, Links.DISCORD, Logo.DISCORD, mouseX, mouseY);
    }

    private void link(GuiGraphicsExtractor g, int x, int y, int w, String name, String hint, int color, String url, Logo logo, int mouseX, int mouseY) {
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 34;
        Ui.round(g, x, y, w, 34, over ? Ui.CARD_HOVER : Ui.CARD);
        Ui.outline(g, x, y, w, 34, over ? color : Ui.BORDER);
        g.fill(x + 1, y + 1, x + 3, y + 33, color);
        logo.draw(g, x + 9, y + 5, 24);
        g.text(font, "§l" + name, x + 40, y + 7, color, false);
        g.text(font, Ui.ellipsis(font, hint, w - 48), x + 40, y + 19, Ui.MUTED, false);
        ui.area(x, y, w, 34, () -> Links.open(url));
    }
}

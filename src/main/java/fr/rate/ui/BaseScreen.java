package fr.rate.ui;

import fr.rate.OtherModsScreen;
import fr.rate.RateMod;
import fr.rate.core.Lang;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Base des écrans de Rate : fond assombri (sans flou), un grand panneau centré, une barre de titre
 * avec le nom de l'écran et un bouton de fermeture, et les contrôles du kit {@link Ui}.
 */
public abstract class BaseScreen extends Screen {
    protected final Ui ui = new Ui();
    protected final Screen parent;
    /** Zone du panneau principal (calculée à chaque image). */
    protected int px, py, pw, ph;
    private String toast;
    private long toastUntil;

    protected BaseScreen(String title, Screen parent) {
        super(Component.literal(title));
        this.parent = parent;
    }

    /** Contenu de l'écran, dessiné dans le panneau (x, y, w, h = zone de contenu). */
    protected abstract void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY);

    /** Titre affiché dans la barre du haut. */
    protected abstract String heading();

    /** Boutons en plus dans la barre du haut, à gauche de {@code right}. */
    protected void titleBar(GuiGraphicsExtractor g, int right) {
        String cat = category();
        if (cat == null || !OtherModsScreen.any(cat)) return;
        int n = OtherModsScreen.active(cat);
        String t = Lang.t("Autres mods") + (n > 0 ? " §6" + n : "");
        int w = font.width(t) + 12;
        ui.button(right - w, py + 5, w, 14, t, false, () -> minecraft.gui.setScreen(new OtherModsScreen(this, cat)));
    }

    /** Catégorie de {@link fr.rate.core.Rivals} : ajoute le bouton « Autres mods » dans la barre du haut. */
    protected String category() {
        return null;
    }

    /** Petit message temporaire en bas du panneau. */
    protected void toast(String text) {
        toast = text;
        toastUntil = System.currentTimeMillis() + 4000;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, Ui.DIM);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        ui.begin(g, font, mouseX, mouseY);

        int margin = Math.max(6, Math.min(24, width / 30));
        px = margin;
        py = margin;
        pw = width - margin * 2;
        ph = height - margin * 2;
        Ui.round(g, px, py, pw, ph, Ui.PANEL);
        Ui.outline(g, px, py, pw, ph, Ui.BORDER);

        // barre de titre
        g.text(font, "§lRATE", px + 10, py + 8, Ui.ACCENT, true);
        g.text(font, heading(), px + 14 + font.width("§lRATE"), py + 8, Ui.TEXT, true);
        ui.button(px + pw - 22, py + 5, 16, 14, "✕", false, this::onClose);
        titleBar(g, px + pw - 26);
        g.fill(px + 8, py + 22, px + pw - 8, py + 23, Ui.BORDER);

        draw(g, px + 10, py + 30, pw - 20, ph - 38, mouseX, mouseY);

        if (toast != null && System.currentTimeMillis() < toastUntil) {
            int tw = font.width(toast) + 16;
            int tx = px + (pw - tw) / 2, ty = py + ph - 22;
            Ui.round(g, tx, ty, tw, 16, 0xF0202736);
            Ui.outline(g, tx, ty, tw, 16, Ui.ACCENT);
            g.text(font, toast, tx + 8, ty + 4, Ui.TEXT, false);
        }
        ui.end();
        // les widgets vanilla (champs de saisie) par-dessus le panneau
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && ui.click(event.x(), event.y())) return true;
        if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && ui.rightClick(event.x(), event.y())) return true;
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void onClose() {
        RateMod.saveConfig();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

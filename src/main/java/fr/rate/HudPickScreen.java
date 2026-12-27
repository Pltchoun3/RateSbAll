package fr.rate;

import fr.rate.core.Lang;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** /rate edit : quel HUD modifier. L'éditeur ne montre ensuite que celui-là. */
public class HudPickScreen extends BaseScreen {
    public HudPickScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String heading() {
        return Lang.t("§7· Modifier un HUD");
    }

    private record Card(String mode, String name, String hint, String icon, int color, Boolean on) {}

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        ui.button(x, y, 52, 16, "◀ Menu", false, () -> {
            if (parent == null) minecraft.gui.setScreen(new HubScreen(null));
            else onClose();
        });
        g.text(font, Ui.ellipsis(font, Lang.t("Choisis le HUD à placer et à régler"), w - 64), x + 60, y + 4, Ui.MUTED, false);
        var c = RateMod.config;
        Card[] cards = {
                new Card("diana", "Diana", "burrows, mobs, loot", "Griffin Feather", 0xFFB78CFF, c.hudEnabled),
                new Card("slayer", "Slayers", "boss, tiers, loot", "Wolf Tooth", 0xFFFF6B6B, c.hudEnabled),
                new Card("slayerhelp", Lang.t("Aide slayer"), Lang.t("vie, laser, dague, temps"), "Null Sphere", 0xFFFF5555, c.slayerHelp && SlayerHud.on("hud")),
                new Card("fishing", Lang.t("Pêche"), "sea creatures, loot", "Fishing Rod", 0xFF5CD7FF, c.hudEnabled),
                new Card("fishhp", Lang.t("Barres de vie"), Lang.t("grosses sea creatures"), "Hydra Heart", 0xFFFF5555, !"OFF".equals(c.fishHp)),
                new Card("mining", Lang.t("Minage"), "corpses, loot", "Mithril", 0xFF7FD8A0, c.hudEnabled),
                new Card("mineinfo", Lang.t("Infos minage"), "commissions, pity, cold", "Titanium", 0xFF45BDE0, c.mineHudEnabled),
                new Card("dyes", "Dyes", Lang.t("chance de chaque dye"), "BRUSH", 0xFFE25822, c.dyeHudEnabled),
                new Card("minions", "Minions", Lang.t("minions autour de toi"), "Inferno Minion XI", 0xFFFFAA00, c.minionHudEnabled),
                new Card("anim", "Animations", Lang.t("drops rares et dyes"), "FIREWORK_ROCKET", 0xFFFF7BFF, c.rareAnimation || c.dyeAnimation),
                new Card("bar", Lang.t("Barre d'options"), Lang.t("dans ton inventaire"), "COMPASS", 0xFF9FD3C7, null),
                new Card("all", Lang.t("Tout voir"), Lang.t("tous les HUD ensemble"), "PAINTING", 0xFF8B94A8, null)};
        int cols = cards.length > 10 ? 6 : 5, gap = 8, cw = (w - gap * (cols - 1)) / cols, top = y + 24, ch = Math.min(96, (h - 24 - gap - 14) / 2);
        for (int i = 0; i < cards.length; i++) {
            Card k = cards[i];
            int cx = x + i % cols * (cw + gap), cy = top + i / cols * (ch + gap);
            boolean over = mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + ch;
            Ui.round(g, cx, cy, cw, ch, over ? Ui.CARD_HOVER : Ui.CARD);
            Ui.outline(g, cx, cy, cw, ch, over ? k.color() : Ui.BORDER);
            g.fill(cx + 1, cy + 1, cx + cw - 1, cy + 3, k.color());
            g.pose().pushMatrix();
            g.pose().translate(cx + cw / 2f - 16, cy + 10);
            g.pose().scale(2, 2);
            if (k.icon().equals(k.icon().toUpperCase(java.util.Locale.ROOT))) ItemIcons.drawVanilla(g, k.icon(), k.color() & 0xFFFFFF, 0, 0);
            else ItemIcons.draw(g, k.icon(), k.color() & 0xFFFFFF, 0, 0);
            g.pose().popMatrix();
            String name = Ui.ellipsis(font, "§l" + k.name(), cw - 8);
            g.text(font, name, cx + (cw - font.width(name)) / 2, cy + 48, Ui.TEXT, false);
            String hint = Ui.ellipsis(font, Boolean.FALSE.equals(k.on()) ? Lang.t("§céteint") : k.hint(), cw - 8);
            if (ch >= 70) g.text(font, hint, cx + (cw - font.width(hint)) / 2, cy + 61, Ui.MUTED, false);
            ui.area(cx, cy, cw, ch, () -> minecraft.gui.setScreen(new HudEditorScreen(this, k.mode())));
        }
        g.text(font, Ui.ellipsis(font, Lang.t("Diana, Slayers, Pêche et Minage se partagent la même place à l'écran ; leur fond se règle séparément."), w),
                x, top + (ch + gap) * 2 + 2, Ui.FAINT, false);
    }
}

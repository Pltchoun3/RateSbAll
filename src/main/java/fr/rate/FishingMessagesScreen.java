package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.FishingData;
import fr.rate.core.Session;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.Set;

/** Pêche : choisir, sea creature par sea creature, les messages « You caught a … » affichés dans le chat. */
public class FishingMessagesScreen extends BaseScreen {
    private String place;

    public FishingMessagesScreen(Screen parent) {
        super("Rate", parent);
        long at = -1;
        for (FishingData.Location l : FishingData.get().locations) { // le lieu pêché le plus récemment
            long last = RateMod.tracker.current(l.id) != null ? Long.MAX_VALUE : 0;
            for (Session s : RateMod.history.of(l.id)) last = Math.max(last, s.start);
            if (last > at) {
                at = last;
                place = l.id;
            }
        }
    }

    @Override
    protected String heading() {
        return Lang.t("§7· pêche : messages du chat");
    }

    /** Créatures éteintes dans la liste. */
    protected Set<String> hidden() {
        return RateMod.config.hiddenCatches;
    }

    protected String help() {
        return Lang.t("Allumé = affiché dans le chat, éteint = caché (toujours compté)");
    }

    /** Réglages au-dessus de la liste. @return hauteur prise */
    protected int options(GuiGraphicsExtractor g, int x, int y, int w) {
        return 0;
    }

    private static int color(String rarity) {
        return switch (rarity == null ? "" : rarity) {
            case "UNCOMMON" -> 0xFF55FF55;
            case "RARE" -> 0xFF6B8CFF;
            case "EPIC" -> 0xFFC45CFF;
            case "LEGENDARY" -> 0xFFFFAA00;
            case "MYTHIC" -> 0xFFFF7BFF;
            default -> 0xFFFFFFFF;
        };
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        Set<String> hidden = hidden();
        ui.button(x, y, 52, 16, Lang.t("◀ Retour"), false, this::onClose);
        g.text(font, Ui.ellipsis(font, help(), w - 190), x + 60, y + 4, Ui.MUTED, false);
        String n = hidden.isEmpty() ? "" : hidden.size() + Lang.t(" caché(s) en tout");
        Ui.right(g, font, n, x + w, y + 4, Ui.ACCENT);

        // lieux, sur deux rangées
        List<FishingData.Location> places = FishingData.get().locations;
        int perRow = (places.size() + 1) / 2, tw = w / perRow, ty = y + 22 + options(g, x, y + 22, w);
        FishingData.Location cur = places.get(0);
        for (int i = 0; i < places.size(); i++) {
            FishingData.Location l = places.get(i);
            if (l.id.equals(place)) cur = l;
            ui.button(x + (i % perRow) * tw, ty + (i / perRow) * 18, tw - 2, 16, l.name, l.id.equals(place), () -> place = l.id);
        }

        int by = ty + 40;
        List<FishingData.Creature> list = cur.creatures;
        ui.button(x, by, 90, 16, Lang.t("Tout afficher"), false, () -> { for (FishingData.Creature c : list) hidden.remove(c.name); });
        ui.button(x + 94, by, 80, 16, Lang.t("Tout cacher"), false, () -> { for (FishingData.Creature c : list) hidden.add(c.name); });
        ui.button(x + 178, by, 210, 16, Lang.t("Cacher communes et peu communes"), false, () -> {
            for (FishingData.Creature c : list) if ("COMMON".equals(c.rarity) || "UNCOMMON".equals(c.rarity)) hidden.add(c.name);
        });

        int top = by + 22, ch = h - (top - y);
        Ui.card(g, x, top, w, ch);
        int cols = 3, rows = Math.max(1, (list.size() + cols - 1) / cols), cw = (w - 16) / cols;
        int rowH = Math.max(11, Math.min(18, (ch - 12) / rows));
        for (int i = 0; i < list.size(); i++) {
            FishingData.Creature c = list.get(i);
            int cx = x + 8 + (i / rows) * cw, cy = top + 7 + (i % rows) * rowH;
            boolean shown = !hidden.contains(c.name);
            ui.toggle(cx + 8, cy, cw - 20, c.name, shown, () -> { if (!hidden.remove(c.name)) hidden.add(c.name); });
            g.fill(cx, cy + 2, cx + 3, cy + 10, color(c.rarity)); // rareté
        }
    }
}

package fr.rate;

import fr.rate.core.MinionData;
import fr.rate.core.RateConfig;
import fr.rate.core.Stats;
import fr.rate.ui.Ui;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/**
 * HUD des minions proches (sur ton île, à moins de 20 blocs) : combien de minions de chaque type,
 * leur profit par jour (≈ calcul théorique pour les Inferno, sinon mesuré sur tes visites) et ceux sans doute pleins.
 */
public final class MinionHud {
    static final int W = 230;
    private static final int ROW = 17;

    private MinionHud() {}

    public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        RateConfig cfg = RateMod.config;
        if (!cfg.minionHudEnabled || mc.gui.hud.isHidden() || mc.gui.screen() instanceof HudEditorScreen || RateHud.tabHeld(mc) || RateHud.inStorage(mc)) return;
        List<MinionScan.Group> groups = MinionScan.groups;
        if (groups.isEmpty()) return;
        draw(g, groups, MinionScan.nearby.size(), MinionScan.totalNet, MinionScan.totalFuel, MinionScan.anyEstimate,
                cfg.minionHudX, cfg.minionHudY, false);
    }

    static int height(int groups) {
        return 16 + groups * ROW + 14;
    }

    static List<MinionScan.Group> sample() {
        return List.of(new MinionScan.Group("INFERNO", 10, 8, 9_800_000, false, true, 0, "VIII ×1 · VI ×9"),
                new MinionScan.Group("SNOW", 2, 11, 180_000, true, true, 1, "XI ×2"),
                new MinionScan.Group("CLAY", 1, 9, 0, false, false, 0, "IX ×1"));
    }

    static void draw(GuiGraphicsExtractor g, List<MinionScan.Group> groups, int count, double net, double fuel, boolean any,
                     int x, int y, boolean forceBackground) {
        RateConfig cfg = RateMod.config;
        Font font = Minecraft.getInstance().font;
        int h = height(groups.size());
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(cfg.minionHudScale, cfg.minionHudScale);
        if (cfg.hudBackground || forceBackground) {
            Ui.round(g, 0, 0, W, h, 0xC0101420);
            Ui.outline(g, 0, 0, W, h, 0x60FFB020);
        }
        int[] tab = MinionScan.tab;
        int onIsland = RateMod.minions == null ? 0 : RateMod.minions.island().size();
        String all = tab != null ? " · " + tab[0] + "/" + tab[1] + " sur l'île" : onIsland > count ? " · " + onIsland + " sur l'île" : "";
        g.text(font, "§6§lMinions §7· " + count + " proches" + all, 5, 4, Ui.TEXT, true);
        int ry = 16;
        for (MinionScan.Group gr : groups) {
            if (MinionScan.UNKNOWN.equals(gr.type())) { // minions vus mais pas encore reconnus (skin…)
                g.text(font, "§7Non reconnus §8×" + gr.count(), 22, ry + 4, Ui.TEXT, true);
                Ui.right(g, font, "§8ouvre-les", W - 5, ry + 4, Ui.TEXT);
                ry += ROW;
                continue;
            }
            MinionData.Type t = MinionData.type(gr.type());
            String name = t == null ? gr.type() : t.shortName();
            g.pose().pushMatrix();
            g.pose().translate(4, ry);
            g.pose().scale(0.875f, 0.875f);
            ItemIcons.draw(g, (t == null ? gr.type() : t.name) + " " + MinionData.roman(gr.maxTier()), 0xFFB020, 0, 0);
            g.pose().popMatrix();
            // un seul tier : « Inferno VI ×9 » ; plusieurs : « Inferno VIII ×1 · VI ×9 »
            String what = gr.tiers() == null || gr.tiers().isEmpty() ? MinionData.roman(gr.maxTier()) + " §7×" + gr.count()
                    : gr.tiers().replace(" ×", " §7×").replace(" · ", " §8·§f ");
            g.text(font, "§f" + name + " " + what + (gr.full() > 0 ? " §c" + gr.full() + " plein" + (gr.full() > 1 ? "s" : "") : ""),
                    22, ry + 4, Ui.TEXT, true);
            String v = !gr.known() ? "§8pas mesuré" : (gr.measured() ? "" : "§7≈ ") + Ui.money(gr.netPerDay()) + "§7/j";
            Ui.right(g, font, v, W - 5, ry + 4, Ui.TEXT);
            ry += ROW;
        }
        String total = any ? "§7Net : " + Ui.money(net) + "§7/j" + (fuel > 0 ? " §8(carburant −" + Stats.fmt(fuel) + ")" : "")
                : "§8Ouvre un minion pour mesurer son rendement";
        g.text(font, total, 5, ry + 2, Ui.TEXT, true);
        g.pose().popMatrix();
    }
}

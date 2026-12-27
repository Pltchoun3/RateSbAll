package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.LootShare;
import fr.rate.core.Party;
import fr.rate.core.RateConfig;
import fr.rate.core.SpawnCalls;
import fr.rate.core.Stats;
import fr.rate.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Barres de vie des grosses sea creatures, et alerte quand quelqu'un de ta party en pêche une. Lecture seule. */
final class FishHud {
    private FishHud() {}

    /** @param owner qui l'a pêchée, ou null @param loot true = ton loot est assuré */
    record Bar(String name, String rarity, double hp, double max, String owner, boolean loot) {}

    static volatile List<Bar> bars = List.of();
    private static volatile long barsAt;

    static void set(List<Bar> list) {
        bars = list;
        barsAt = System.currentTimeMillis();
    }

    static boolean watching(RateConfig cfg) {
        return !"OFF".equals(cfg.fishHp) || !"OFF".equals(cfg.fishAlert);
    }

    static boolean shows(String rarity, String min) {
        return !"OFF".equals(min) && LootShare.atLeast(rarity, min);
    }

    static int color(String rarity) {
        return switch (rarity == null ? "" : rarity) {
            case "UNCOMMON" -> 0x55FF55;
            case "RARE" -> 0x6F7FFF;
            case "EPIC" -> 0xC44DFF;
            case "LEGENDARY" -> 0xFFAA00;
            case "MYTHIC" -> 0xFF7BFF;
            default -> 0xFFFFFF;
        };
    }

    // ------------------------------------------------------------------ alerte

    private record Said(String key, long at) {}

    private static final List<Said> SAID = new ArrayList<>();
    /** Annonces récentes de la party : elles donnent aussi le nom du pêcheur aux mobs proches. */
    private static final List<SpawnCalls.Call> CALLS = new ArrayList<>();
    private static final List<Long> CALLED = new ArrayList<>();
    private static final long SAME_MS = 6000;

    static void onChat(String text, long now) {
        SpawnCalls.Call c = SpawnCalls.parse(text);
        if (c == null || c.player().equalsIgnoreCase(fr.rate.core.Tracker.self.get())) return;
        synchronized (CALLS) {
            CALLS.add(c);
            CALLED.add(now);
            while (CALLS.size() > 20) {
                CALLS.remove(0);
                CALLED.remove(0);
            }
        }
        spawned(c.creature(), c.rarity(), c.player(), now);
    }

    /** Pêcheur annoncé dans le chat pour ce mob né à cet instant, ou null. */
    static String caller(String creature, long born) {
        synchronized (CALLS) {
            for (int i = CALLS.size() - 1; i >= 0; i--) if (CALLS.get(i).creature().equals(creature) && Math.abs(CALLED.get(i) - born) < 3000) return CALLS.get(i).player();
        }
        return null;
    }

    /** Une sea creature vient d'apparaître : vue à côté de toi ou annoncée dans la party. La même n'alerte qu'une fois. */
    static void spawned(String creature, String rarity, String player, long now) {
        if (!shows(rarity, RateMod.config.fishAlert)) return;
        String key = creature + "|" + player.toLowerCase(java.util.Locale.ROOT);
        synchronized (SAID) {
            SAID.removeIf(s -> now - s.at() > SAME_MS);
            for (Said s : SAID) if (s.key().equals(key)) return;
            SAID.add(new Said(key, now));
        }
        Titles.show(creature + " - " + player, color(rarity));
        Minecraft.getInstance().execute(() -> Sounds.alert("fishing.party"));
    }

    /** Vue sur le bouchon d'un joueur proche : seulement s'il est dans ta party. */
    static void near(String creature, String rarity, String player, long now) {
        if (player != null && Party.member(player)) spawned(creature, rarity, player, now);
    }

    static void mine(String creature, String rarity, long now) {
        if (RateMod.config.fishAlertOwn) spawned(creature, rarity, Lang.t("toi"), now);
    }

    // ------------------------------------------------------------------ barres de vie

    private static final int W = 190, ROW = 23, MAX = 5;

    static List<Bar> sample() {
        return List.of(new Bar("Water Hydra", "LEGENDARY", 620_000, 1_500_000, "Hescong", true), new Bar("Hub Guardian", "LEGENDARY", 31, 35, "duhu12", false));
    }

    static int width() {
        return W;
    }

    static int height(List<Bar> list) {
        return Math.max(1, Math.min(MAX, list.size())) * ROW;
    }

    /** Position à l'écran ; -1 = centré. */
    static int x(RateConfig.HudPart p) {
        return p.x >= 0 ? p.x : Math.round((Minecraft.getInstance().getWindow().getGuiScaledWidth() - W * p.scale) / 2);
    }

    static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        List<Bar> list = bars;
        if (list.isEmpty() || "OFF".equals(RateMod.config.fishHp) || System.currentTimeMillis() - barsAt > 1000 || mc.player == null || mc.gui.hud.isHidden()
                || mc.gui.screen() instanceof HudEditorScreen || RateHud.tabHeld(mc) || RateHud.inStorage(mc)) return;
        RateHud.syncZone(false);
        RateConfig.HudPart p = RateMod.config.hudPart("fishhp");
        draw(g, mc.font, list, x(p), p.y, p.scale);
    }

    static void draw(GuiGraphicsExtractor g, Font font, List<Bar> list, int x, int y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        int ry = 0;
        for (Bar b : list.subList(0, Math.min(MAX, list.size()))) {
            int color = 0xFF000000 | color(b.rarity());
            double part = Math.max(0, Math.min(1, b.hp() / Math.max(1, b.max())));
            String hp = Stats.fmt(b.hp()) + "§7/" + Stats.fmt(b.max());
            int hw = font.width(hp);
            String who = b.owner() == null ? "" : " §7- §f" + b.owner();
            g.text(font, Ui.ellipsis(font, (b.loot() ? "§a✔ §r" : "") + b.name() + who, W - hw - 8), 1, ry, color, true);
            g.text(font, hp, W - hw - 1, ry, 0xFFFFFFFF, true);
            g.fill(0, ry + 10, W, ry + 18, 0xC0000000);
            g.fill(1, ry + 11, 1 + (int) Math.round((W - 2) * part), ry + 17, part < 0.25 ? 0xFFFF5555 : color);
            ry += ROW;
        }
        g.pose().popMatrix();
    }
}

package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.MineInfo;
import fr.rate.core.Mining;
import fr.rate.core.RateConfig;
import fr.rate.core.Stats;
import fr.rate.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** HUD des infos de minage, alertes en grand à l'écran, lieux des commissions, Fetchur et Puzzler. Lecture seule. */
final class MineHud {
    private MineHud() {}

    static final MineInfo INFO = new MineInfo();
    private static Object level;

    /** Une ligne : à gauche, à droite, et la part remplie d'une barre (-1 = pas de barre). */
    record Line(String left, String right, double bar) {}

    static boolean on(String key) {
        return !RateMod.config.mineOff.contains(key);
    }

    private static String place() {
        return Mining.place(ScoreboardReader.area, RateMod.tracker.area.get());
    }

    /** Une fois par seconde. */
    static void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            INFO.reset();
            Waypoints.LABELS.clear();
        }
        String place = place();
        if (mc.player == null || place == null) {
            Waypoints.LABELS.clear();
            return;
        }
        long now = System.currentTimeMillis();
        for (MineInfo.Alert a : INFO.onTab(EntityScan.tabLines(mc))) alert(a);
        alert(INFO.onBoard(ScoreboardReader.lastLines, RateMod.config.coldAlert));
        boolean shaft = Mining.shaft(ScoreboardReader.area, RateMod.tracker.area.get());
        if (!shaft) INFO.shaftSince = 0;
        else if (INFO.shaftSince == 0) INFO.shaftSince = now;
        Waypoints.LABELS.clear();
        if (shaft || Mining.HOLLOWS.equals(place) || !on("help:places")) return;
        for (MineInfo.Place p : INFO.places(Mining.GLACITE.equals(place), on("help:emissary") && !pigeon(mc))) {
            Waypoints.LABELS.add(new Waypoints.Point(Waypoints.Kind.LABEL, p.x(), p.y(), p.z(), p.name(), p.color(), null, 0));
        }
    }

    /** Avec un Royal Pigeon, pas besoin d'aller voir un émissaire. */
    private static boolean pigeon(Minecraft mc) {
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            var st = inv.getItem(i);
            if (st != null && !st.isEmpty() && st.getHoverName().getString().contains("Royal Pigeon")) return true;
        }
        return false;
    }

    static void onChat(String text, long now) {
        alert(INFO.onChat(text, now));
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        String want = on("help:fetchur") ? MineInfo.fetchur(text) : null;
        if (want != null) mc.execute(() -> mc.player.sendSystemMessage(RateMod.msg("Fetchur : §e" + want)));
        int[] at = on("help:puzzler") ? MineInfo.puzzler(text) : null;
        if (at == null) return;
        Waypoints.POINTS.removeIf(p -> p.kind == Waypoints.Kind.BLOCK);
        Waypoints.POINTS.add(new Waypoints.Point(Waypoints.Kind.BLOCK, at[0], at[1], at[2], "Puzzler", 0xFF7BFF, null, now + 90_000));
        mc.execute(() -> mc.player.sendSystemMessage(RateMod.msg("Puzzler : " + Lang.t("le bloc à miner est marqué en rose"))));
    }

    private static void alert(MineInfo.Alert a) {
        if (a == null || !on("alert:" + a.key()) || place() == null) return;
        Titles.show(a.text(), switch (a.key()) {
            case "shaft", "cold" -> 0x55FFFF;
            case "goblin", "event" -> 0xFFAA00;
            case "scrap" -> 0x5577FF;
            default -> 0x55FF55;
        });
        if (on("alert:sound")) Minecraft.getInstance().execute(() -> Sounds.alert("mining"));
    }

    static List<Line> lines(boolean sample) {
        MineInfo i = sample ? sample() : INFO;
        long now = System.currentTimeMillis();
        boolean shaft = i.shaftSince > 0, glacite = sample || Mining.GLACITE.equals(place());
        List<Line> out = new ArrayList<>();
        if (on("hud:comms")) for (MineInfo.Commission c : i.commissions) {
            out.add(new Line((c.done() ? "§a" : "§f") + c.name(), c.done() ? Lang.t("§aFini") : "§e" + String.format(Locale.ROOT, "%.0f%%", c.progress() * 100), c.progress()));
        }
        if (on("hud:pity") && glacite && !shaft && i.pity >= 0) {
            out.add(new Line(Lang.t("§bPity mineshaft"), "§e" + i.pity + "§7/2000 §8" + Stats.pct(i.shaftChance() * 100), i.pity / 2000.0));
        }
        if (on("hud:last") && glacite && !shaft && i.lastShaft > 0) out.add(new Line(Lang.t("§bDernier mineshaft"), "§f" + time(now - i.lastShaft), -1));
        if (on("hud:cave") && shaft) {
            long left = 60_000 - (now - i.shaftSince);
            out.add(new Line(Lang.t("§bEntrée"), left > 0 ? (left < 15_000 ? "§c" : "§a") + time(left) : Lang.t("§7fermée"), -1));
            out.add(new Line(Lang.t("§bTemps dans le mineshaft"), "§f" + time(now - i.shaftSince), -1));
        }
        if (on("hud:cold") && i.cold > 0) out.add(new Line("§bCold", (i.cold >= RateMod.config.coldAlert ? "§c" : "§f") + i.cold, i.cold / 100.0));
        if (on("hud:ability") && i.ability != null) out.add(new Line("§d" + i.ability, "Available".equals(i.abilityState) ? Lang.t("§aPrêt") : "§c" + i.abilityState, -1));
        if (on("hud:event") && i.event != null && i.eventEnd > now) out.add(new Line("§6" + i.event, "§f" + time(i.eventEnd - now), -1));
        if (on("hud:skymall") && i.skyMall != null) out.add(new Line("§7Sky Mall: §f" + i.skyMall, "", -1));
        return out;
    }

    private static MineInfo sample() {
        MineInfo i = new MineInfo();
        i.commissions = List.of(new MineInfo.Commission("Aquamarine Gemstone Collector", 0.64, false), new MineInfo.Commission("Glacite Collector", 1, true));
        i.pity = 953;
        i.lastShaft = System.currentTimeMillis() - 754_000;
        i.cold = 34;
        i.ability = "Pickobulus";
        i.abilityState = "23s";
        i.event = "2x Powder";
        i.eventEnd = System.currentTimeMillis() + 612_000;
        i.skyMall = "+15% more Powder";
        return i;
    }

    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? s / 3600 + "h" + String.format("%02d", s / 60 % 60) : s >= 60 ? s / 60 + ":" + String.format("%02d", s % 60) : s + "s";
    }

    // ------------------------------------------------------------------ dessin

    private static final int PAD = 5, ROW = 11;

    static int width(Font font, List<Line> lines) {
        return width(font, lines, "");
    }

    static int width(Font font, List<Line> lines, String title) {
        int w = Math.max(110, font.width(title) + PAD * 2);
        for (Line l : lines) w = Math.max(w, font.width(l.left()) + (l.right().isEmpty() ? 0 : 10 + font.width(l.right())) + PAD * 2);
        return w;
    }

    static int height(List<Line> lines) {
        int h = PAD * 2 + 12;
        for (Line l : lines) h += ROW + (l.bar() >= 0 ? 4 : 0);
        return h;
    }

    static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden()) return;
        if (!RateMod.config.mineHudEnabled || place() == null || mc.gui.screen() instanceof HudEditorScreen || RateHud.tabHeld(mc) || RateHud.inStorage(mc)) return;
        List<Line> lines = lines(false);
        if (lines.isEmpty()) return;
        RateConfig.Activity a = RateMod.config.activity(INFO.shaftSince > 0 ? Mining.CORPSE : place());
        if (a == null) return;
        RateConfig.HudPart p = RateMod.config.hudPart(a, "mine"); // la place enregistrée pour ce lieu
        draw(g, mc.font, lines, p.x, p.y, p.scale);
    }

    static void draw(GuiGraphicsExtractor g, Font font, List<Line> lines, int x, int y, float scale) {
        draw(g, font, lines, x, y, scale, "mineinfo", Lang.t("§3§lMinage"));
    }

    /** @param look nom du HUD, pour son fond */
    static void draw(GuiGraphicsExtractor g, Font font, List<Line> lines, int x, int y, float scale, String look, String title) {
        RateConfig cfg = RateMod.config;
        int w = width(font, lines, title), h = height(lines);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        if (cfg.hudBackground(look)) {
            int alpha = cfg.hudOpacity(look, 78) * 255 / 100;
            Ui.round(g, 0, 0, w, h, alpha << 24 | 0x121620);
            Ui.outline(g, 0, 0, w, h, Math.min(255, alpha + 55) << 24 | 0x2A3142);
        }
        g.text(font, title, PAD, PAD, Ui.TEXT, true);
        int ry = PAD + 12;
        for (Line l : lines) {
            g.text(font, l.left(), PAD, ry, Ui.TEXT, true);
            if (!l.right().isEmpty()) g.text(font, l.right(), w - PAD - font.width(l.right()), ry, Ui.TEXT, true);
            ry += ROW;
            if (l.bar() >= 0) {
                Ui.bar(g, PAD, ry - 1, w - PAD * 2, 3, Math.min(1, l.bar()), l.left().startsWith("§a") ? 0xFF55FF55 : l.left().startsWith("§b") ? 0xFF5CD7FF : l.left().contains("❤") || l.left().startsWith("§c") ? 0xFFFF5555 : l.left().startsWith("§5") ? 0xFFAA55FF : Ui.ACCENT);
                ry += 4;
            }
        }
        g.pose().popMatrix();
    }
}

package fr.rate;

import java.util.ArrayDeque;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Alertes en grand au milieu de l'écran, les unes sous les autres. */
final class Titles {
    private Titles() {}

    private record Title(String text, int color, long at) {}

    private static final long SHOW_MS = 2500;
    private static final ArrayDeque<Title> LIST = new ArrayDeque<>();

    static synchronized void show(String text, int color) {
        LIST.addFirst(new Title(text, color, System.currentTimeMillis()));
        while (LIST.size() > 3) LIST.removeLast();
    }

    static synchronized void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        LIST.removeIf(t -> now - t.at() > SHOW_MS);
        if (LIST.isEmpty() || mc.player == null || mc.gui.hud.isHidden()) return;
        int sw = mc.getWindow().getGuiScaledWidth(), y = Math.round(mc.getWindow().getGuiScaledHeight() * 0.27f);
        for (Title t : LIST) {
            int w = mc.font.width("§l" + t.text()), alpha = (int) (255 * Math.min(1, (SHOW_MS - (now - t.at())) / 400.0));
            if (alpha < 8 || w == 0) continue;
            float s = Math.min(2.5f, sw * 0.85f / w);
            g.pose().pushMatrix();
            g.pose().translate(sw / 2f - w * s / 2, y);
            g.pose().scale(s, s);
            g.text(mc.font, "§l" + t.text(), 0, 0, alpha << 24 | t.color() & 0xFFFFFF, true);
            g.pose().popMatrix();
            y += Math.round(11 * s);
        }
    }
}

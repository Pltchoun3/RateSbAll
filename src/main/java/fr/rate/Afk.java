package fr.rate;

import net.minecraft.client.Minecraft;

/** Joueur immobile et sans aucune action depuis 15 s : les HUD de Rate passent au rouge. Lecture seule. */
final class Afk {
    static final long AFTER_MS = 15_000;
    static final int TEXT = 0xFFFF5555;
    private static long lastAction = System.currentTimeMillis();
    private static String lastState = "";
    /** Aperçus : force l'état. */
    static Boolean forced;

    private Afk() {}

    static boolean on() {
        return forced != null ? forced : System.currentTimeMillis() - lastAction >= AFTER_MS;
    }

    /** Position, regard, souris, clics et menu ouvert : si rien ne change d'un tick à l'autre, le joueur n'a rien fait. */
    static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (mc.player == null) {
            lastAction = now;
            return;
        }
        Object mouse = MobWatch.read(mc, "mouseHandler", false), look = mc.player.getLookAngle(), screen = mc.gui.screen();
        boolean typing = screen != null && screen.getClass().getSimpleName().contains("Chat");
        boolean click = Boolean.TRUE.equals(MobWatch.read(mc.player, "swinging", false)) || down(mc, "keyUse") || down(mc, "keyAttack") || down(mc, "keyShift");
        String state = Math.round(mc.player.getX() * 50) + " " + Math.round(mc.player.getY() * 50) + " " + Math.round(mc.player.getZ() * 50) + look
                + (mouse == null ? "" : MobWatch.read(mouse, "xpos", true) + "," + MobWatch.read(mouse, "ypos", true))
                + (screen == null ? 0 : System.identityHashCode(screen));
        if (typing || click || !state.equals(lastState)) lastAction = now;
        lastState = state;
    }

    private static boolean down(Minecraft mc, String key) {
        Object k = mc.options == null ? null : MobWatch.read(mc.options, key, false);
        return k != null && Boolean.TRUE.equals(MobWatch.read(k, "isDown", true));
    }

    /** Fond d'un HUD : sa couleur normale, ou rouge transparent quand le joueur est AFK. */
    static int background(int argb) {
        return on() ? argb & 0xFF000000 | 0x8C1414 : argb;
    }

    /** Texte sans fond et AFK : tout en rouge (les codes couleur sautent, le gras reste). */
    static String text(String s, boolean red) {
        return red ? s.replaceAll("§[0-9a-f]", "").replace("§r", "") : s;
    }

    static int color(int c, boolean red) {
        return red ? TEXT : c;
    }
}

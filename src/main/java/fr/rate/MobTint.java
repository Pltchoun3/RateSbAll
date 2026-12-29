package fr.rate;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Teinte bleu ciel des mobs touchés par un Extremely Real Shuriken. Le contour du lootshare reste à part. */
public final class MobTint {
    private static final int SKY = 0xFF5CCBFF;
    /** États de rendu des mobs à teinter ; ils peuvent resservir pour un autre mob, donc remis à jour à chaque image. */
    private static final Map<Object, Boolean> STATES = Collections.synchronizedMap(new WeakHashMap<>());
    /** Le mob en train d'être dessiné est à teinter. */
    private static boolean on;

    private MobTint() {}

    public static void mark(Object state, boolean tinted) {
        if (tinted) STATES.put(state, true);
        else if (!STATES.isEmpty()) STATES.remove(state);
    }

    public static boolean begin(Object state) {
        boolean before = on;
        on = !STATES.isEmpty() && STATES.containsKey(state);
        return before;
    }

    public static void end(boolean before) {
        on = before;
    }

    public static int apply(int tint) {
        return on ? multiply(tint, SKY) : tint;
    }

    static int multiply(int a, int b) {
        int out = 0;
        for (int s = 0; s < 32; s += 8) out |= (a >>> s & 255) * (b >>> s & 255) / 255 << s;
        return out;
    }
}

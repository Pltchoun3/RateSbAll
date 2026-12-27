package fr.rate;

import fr.rate.core.SackParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lit l'info-bulle d'un message "[Sacks] +X items, -Y items." et passe au tracker seulement les vrais drops.
 * N'est PAS un drop :
 * <ul>
 *   <li>un objet ajouté pendant que tu manipules un sack (menu « … Sack » ouvert) ;</li>
 *   <li>un objet qui vient de quitter ton inventaire (tu l'as rangé) ;</li>
 *   <li>un objet que tu avais sorti du sack et qui y retourne (jusqu'à la quantité sortie, pendant 10 min) ;</li>
 *   <li>la part d'un objet à la fois ajouté et retiré dans le même message.</li>
 * </ul>
 */
final class SackReader {
    private static final java.util.regex.Pattern WINDOW = java.util.regex.Pattern.compile("Last (\\d+)s");
    /** Quantités sorties des sacks récemment : objet → {quantité, heure}. */
    private static final Map<String, long[]> TAKEN_OUT = new HashMap<>();
    /** Dernière fois qu'un menu de sack était ouvert. */
    private static long lastSackMenu;
    /** Dernière fois qu'un menu ou un coffre (autre que ton inventaire) était ouvert. */
    private static long lastMenu;

    private SackReader() {}

    /** Appelé toutes les 10 ticks : note si un menu de sack est ouvert. */
    static void tick(Minecraft mc) {
        try {
            if (RateHud.inChest(mc)) lastMenu = System.currentTimeMillis();
            if (mc.gui.screen() instanceof AbstractContainerScreen<?> s) {
                String title = s.getTitle().getString();
                fr.rate.core.DyeChat.onTitle(title, System.currentTimeMillis());
                if (title.contains("Sack")) lastSackMenu = System.currentTimeMillis();
            }
        } catch (Throwable ignored) {
            // pas d'écran
        }
    }

    static synchronized void read(Component message, long now) {
        String plain = message.getString();
        if (!SackParser.isSackMessage(plain)) return;
        StringBuilder hover = new StringBuilder();
        collect(message, hover, new java.util.HashSet<>(), 0);
        if (hover.isEmpty()) return;
        SackParser.Changes ch = SackParser.parse(hover.toString());

        java.util.Set<String> packed = SackParser.compacted(ch);

        // sorties du sack : retenues pour ne pas compter leur retour
        for (Map.Entry<String, Long> e : ch.removed().entrySet()) {
            // « -12 Whale Bait (Bait Sack) » = appâts consommés par la canne, pas sortis à la main
            if (e.getKey().endsWith(" Bait") || packed.contains(e.getKey())) continue;
            long[] t = TAKEN_OUT.computeIfAbsent(e.getKey(), k -> new long[2]);
            if (now - t[1] > 600_000L) t[0] = 0;
            t[0] += e.getValue();
            t[1] = now;
        }
        java.util.regex.Matcher w = WINDOW.matcher(plain);
        long window = ((w.find() ? Long.parseLong(w.group(1)) : 30) + 3) * 1000L;
        long at = now - (window - 3000) / 2; // le milieu de la période résumée : c'est là que l'essentiel a été ramassé
        if (now - lastSackMenu < window) { // tu manipulais un sack : rien n'est un drop
            if (!ch.added().isEmpty()) DropLog.write("IGNORÉ  [Sacks] " + ch.added() + " : menu de sack ouvert");
            return;
        }

        Map<String, Long> drops = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : ch.added().entrySet()) {
            String item = e.getKey();
            long n = e.getValue();
            boolean pack = packed.contains(item);
            long sameMsg = pack ? 0 : ch.removed().getOrDefault(item, 0L);
            long fromInv = InventoryWatch.removedSince(item, now - window);
            n -= sameMsg + fromInv;
            long back = 0;
            long[] t = TAKEN_OUT.get(item);
            if (t != null && t[0] > 0 && now - t[1] <= 600_000L && n > 0) {
                back = Math.min(n, t[0]);
                t[0] -= back;
                n -= back;
            }
            if (sameMsg + fromInv + back > 0) {
                DropLog.write("IGNORÉ  [Sacks] +" + e.getValue() + " " + item + " : " + (sameMsg > 0 ? sameMsg + " retiré(s) dans le même message " : "")
                        + (fromInv > 0 ? fromInv + " venu(s) de ton inventaire " : "") + (back > 0 ? back + " ressorti(s) puis remis " : ""));
            }
            if (n > 0) drops.put(item, n);
        }
        if (!drops.isEmpty()) RateMod.tracker.onSackItems(drops, now, now - lastMenu > window, at);
        for (String raw : packed) RateMod.tracker.onSackCompacted(raw, ch.removed().get(raw), now, at);
    }

    /** La même info-bulle peut être posée sur plusieurs morceaux du message : on ne la lit qu'une fois. */
    private static void collect(Component c, StringBuilder out, java.util.Set<String> seen, int depth) {
        if (depth > 8) return;
        HoverEvent ev = c.getStyle().getHoverEvent();
        if (ev != null) {
            String text = hoverText(ev);
            if (text != null && seen.add(text)) out.append(text).append('\n');
        }
        for (Component child : c.getSiblings()) collect(child, out, seen, depth + 1);
    }

    /** Texte d'une info-bulle (HoverEvent.ShowText). Réflexion : le nom de l'accesseur change selon les versions. */
    private static String hoverText(HoverEvent ev) {
        for (String m : new String[]{"value", "getValue", "text"}) {
            try {
                Object v = ev.getClass().getMethod(m).invoke(ev);
                if (v instanceof Component comp) return comp.getString();
            } catch (Throwable ignored) {
                // accesseur suivant
            }
        }
        return null;
    }
}

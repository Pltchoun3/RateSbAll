package fr.rate;

import fr.rate.core.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/**
 * Compte les lancers de canne : à chaque fois que le bouchon du joueur apparaît (champ « fishing » du joueur).
 * Les appâts consommés sont mesurés sur le stock du sac (aperçu d'Hypixel dans le slot 9, « Bait Remaining ») ;
 * sans aperçu, on estime un appât par lancer (celui du slot 9 ou celui vu sur le bouchon).
 * Lecture seule de l'état du jeu, aucune action automatique.
 */
final class CastDetector {
    private static final int BAIT_WINDOW_TICKS = 60; // l'appât apparaît quand le bouchon touche l'eau
    private static boolean hookWasOut;
    /** Bouchon du tick précédent : un nouveau bouchon = un nouveau lancer, même sans tick « sans bouchon » entre deux. */
    private static Object lastHook;
    private static java.lang.reflect.Field field;
    private static boolean broken;

    /** Le « !!! » de ce bouchon a déjà sonné. */
    private static boolean biteSignaled;
    private static int biteTick;

    /** Lancer en attente de l'appât. */
    private static long castAt;
    private static int waited = -1;
    private static Object hook;

    /** Ton bouchon, ou null si la ligne n'est pas lancée. */
    static Object currentHook() {
        return hookWasOut ? lastHook : null;
    }

    private CastDetector() {}

    /** Appelé à chaque tick. */
    static void tick(Minecraft mc) {
        if (broken || mc.player == null) {
            hookWasOut = false;
            return;
        }
        Object current;
        try {
            if (field == null) {
                Class<?> c = mc.player.getClass();
                while (c != null && field == null) {
                    try {
                        field = c.getDeclaredField("fishing");
                    } catch (NoSuchFieldException e) {
                        c = c.getSuperclass();
                    }
                }
                if (field == null) {
                    broken = true;
                    return;
                }
                field.setAccessible(true);
            }
            current = field.get(mc.player);
        } catch (Throwable t) {
            broken = true;
            return;
        }
        boolean out = current != null;
        if (hookWasOut && (!out || current != lastHook)) Sounds.alert("fishing.reel"); // ligne remontée
        if (out && (!hookWasOut || current != lastHook)) {
            Sounds.alert("fishing.cast");
            biteSignaled = false;
            if (waited >= 0) finish(null); // lancer précédent pas encore réglé
            castAt = System.currentTimeMillis();
            hook = current;
            waited = 0;
            String preview = previewBait(mc);
            if (preview != null) finish(preview);
        }
        hookWasOut = out;
        lastHook = current;

        // « !!! » au-dessus du bouchon : un poisson mord (affiché par Hypixel avec un armor stand)
        if (out && !biteSignaled && (++biteTick & 1) == 0 && biteNear(mc, current)) { // une fois sur deux ticks
            biteSignaled = true;
            Sounds.alert("fishing.bite");
        }

        if (waited >= 0) {
            String bait = baitNear(mc, current != null ? current : hook);
            if (bait != null) finish(bait);
            else if (++waited > BAIT_WINDOW_TICKS) finish(null);
        }
    }

    private static void finish(String bait) {
        // stock du sac lu : la consommation est comptée sur la baisse du stock, pas un appât par lancer
        RateMod.tracker.onCast(castAt, bait, STOCK.active(System.currentTimeMillis()));
        waited = -1;
        hook = null;
    }

    /** Aperçu d'appât d'Hypixel : l'objet du slot 9 de la hotbar quand c'est un appât, sinon null. */
    static String previewBait(Minecraft mc) {
        ItemStack st = slot9(mc);
        if (st == null) return null;
        String name = fr.rate.core.Tracker.clean(st.getHoverName().getString());
        return name.endsWith(" Bait") ? name : null;
    }

    private static ItemStack slot9(Minecraft mc) {
        try {
            ItemStack st = mc.player.getInventory().getItem(8);
            return st == null || st.isEmpty() ? null : st;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Stock du sac d'appâts, lu dans l'aperçu du slot 9 (« Bait Remaining: N »). */
    static final fr.rate.core.BaitStock STOCK = new fr.rate.core.BaitStock();

    /**
     * Une fois par seconde : lit le stock d'appâts de l'aperçu ; s'il a baissé, ce sont des appâts vraiment consommés
     * (un lancer n'en consomme pas toujours). Rien n'est compté pendant qu'un menu est ouvert (appâts déplacés à la main).
     */
    static void updateBaitLine(Minecraft mc) {
        if (mc.player == null) return;
        ItemStack st = slot9(mc);
        String bait = previewBait(mc);
        long rem = -1;
        if (bait != null) {
            try {
                net.minecraft.world.item.component.ItemLore lore = st.get(net.minecraft.core.component.DataComponents.LORE);
                if (lore != null) {
                    java.util.List<String> lines = new java.util.ArrayList<>();
                    for (net.minecraft.network.chat.Component c : lore.lines()) lines.add(c.getString());
                    rem = fr.rate.core.BaitStock.parseRemaining(lines);
                }
            } catch (Throwable ignored) {
            }
        }
        long now = System.currentTimeMillis();
        int used = STOCK.update(bait, rem, mc.gui.screen() != null, now);
        if (used > 0) {
            RateMod.tracker.onBaitUsed(now, bait, used);
            DropLog.write("APPÂT consommé : " + used + "x " + bait + Lang.t(" (reste ") + rem + ")");
        }
        fr.rate.core.Stats.baitLine = bait == null ? null : bait + (rem >= 0 ? Lang.t(" · reste ") + rem : "");
    }

    private static boolean biteNear(Minecraft mc, Object hookEntity) {
        double[] hp = EntityScan.pos(hookEntity);
        if (hp == null) return false;
        for (Object e : EntityScan.entities(mc)) {
            if (!EntityScan.isArmorStand(e)) continue;
            double[] p = EntityScan.pos(e);
            if (p == null || EntityScan.dist2(p, hp) > 9) continue;
            String n = EntityScan.name(e);
            if (n != null && n.contains("!!!")) return true;
        }
        return false;
    }

    /** Appât (objet « … Bait ») qui flotte près du bouchon, ou null. */
    private static String baitNear(Minecraft mc, Object hookEntity) {
        double[] hp = EntityScan.pos(hookEntity);
        if (hp == null) return null;
        for (Object e : EntityScan.entities(mc)) {
            ItemStack st = EntityScan.item(e);
            if (st == null || st.isEmpty()) continue;
            double[] p = EntityScan.pos(e);
            if (p == null || EntityScan.dist2(p, hp) > 9) continue;
            String name = fr.rate.core.Tracker.clean(st.getHoverName().getString());
            if (name.endsWith(" Bait")) return name;
        }
        return null;
    }
}

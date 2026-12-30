package fr.rate;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Garde l'historique du contenu de ton inventaire (une photo par demi-seconde, sur une minute).
 * Sert à reconnaître les objets que TU ranges dans un sack (ils quittent l'inventaire) : ce ne sont pas des drops.
 */
final class InventoryWatch {
    private record Snap(long time, Map<String, Integer> counts) {}

    private static final ArrayDeque<Snap> SNAPS = new ArrayDeque<>();
    /** Loot de pêche qui arrive dans l'inventaire sans message (Water Hydra Head…). */
    static final fr.rate.core.PickupWatch PICKUPS = new fr.rate.core.PickupWatch();

    private static final fr.rate.core.ShurikenWatch SHURIKENS = new fr.rate.core.ShurikenWatch();

    private InventoryWatch() {}

    /** Appelé toutes les 10 ticks. */
    static synchronized void tick(Minecraft mc) {
        if (mc.player == null) return;
        Map<String, Integer> counts = new HashMap<>();
        try {
            var inv = mc.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack st = inv.getItem(i);
                if (st == null || st.isEmpty()) continue;
                counts.merge(fr.rate.core.Tracker.clean(st.getHoverName().getString()), st.getCount(), Integer::sum);
            }
        } catch (Throwable ignored) {
            return;
        }
        long now = System.currentTimeMillis();
        SNAPS.addLast(new Snap(now, counts));
        while (!SNAPS.isEmpty() && now - SNAPS.peekFirst().time() > 60_000L) SNAPS.removeFirst();

        Object screen = mc.gui.screen();
        boolean container = screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>;
        boolean own = RateHud.isInventory(screen);
        Map<String, Long> got = PICKUPS.update(counts, fr.rate.core.FishingData.get().silent, container && !own, own, mc.level, now);
        if (!got.isEmpty()) RateMod.tracker.onPickup(got, now);
        int thrown = SHURIKENS.update(counts.getOrDefault(fr.rate.core.Costs.SHURIKEN, 0), counts.isEmpty(), container, mc.level, now);
        if (thrown > 0) {
            MobWatch.thrownAt = System.currentTimeMillis();
            RateMod.tracker.onShuriken(now, thrown);
            DropLog.write("SHURIKEN  x" + thrown);
        }
    }

    /** Combien de cet objet a quitté l'inventaire depuis {@code since} (plus haut niveau atteint − niveau actuel). */
    static synchronized long removedSince(String item, long since) {
        if (SNAPS.isEmpty()) return 0;
        int max = 0;
        for (Snap s : SNAPS) if (s.time() >= since) max = Math.max(max, s.counts().getOrDefault(item, 0));
        int now = SNAPS.peekLast().counts().getOrDefault(item, 0);
        return Math.max(0, max - now);
    }
}

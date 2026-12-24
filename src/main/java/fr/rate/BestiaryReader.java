package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.DyeTracking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Quand un menu du jeu est ouvert (ex. Bestiary → Mythological Creatures), lit les kills
 * des mobs Diana dans la description des objets ("Kills: 1,234").
 */
final class BestiaryReader {
    private static Object lastScreen;
    private static String lastSignature = "";

    private BestiaryReader() {}

    static void scan(Minecraft mc) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            lastScreen = null;
            return;
        }
        Map<String, Long> read = new HashMap<>();
        for (Slot slot : screen.getMenu().slots) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) continue;
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore == null) continue;
            List<String> lines = new ArrayList<>();
            for (Component c : lore.lines()) lines.add(c.getString());
            Map.Entry<String, Long> e = DyeTracking.parseBestiaryItem(stack.getHoverName().getString(), lines);
            if (e != null) read.put(e.getKey(), e.getValue());
        }
        if (read.isEmpty()) return;
        String signature = read.toString();
        if (screen == lastScreen && signature.equals(lastSignature)) return; // déjà lu
        lastScreen = screen;
        lastSignature = signature;

        boolean changed = DyeTracking.recordBestiary(read, DyeTracking.rateTotals(allSessions(), RateMod.config), RateMod.config,
                System.currentTimeMillis());
        if (changed) {
            RateMod.saveConfig();
            if (mc.player != null) {
                long total = 0;
                for (long v : read.values()) total += v;
                mc.player.sendSystemMessage(RateMod.msg(Lang.t("Bestiary lu : §f") + read.size() + Lang.t(" mobs Diana, ")
                        + total + Lang.t(" kills §7(utilisés pour le HUD des dyes)")));
            }
        }
    }

    private static List<fr.rate.core.Session> allSessions() {
        List<fr.rate.core.Session> all = new ArrayList<>(RateMod.history.all());
        all.addAll(RateMod.tracker.openSessions());
        return all;
    }
}

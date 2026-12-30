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
 * des mobs qui donnent une dye dans la description des objets ("Kills: 1,234").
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
        String title = screen.getTitle().getString();
        boolean logbook = fr.rate.core.Visitors.isLogbook(title);
        int newVisits = 0;
        Map<String, Long> read = new HashMap<>();
        Map<String, Integer> boosts = new java.util.LinkedHashMap<>();
        int boostYear = 0;
        for (Slot slot : screen.getMenu().slots) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) continue;
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore == null) continue;
            List<String> lines = new ArrayList<>();
            for (Component c : lore.lines()) lines.add(c.getString());
            Map.Entry<String, Long> e = DyeTracking.parseBestiaryItem(stack.getHoverName().getString(), lines);
            if (e != null) read.put(e.getKey(), e.getValue());
            String name = stack.getHoverName().getString();
            if (fr.rate.core.RngMeter.fromMenu(title, name, lines, RateMod.config, System.currentTimeMillis())) RateMod.saveConfig();
            int[] boost = fr.rate.core.Vincent.item(lines); // menu de Vincent : dyes boostées de l'année
            if (boost != null) {
                boosts.put(fr.rate.core.Tracker.clean(name), boost[0]);
                boostYear = boost[1];
            }
            if (!logbook && !name.equals(title)) continue; // menu d'un visiteur : son objet porte le même nom que le menu
            fr.rate.core.Visitors.Visit v = fr.rate.core.Visitors.parse(name, lines);
            if (v != null && fr.rate.core.Visitors.record(v, RateMod.config)) newVisits++;
        }
        if (boosts.size() == 3 && fr.rate.core.Vincent.fromGame(RateMod.config, boosts, boostYear)) RateMod.saveConfig();
        if (newVisits > 0) {
            RateMod.saveConfig();
            if (logbook && mc.player != null) {
                long all = 0;
                for (long n : RateMod.config.visitorVisits.values()) all += n;
                mc.player.sendSystemMessage(RateMod.msg(Lang.t("Logbook lu : §f") + all + Lang.t(" visites §7(utilisées pour la Brass Dye)")));
            }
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
                mc.player.sendSystemMessage(RateMod.msg(Lang.t("Bestiary lu : §f") + read.size() + Lang.t(" mobs, ")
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

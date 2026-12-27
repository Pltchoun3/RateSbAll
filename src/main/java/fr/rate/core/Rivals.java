package fr.rate.core;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Ce que d'autres mods font déjà comme Rate, rangé par catégorie, pour pouvoir le couper chez eux.
 * Rien n'est coupé sans un clic ; {@link OtherMods#apply} écrit les choix dans leurs réglages au lancement suivant.
 */
public final class Rivals {
    private Rivals() {}

    public static final String DIANA = "diana", SLAYER = "slayer", FISHING = "fishing", MINING = "mining", MINIONS = "minions", DYES = "dyes", SOUNDS = "sounds";
    public static final List<String> CATEGORIES = List.of(DIANA, SLAYER, FISHING, MINING, MINIONS, DYES, SOUNDS);

    /** Le même réglage chez un mod. Un chemin est un booléen, ou « chemin=VALEUR » pour un choix dont VALEUR veut dire éteint. */
    public record In(String mod, List<String> paths) {
        /** Clés gardées dans {@link RateConfig#modOff}. */
        public List<String> keys() {
            return paths.stream().map(p -> mod + ":" + p).toList();
        }
    }

    /** @param rate ce que Rate affiche à la place */
    public record Dup(String category, String label, String rate, List<In> in) {}

    private static In in(String mod, String... paths) {
        return new In(mod, List.of(paths));
    }

    private static final String SH = "skyhanni", SB = "skyblocker", SO = "skyocean", SS = "skysoft", CS = "cariboustonks", FE = "feesh", RFU = "rfu", SBO = "sbo";

    public static final List<Dup> ALL = List.of(
            new Dup(DIANA, "Profit et loot", "HUD Diana de Rate", List.of(
                    in(SH, "event.diana.dianaProfitTracker.enabled"), in(SBO, "Trackers.lootTracker=off"), in(SS, "loot.profitTrackers.mythologicalRitual.enabled"))),
            new Dup(DIANA, "Compteur de mobs", "HUD Diana, colonne des mobs", List.of(
                    in(SH, "event.diana.mythologicalMobtracker.enabled"), in(SBO, "Trackers.mobTracker=off", "Trackers.statsTracker"))),

            new Dup(SLAYER, "Profit des slayers", "HUD Slayer de Rate", List.of(
                    in(SH, "slayer.itemProfitTracker.enabled"),
                    in(SS, "loot.profitTrackers.zombie.enabled", "loot.profitTrackers.spider.enabled", "loot.profitTrackers.wolf.enabled",
                            "loot.profitTrackers.enderman.enabled", "loot.profitTrackers.blaze.enabled", "loot.profitTrackers.vampire.enabled"))),
            new Dup(SLAYER, "Stats de session", "HUD Slayer : boss/h et temps", List.of(in(CS, "slayer.statsHud.enabled"))),

            new Dup(SLAYER, "Vie et temps du boss", "Aide pendant le boss", List.of(
                    in(SB, "slayers.enableHud", "slayers.displayBossbar", "slayers.slainTime"), in(SH, "slayer.slayerTimeMessages.timeToKill"), in(SS, "slayer.timeToKill.enabled"))),
            new Dup(SLAYER, "Alertes boss et mini-boss", "Alertes à l'écran", List.of(
                    in(SB, "slayers.bossSpawnAlert", "slayers.miniBossSpawnAlert"), in(SH, "slayer.slayerBossWarning.enabled"), in(CS, "slayer.bossSpawnAlert", "slayer.minibossSpawnAlert"), in(SS, "slayer.alerts.bossAlerts.enabled", "slayer.alerts.minibossAlert"))),
            new Dup(SLAYER, "Boss et mini-boss entourés", "Contours de Rate", List.of(
                    in(CS, "slayer.highlightBoss", "slayer.highlightMiniboss"), in(SO, "slayer.highlightOwnBoss", "slayer.highlightMini"), in(SS, "slayer.targetHighlighting.enabled"), in(SH, "slayer.slayerMinibossHighlight"))),
            new Dup(SLAYER, "Aide Inferno", "Bouclier, dague, pilier, feu au sol", List.of(
                    in(SH, "slayer.blazes.hellion.coloredMobs", "slayer.blazes.hellion.daggers", "slayer.blazes.firePitsWarning", "slayer.blazes.firePillarDisplay"), in(SB, "slayers.blazeSlayer.attunementHighlights"), in(SO, "slayer.enableBlazeHighlight"))),
            new Dup(SLAYER, "Aide Sven V", "Loup possédé et Bloodfrenzy", List.of(
                    in(SH, "slayer.wolf.highlight", "slayer.wolf.bloodfrenzyDisplay", "slayer.wolf.bloodfrenzyAlert"), in(CS, "slayer.svenBoss.alphaChiefSolver"))),
            new Dup(SLAYER, "Aide Voidgloom", "Laser, Yang Glyph, Nukekubi", List.of(
                    in(SH, "slayer.endermen.beacon.highlightBeacon", "slayer.endermen.beacon.showWarning", "slayer.endermen.beacon.showLine", "slayer.endermen.highlightNukekebi", "slayer.endermen.drawLineToNukekebi"),
                    in(SB, "slayers.endermanSlayer.enableYangGlyphsNotification", "slayers.endermanSlayer.highlightBeacons", "slayers.endermanSlayer.highlightNukekubiHeads", "slayers.endermanSlayer.lazerTimer"))),
            new Dup(SLAYER, "Aide Tarantula", "Œufs et petits", List.of(in(SH, "slayer.spider.highlightEggSacs"), in(CS, "slayer.tarantulaBoss.highlightBossEggs"))),
            new Dup(SLAYER, "Aide Riftstalker", "Twinclaws, Mania, Steak", List.of(
                    in(SH, "slayer.vampire.boss.steakAlert", "slayer.vampire.boss.twinClawsTitle"), in(SB, "slayers.vampireSlayer.enableHolyIceIndicator", "slayers.vampireSlayer.enableManiaIndicator", "slayers.vampireSlayer.enableSteakStakeIndicator"))),

            new Dup(FISHING, "Compteur de sea creatures", "HUD Fishing, colonne des mobs", List.of(
                    in(SH, "fishing.seaCreatureTracker.enabled"),
                    in(FE, "Overlays.seaCreaturesTrackerOverlay", "Overlays.jerryWorkshopTrackerOverlay", "Overlays.bayouTrackerOverlay", "Overlays.waterHotspotsTrackerOverlay",
                            "Overlays.crimsonIsleTrackerOverlay", "Overlays.galateaWaterTrackerOverlay", "Overlays.torrhusCanyonTrackerOverlay",
                            "Overlays.lotusAtollTrackerOverlay", "Overlays.hubTrackerOverlay"),
                    in(RFU, "Sea Creatures.rareScDisplay"))),
            new Dup(FISHING, "Profit de pêche", "HUD Fishing, profit net", List.of(
                    in(SH, "fishing.fishingProfitTracker.enabled"), in(FE, "Overlays.fishingProfitTrackerOverlay"), in(SS, "loot.profitTrackers.fishing.enabled"))),
            new Dup(FISHING, "Rythme de pêche (SC/h)", "HUD Fishing, SC/h", List.of(
                    in(FE, "Overlays.efficiencyTrackerOverlay"), in(RFU, "General Fishing.fishTrackingDisplay"))),
            new Dup(FISHING, "Alerte de gros mob", "Alerte de la party et sons par rareté", List.of(
                    in(SH, "fishing.rareCatches.alertOwnCatches", "fishing.rareCatches.alertOtherCatches"), in(FE, "Alerts.alertOnRareSeaCreatures"),
                    in(RFU, "Sea Creatures.rareSc.enabled"), in(CS, "fishing.rareSeaCreatureWarning"))),
            new Dup(FISHING, "Barres de vie des mobs", "HUD des barres de vie", List.of(
                    in(SH, "fishing.healthDisplay.enabled"), in(FE, "Overlays.seaCreaturesHpOverlay"), in(RFU, "Sea Creatures.bossHealthBars"))),
            new Dup(FISHING, "Portée du lootshare", "Contour et compteur lootshare", List.of(
                    in(SH, "fishing.lootshareRange"), in(RFU, "Sea Creatures.lootshareRange"))),

            new Dup(MINING, "Profit de minage", "HUD Mining de Rate", List.of(
                    in(SH, "mining.gemstoneMoneyPerHour.enabled"), in(SS, "loot.profitTrackers.mining.enabled"))),
            new Dup(MINING, "Profit des corpses", "HUD Corpses de Rate", List.of(
                    in(SH, "mining.glaciteMineshaft.corpseTracker.enabled"), in(SB, "mining.glacite.enableCorpseProfitTracker"))),
            new Dup(MINING, "Position des corpses", "Boîtes de couleur", List.of(
                    in(SB, "mining.glacite.enableCorpseFinder"), in(SO, "mining.mineshaft.corpseWaypoint"), in(CS, "mining.mineshaft.corpseFinder"),
                    in(SH, "mining.glaciteMineshaft.waypointsConfig.types.foundCorpse"))),
            new Dup(MINING, "Pity du mineshaft", "HUD : pity et dernier mineshaft", List.of(
                    in(SH, "mining.mineshaftPityDisplay.enabled"), in(SO, "mining.mineshaft.mineshaftFoundPity"), in(CS, "uiAndVisuals.tabListWidget.pity"))),
            new Dup(MINING, "Alertes (mineshaft, goblin, cold…)", "Alertes à l'écran", List.of(
                    in(SH, "mining.notifications.enabled"), in(SO, "mining.mineshaft.shaftAnnouncement"))),
            new Dup(MINING, "Commissions", "HUD et lieux des commissions", List.of(
                    in(SB, "mining.commissionWaypoints.mode=OFF"), in(CS, "uiAndVisuals.tabListWidget.commissions"))),
            new Dup(MINING, "Événements de minage", "HUD : événement de ton serveur", List.of(in(SH, "mining.miningEvent.enabled"))),
            new Dup(MINING, "Capacité de la pioche", "HUD : capacité prête", List.of(
                    in(SS, "mining.abilityCooldown.enabled"), in(CS, "uiAndVisuals.tabListWidget.pickaxeAbility"))),
            new Dup(MINING, "Fetchur et Puzzler", "Aides de Rate", List.of(
                    in(SB, "mining.dwarvenMines.solveFetchur", "mining.dwarvenMines.solvePuzzler"), in(SO, "mining.fetchurHelper", "mining.puzzlerSolver"))),

            new Dup(MINIONS, "Profit de l'entonnoir", "HUD du menu de minion", List.of(in(SH, "misc.minions.hopperProfitDisplay"))),
            new Dup(MINIONS, "Profit des Inferno", "Calcul et stats par type", List.of(in(SH, "misc.minions.infernoProfitTracker.enabled"))),

            new Dup(DYES, "Dyes boostées", "Bonus de Vincent automatique", List.of(in(RFU, "Other.dyeDisplay"))),
            new Dup(DYES, "Temps estimé des dyes", "HUD et écran des dyes", List.of(in("dyeaddons", "Dyes.dyeEtaToggle"))),

            new Dup(SOUNDS, "Gestionnaire de sons", "Cet écran des sons", List.of(in("enhancedsoundcontrol", "modEnabled"))));

    public enum State {
        /** Actif chez l'autre mod. */
        ON,
        /** Coupé par Rate (ou le sera au prochain lancement). */
        CUT,
        /** Déjà éteint dans ses propres réglages. */
        OFF
    }

    /** Valeur actuelle des réglages dans les fichiers des mods installés : « mod:chemin » → allumé ? */
    public static Map<String, Boolean> read(Path configDir, Predicate<String> installed) {
        Map<String, Boolean> out = new HashMap<>();
        Map<String, Set<String>> cut = Map.of();
        try {
            cut = OtherMods.readCut(configDir.resolve("rate").resolve("other_mods.json"));
        } catch (Exception e) {
            // illisible : on s'en tient aux fichiers des mods
        }
        for (OtherMods.Mod m : OtherMods.MODS) {
            if (!installed.test(m.id())) continue;
            Map<String, String> want = new HashMap<>(); // chemin → valeur « éteint »
            for (Dup d : ALL) for (In i : d.in()) if (i.mod().equals(m.id())) for (String p : i.paths()) want.put(OtherMods.path(p), OtherMods.offValue(p));
            Path f = configDir.resolve(m.file());
            if (want.isEmpty() || !Files.isRegularFile(f)) continue;
            Map<String, Boolean> mine = new HashMap<>();
            try {
                OtherMods.edit(Files.readString(f, StandardCharsets.UTF_8), (path, value) -> {
                    String off = want.get(path);
                    if (off != null) mine.put(m.id() + ":" + (off.equals("false") ? path : path + "=" + off.substring(1, off.length() - 1)), !value.equals(off));
                    return null;
                });
            } catch (Exception e) {
                continue; // fichier illisible : on ne propose rien pour ce mod
            }
            // éteint par Rate lui-même : la vraie valeur, celle que Rate remettra, est « allumé »
            for (String spec : cut.getOrDefault(m.id(), Set.of())) for (String k : mine.keySet().toArray(String[]::new))
                if (OtherMods.path(k).equals(m.id() + ":" + OtherMods.path(spec))) mine.put(k, true);
            out.putAll(mine);
        }
        return out;
    }

    /** @return null si ce mod n'est pas installé ou n'a pas ce réglage */
    public static State state(In in, Map<String, Boolean> values, Set<String> off) {
        boolean known = false, on = false, cut = false;
        for (String k : in.keys()) {
            Boolean v = values.get(k);
            if (v == null) continue;
            known = true;
            if (off.contains(k)) cut = true;
            else if (v) on = true;
        }
        return !known ? null : on ? State.ON : cut ? State.CUT : State.OFF;
    }

    /** Les doublons d'une catégorie présents chez les mods installés. */
    public static Map<Dup, Map<In, State>> of(String category, Map<String, Boolean> values, Set<String> off) {
        Map<Dup, Map<In, State>> out = new LinkedHashMap<>();
        for (Dup d : ALL) {
            if (!d.category().equals(category)) continue;
            Map<In, State> row = new LinkedHashMap<>();
            for (In i : d.in()) {
                State s = state(i, values, off);
                if (s != null) row.put(i, s);
            }
            if (!row.isEmpty()) out.put(d, row);
        }
        return out;
    }

    /** Coupe ce qui est allumé (un réglage déjà éteint par toi n'est pas noté : il ne sera jamais rallumé par Rate). */
    public static void cut(In in, Map<String, Boolean> values, Set<String> off) {
        for (String k : in.keys()) if (Boolean.TRUE.equals(values.get(k))) off.add(k);
    }

    public static void restore(In in, Set<String> off) {
        in.keys().forEach(off::remove);
    }

    /** Réglages à couper d'un mod, parmi les choix enregistrés ; tout ce qui n'est pas dans la liste de Rate est ignoré. */
    static List<String> chosen(String mod, Set<String> off) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Dup d : ALL) for (In i : d.in()) if (i.mod().equals(mod)) for (String p : i.paths()) if (off.contains(mod + ":" + p) && seen.add(p)) out.add(p);
        return out;
    }
}

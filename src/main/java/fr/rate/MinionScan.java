package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.MinionBook;
import fr.rate.core.MinionData;
import fr.rate.core.MinionEstimate;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Une fois par seconde sur une île : repère les minions (armor stands portant une tête de minion connue),
 * met à jour la liste des minions de ton île et prépare le HUD des minions proches. Lecture seule.
 * Un petit armor stand à tête dont la texture n'est pas connue (skin de minion…) compte comme « non reconnu »
 * jusqu'à ce que tu ouvres son menu une fois.
 */
final class MinionScan {
    /** Type d'un minion vu mais pas encore reconnu. */
    static final String UNKNOWN = "?";

    /** Un minion vu au dernier scan. */
    record Seen(String key, String type, int tier, double dist) {}

    /** Ligne du HUD : type, nombre, tier le plus haut, profit par jour. */
    record Group(String type, int count, int maxTier, double netPerDay, boolean measured, boolean known, int full, String tiers) {}

    static volatile List<Seen> nearby = List.of();
    static volatile List<Group> groups = List.of();
    static volatile double totalNet, totalFuel;
    static volatile boolean anyEstimate;
    /** État du dernier scan, affiché dans le menu des minions (diagnostic). */
    static volatile String status = Lang.t("pas encore de scan");
    /** « Minions: 25/26 » lu dans la liste Tab de ton île : {posés, maximum}, ou null. */
    static volatile int[] tab;
    private static int scans;

    private MinionScan() {}

    /** 2 = ton île (« Your Island » au scoreboard), 1 = une île privée ou scoreboard illisible, 0 = ailleurs. */
    static int islandState() {
        List<String> lines = ScoreboardReader.lastLines;
        if (lines.isEmpty()) return 1;
        for (String l : lines) if (l.contains("Your Island")) return 2;
        for (String l : lines) if (l.contains("Private Island")) return 1;
        return 0;
    }

    static void scan(Minecraft mc, long now) {
        int state = mc.player == null ? 0 : islandState();
        if (state == 0) {
            nearby = List.of();
            groups = List.of();
            status = Lang.t("pas sur ton île (zone lue : ") + ScoreboardReader.area + ")";
            return;
        }
        boolean own = state == 2;
        int[] t = EntityScan.tabMinions(mc);
        if (t != null || own) tab = t;
        double[] me = EntityScan.pos(mc.player);
        if (me == null) return;
        List<Seen> found = new ArrayList<>();
        Set<String> heads = new HashSet<>(); // tous les armor stands à tête (minions avec un skin compris)
        Map<String, Integer> unknownTextures = new LinkedHashMap<>();
        int stands = 0, recognized = 0, unknown = 0;
        for (Object e : EntityScan.entities(mc)) {
            if (!EntityScan.isArmorStand(e)) continue;
            stands++;
            ItemStack head = EntityScan.head(e);
            if (head == null) continue;
            double[] p = EntityScan.pos(e);
            if (p == null) continue;
            String key = MinionBook.key(p[0], p[1], p[2]);
            heads.add(key);
            String hash = HeadTexture.hash(head);
            MinionData.Ref r = MinionData.byTexture(hash);
            double d = Math.sqrt(EntityScan.dist2(p, me));
            MinionBook.Minion known = RateMod.minions.minion(key);
            if (r != null) {
                recognized++;
                found.add(new Seen(key, r.type(), r.tier(), d));
                if (own) RateMod.minions.seen(key, r.type(), r.tier(), now);
            } else if (known != null) { // minion avec un skin, déjà ouvert une fois
                recognized++;
                found.add(new Seen(key, known.type, known.tier, d));
                if (own) RateMod.minions.seen(key, known.type, known.tier, now);
            } else if (hash != null && EntityScan.isSmall(e)) {
                unknown++;
                found.add(new Seen(key, UNKNOWN, 0, d));
                unknownTextures.merge(hash == null ? "(texture illisible)" : hash, 1, Integer::sum);
            }
        }
        if (tab != null && recognized >= tab[0]) { // tous les minions de l'île sont reconnus : le reste est de la déco
            found.removeIf(x -> UNKNOWN.equals(x.type()));
            unknown = 0;
        }
        // minion connu tout près mais plus là : ramassé ou déplacé (son fichier de rates reste)
        if (own && !heads.isEmpty()) {
            for (MinionBook.Minion m : RateMod.minions.island()) {
                if (heads.contains(m.key)) continue;
                if (EntityScan.dist2(MinionBook.pos(m.key), me) <= 12 * 12) RateMod.minions.notSeen(m.key);
            }
        }
        int range = Math.max(4, RateMod.config.minionHudRange);
        List<Seen> near = new ArrayList<>();
        for (Seen s : found) if (s.dist() <= range) near.add(s);
        nearby = near;
        summarize(near, now);
        status = (own ? Lang.t("ton île ✓") : Lang.t("île privée")) + " · " + stands + " armor stands · " + heads.size() + Lang.t(" têtes · ")
                + recognized + " minions reconnus" + (unknown > 0 ? " · " + unknown + " non reconnus" : "")
                + (tab != null ? " · Tab : " + tab[0] + "/" + tab[1] : "");
        if (scans++ % 30 == 0) dump(state, stands, heads.size(), recognized, unknown, unknownTextures, found);
    }

    /** Regroupe les minions proches par type, avec le profit estimé par jour. */
    private static void summarize(List<Seen> near, long now) {
        List<MinionBook.Minion> island = RateMod.minions.island();
        Map<String, MinionBook.Rates> rates = new HashMap<>();
        Map<String, int[]> counts = new LinkedHashMap<>(); // count, maxTier, full
        Map<String, double[]> money = new HashMap<>();      // net, measured?, known?
        Map<String, Map<Integer, Integer>> tiers = new HashMap<>();
        double net = 0, fuel = 0;
        boolean any = false;
        for (Seen s : near) {
            int[] c = counts.computeIfAbsent(s.type(), k -> new int[3]);
            c[0]++;
            c[1] = Math.max(c[1], s.tier());
            if (s.tier() > 0) tiers.computeIfAbsent(s.type(), k -> new java.util.TreeMap<>()).merge(s.tier(), 1, Integer::sum);
            double[] mo = money.computeIfAbsent(s.type(), k -> new double[3]);
            MinionBook.Minion m = RateMod.minions.minion(s.key());
            if (m == null || UNKNOWN.equals(s.type())) continue;
            MinionBook.Rates r = rates.computeIfAbsent(s.type(), t -> MinionBook.rates(RateMod.minions.ledger(t), RateMod.prices::price,
                    java.time.LocalDate.now().minusDays(30)));
            MinionEstimate.Est est = MinionEstimate.of(m, island, r, RateMod.config, RateMod.prices::price, RateMod::fuelPrice);
            if (est == null) continue;
            mo[0] += est.netPerDay();
            mo[1] = est.measured() ? 1 : 0;
            mo[2] = 1;
            net += est.netPerDay();
            fuel += est.fuelPerDay();
            any = true;
            if (MinionEstimate.hoursToFull(m, est.itemsPerDay(), now) == 0) c[2]++;
        }
        List<Group> out = new ArrayList<>();
        for (Map.Entry<String, int[]> e : counts.entrySet()) {
            double[] mo = money.get(e.getKey());
            out.add(new Group(e.getKey(), e.getValue()[0], e.getValue()[1], mo[0], mo[1] > 0, mo[2] > 0, e.getValue()[2],
                    MinionEstimate.tiers(tiers.getOrDefault(e.getKey(), Map.of()))));
        }
        out.sort((a, b) -> UNKNOWN.equals(a.type()) ? 1 : UNKNOWN.equals(b.type()) ? -1 : Double.compare(b.netPerDay(), a.netPerDay()));
        groups = out;
        totalNet = net;
        totalFuel = fuel;
        anyEstimate = any;
    }

    /** Diagnostic (config/rate/minion_scan.txt), toutes les 30 s : ce que le scan voit. */
    private static void dump(int state, int stands, int heads, int recognized, int unknown, Map<String, Integer> unknownTextures, List<Seen> found) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append(java.time.LocalDateTime.now().withNano(0)).append('\n');
            sb.append("État : ").append(state == 2 ? "ton île" : state == 1 ? "île privée / scoreboard illisible" : "ailleurs").append('\n');
            sb.append("Zone lue : ").append(ScoreboardReader.area).append('\n');
            sb.append("Scoreboard :\n");
            for (String l : ScoreboardReader.lastLines) sb.append("   ").append(l).append('\n');
            sb.append("Armor stands : ").append(stands).append(" · têtes : ").append(heads)
                    .append(" · reconnus : ").append(recognized).append(" · non reconnus : ").append(unknown).append('\n');
            Map<String, Integer> byType = new LinkedHashMap<>();
            for (Seen s : found) byType.merge(MinionData.label(s.type(), s.tier()), 1, Integer::sum);
            sb.append("Minions : ").append(byType).append('\n');
            if (!unknownTextures.isEmpty()) {
                sb.append("Textures non reconnues :\n");
                for (Map.Entry<String, Integer> e : unknownTextures.entrySet()) sb.append("   ").append(e.getKey()).append(" ×").append(e.getValue()).append('\n');
            }
            sb.append("Minions de l'île connus : ").append(RateMod.minions.island().size()).append('\n');
            java.nio.file.Files.writeString(RateMod.dir.resolve("minion_scan.txt"), sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // diagnostic seulement
        }
    }
}

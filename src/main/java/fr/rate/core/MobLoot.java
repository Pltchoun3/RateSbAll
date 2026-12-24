package fr.rate.core;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ce que donne chaque sea creature (dépôt NEU) et ce qu'on pêche sans créature : trésors, prises normales (wiki). */
public final class MobLoot {
    /** @param chance en %, sans magic find ; -1 si elle n'est pas connue */
    public record Drop(String item, int amount, double chance) {}

    public static final List<String> POOLS = List.of("OUTSTANDING", "GREAT", "GOOD", "NORMAL", "JUNK");

    private static Map<String, List<Drop>> mobs;
    private static final Map<String, Map<String, List<String>>> TREASURE = new LinkedHashMap<>();

    private MobLoot() {}

    private static synchronized Map<String, List<Drop>> mobs() {
        if (mobs != null) return mobs;
        Map<String, List<Drop>> out = new LinkedHashMap<>();
        try (var in = MobLoot.class.getResourceAsStream("/rate_mob_loot.json")) {
            JsonObject root = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
            for (var e : root.getAsJsonObject("mobs").entrySet()) {
                List<Drop> l = new ArrayList<>();
                for (var d : e.getValue().getAsJsonArray()) {
                    JsonArray a = d.getAsJsonArray();
                    l.add(new Drop(a.get(0).getAsString(), a.get(1).getAsInt(), a.get(2).getAsDouble()));
                }
                out.put(e.getKey(), l);
            }
            for (var e : root.getAsJsonObject("treasure").entrySet()) {
                Map<String, List<String>> pools = new LinkedHashMap<>();
                for (var p : e.getValue().getAsJsonObject().entrySet()) {
                    List<String> l = new ArrayList<>();
                    p.getValue().getAsJsonArray().forEach(i -> l.add(i.getAsString()));
                    pools.put(p.getKey(), l);
                }
                TREASURE.put(e.getKey(), pools);
            }
        } catch (Exception e) {
            System.err.println("[Rate] rate_mob_loot.json illisible : " + e);
        }
        return mobs = out;
    }

    /** Loot de cette créature ; vide si on ne le connaît pas. */
    public static List<Drop> of(String creature) {
        return mobs().getOrDefault(creature, List.of());
    }

    /** Objets de ce groupe de prises, pour ces lieux. */
    public static List<String> treasure(List<String> places, String pool) {
        mobs();
        Set<String> out = new LinkedHashSet<>();
        for (String p : places) out.addAll(TREASURE.getOrDefault(p, Map.of()).getOrDefault(pool, List.of()));
        return new ArrayList<>(out);
    }

    /** Sea creatures de ces lieux, de la plus rare à la plus commune, sans doublon. */
    public static List<FishingData.Creature> creatures(List<String> places, boolean onlyEvent) {
        Map<String, FishingData.Creature> out = new LinkedHashMap<>();
        for (FishingData.Location l : FishingData.get().locations) {
            if (!places.contains(l.id)) continue;
            for (FishingData.Creature c : l.creatures) if (!onlyEvent || c.event) out.putIfAbsent(c.name, c);
        }
        List<FishingData.Creature> list = new ArrayList<>(out.values());
        // à rareté égale : les créatures du lieu, puis celles des hotspots, puis celles du Spooky Festival
        list.sort(java.util.Comparator.comparingInt((FishingData.Creature c) -> -Stats.TIERS.indexOf(c.rarity))
                .thenComparingInt(c -> c.event ? 2 : c.hotspot ? 1 : 0));
        return list;
    }

    /** Créatures de cette liste qui donnent cet objet. */
    public static List<FishingData.Creature> givers(List<FishingData.Creature> list, String item) {
        List<FishingData.Creature> out = new ArrayList<>();
        for (FishingData.Creature c : list) if (of(c.name).stream().anyMatch(d -> d.item().equals(item))) out.add(c);
        return out;
    }

    /** Drops reçus qui ne viennent d'aucune créature ni d'aucune prise connue : affichés à part, jamais perdus. */
    public static List<String> others(Set<String> got, List<FishingData.Creature> list, List<String> places) {
        Set<String> known = new LinkedHashSet<>();
        for (FishingData.Creature c : list) for (Drop d : of(c.name)) known.add(d.item());
        for (String p : POOLS) known.addAll(treasure(places, p));
        List<String> out = new ArrayList<>();
        for (String i : got) if (!known.contains(i)) out.add(i);
        return out;
    }
}

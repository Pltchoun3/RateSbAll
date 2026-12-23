package fr.rate.core;

import com.google.gson.Gson;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Données de pêche embarquées (rate_fishing.json, tirées des dépôts SkyHanni et NEU) :
 * lieux de pêche, sea creatures de chaque lieu avec leur message de capture, et loot de chaque lieu.
 */
public final class FishingData {
    public static class Creature {
        public String name;
        public String message;
        public String rarity;
        /** Catégorie de dye : aq (Aquamarine), mag (Carmine), ice (Iceberg). */
        public String dye;
        public boolean hotspot;
        /** Créature d'événement (Spooky Festival) : pêchée partout, comptée dans le tracker du lieu où tu es. */
        public boolean event;
        /** Deuxième dye possible : mid (Midnight). */
        public String dye2;
    }

    public static class Location {
        public String id;
        public String name;
        /** water ou lava. */
        public String kind;
        public List<Creature> creatures = new ArrayList<>();
        public List<String> loot = new ArrayList<>();
    }

    public List<Location> locations = new ArrayList<>();
    /** Loot propre aux créatures du Spooky Festival. */
    public List<String> eventLoot = new ArrayList<>();
    public Map<String, String> ids = new LinkedHashMap<>();
    public List<String> baits = new ArrayList<>();
    /** Loot qui ne va dans aucun sack (équipement, pets, disques…) : suivi dans l'inventaire ({@link PickupWatch}). */
    public java.util.Set<String> silent = new java.util.LinkedHashSet<>();

    /** Tous les shards qu'on peut gagner en pêchant. */
    public java.util.Set<String> shards = new java.util.HashSet<>();

    private static FishingData instance;
    /** Message de capture exact → (lieu, créature). */
    private static Map<String, Object[]> byMessage;
    /** Nom de créature → (lieu, créature), pour les messages compacts "You caught a X!". */
    private static Map<String, Object[]> byName;

    private FishingData() {}

    public static synchronized FishingData get() {
        if (instance != null) return instance;
        FishingData d = null;
        try (var in = FishingData.class.getResourceAsStream("/rate_fishing.json")) {
            if (in != null) d = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), FishingData.class);
        } catch (Exception ignored) {
            // pas de données : pas de pêche
        }
        if (d == null) d = new FishingData();
        d.baits.removeIf(b -> b.startsWith("Box of"));
        byMessage = new HashMap<>();
        byName = new HashMap<>();
        for (Location l : d.locations) {
            for (Creature c : l.creatures) {
                byMessage.putIfAbsent(c.message, new Object[]{l, c});
                byName.putIfAbsent(c.name.toLowerCase(java.util.Locale.ROOT), new Object[]{l, c});
            }
        }
        instance = d;
        return d;
    }

    public Location location(String id) {
        for (Location l : locations) if (l.id.equals(id)) return l;
        return null;
    }

    /** {Location, Creature} pour ce message exact, ou null. */
    static Object[] byMessage(String msg) {
        get();
        return byMessage.get(msg);
    }

    /** {Location, Creature} pour ce nom, ou null. */
    static Object[] byName(String name) {
        get();
        return byName.get(name.toLowerCase(java.util.Locale.ROOT));
    }
}

package fr.rate.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Les 69 types de minions (dépôt NEU) : nom, temps entre deux actions et stockage par tier,
 * et la texture de tête de chaque tier (pour reconnaître les minions posés sur l'île).
 */
public final class MinionData {
    private MinionData() {}

    public record Tier(double seconds, int storage) {}

    public record Ref(String type, int tier) {}

    public static final class Type {
        public final String id;
        public final String name;
        final Map<Integer, Tier> tiers = new HashMap<>();

        Type(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public Tier tier(int t) {
            return tiers.get(t);
        }

        /** « Inferno » pour « Inferno Minion ». */
        public String shortName() {
            return name.endsWith(" Minion") ? name.substring(0, name.length() - 7) : name;
        }

        public int maxTier() {
            int m = 0;
            for (int t : tiers.keySet()) m = Math.max(m, t);
            return m;
        }
    }

    private static Map<String, Type> types;
    private static Map<String, Type> byName;
    private static Map<String, Ref> textures;

    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV", "XV"};
    /** « Inferno Minion XI » ou « Inferno Minion 11 » (titre du menu, nom de l'objet). */
    private static final Pattern TITLE = Pattern.compile("^(.+? Minion) ([IVX]{1,5}|\\d{1,2})$");

    private static synchronized void ensure() {
        if (types != null) return;
        types = new LinkedHashMap<>();
        byName = new HashMap<>();
        textures = new HashMap<>();
        try (InputStream in = MinionData.class.getResourceAsStream("/rate_minions.json")) {
            if (in != null) load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (Exception e) {
            System.err.println("[Rate] Données des minions illisibles : " + e);
        }
    }

    static synchronized void load(Reader r) {
        if (types == null) {
            types = new LinkedHashMap<>();
            byName = new HashMap<>();
            textures = new HashMap<>();
        }
        JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("types").entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            Type t = new Type(e.getKey(), o.get("name").getAsString());
            for (Map.Entry<String, JsonElement> te : o.getAsJsonObject("tiers").entrySet()) {
                JsonArray a = te.getValue().getAsJsonArray();
                double sec = a.get(0).isJsonNull() ? 0 : a.get(0).getAsDouble();
                int st = a.get(1).isJsonNull() ? 0 : a.get(1).getAsInt();
                t.tiers.put(Integer.parseInt(te.getKey()), new Tier(sec, st));
            }
            types.put(t.id, t);
            byName.put(t.name.toLowerCase(Locale.ROOT), t);
            byName.put(t.shortName().toLowerCase(Locale.ROOT), t);
        }
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("textures").entrySet()) {
            String[] p = e.getValue().getAsString().split(":");
            textures.put(e.getKey().toLowerCase(Locale.ROOT), new Ref(p[0], Integer.parseInt(p[1])));
        }
    }

    public static Type type(String id) {
        ensure();
        return id == null ? null : types.get(id);
    }

    /** « Inferno Minion » ou « Inferno ». */
    public static Type byName(String name) {
        ensure();
        return name == null ? null : byName.get(name.trim().toLowerCase(Locale.ROOT));
    }

    public static Collection<Type> all() {
        ensure();
        return types.values();
    }

    /** Minion (type, tier) dont la tête a cette texture (identifiant textures.minecraft.net), ou null. */
    public static Ref byTexture(String hash) {
        ensure();
        return hash == null ? null : textures.get(hash.toLowerCase(Locale.ROOT));
    }

    /** « Inferno Minion XI » → (INFERNO, 11) ; null si ce n'est pas un minion connu. */
    public static Ref parseTitle(String title) {
        if (title == null) return null;
        Matcher m = TITLE.matcher(Tracker.clean(title).trim());
        if (!m.matches()) return null;
        Type t = byName(m.group(1));
        if (t == null) return null;
        String n = m.group(2);
        int tier = Character.isDigit(n.charAt(0)) ? Integer.parseInt(n) : roman(n);
        return tier > 0 ? new Ref(t.id, tier) : null;
    }

    public static int roman(String s) {
        for (int i = 1; i < ROMAN.length; i++) if (ROMAN[i].equals(s)) return i;
        return 0;
    }

    public static String roman(int n) {
        return n > 0 && n < ROMAN.length ? ROMAN[n] : String.valueOf(n);
    }

    /** Nom affiché : « Inferno XI ». */
    public static String label(String type, int tier) {
        Type t = type(type);
        return (t == null ? type : t.shortName()) + (tier > 0 ? " " + roman(tier) : "");
    }

    /** Liste des types (pour les écrans), triée par nom. */
    public static List<Type> sorted() {
        List<Type> out = new ArrayList<>(all());
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }
}

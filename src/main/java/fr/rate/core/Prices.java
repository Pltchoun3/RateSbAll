package fr.rate.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.util.List;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prix des objets, avec une source choisie objet par objet :
 * Bazaar (vente instantanée ou offre de vente), AH (lowest BIN), NPC, prix manuel, ou aucun.
 * AUTO = Bazaar si l'objet y est, sinon AH, sinon NPC.
 */
public class Prices {
    public enum Source {
        AUTO("Auto", "auto"),
        BAZAAR_SELL("Bazaar (vente instant.)", "BZ"),
        BAZAAR_OFFER("Bazaar (offre de vente)", "BZ+"),
        AH("AH (lowest BIN)", "AH"),
        NPC("NPC", "NPC"),
        MANUAL("Manuel", "M"),
        NONE("Ignoré", "—");

        public final String label;
        public final String tag;

        Source(String label, String tag) {
            this.label = label;
            this.tag = tag;
        }

        public Source next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public static Source parse(String s) {
            try {
                return valueOf(s.toUpperCase(Locale.ROOT));
            } catch (Exception e) {
                return AUTO;
            }
        }
    }

    /** Prix unitaire (-1 si inconnu) et source réellement utilisée. */
    public record Quote(double price, Source source) {
        public boolean known() {
            return price > 0;
        }
    }

    private static final String BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar";
    private static final String ITEMS_URL = "https://api.hypixel.net/v2/resources/skyblock/items";
    private static final String AUCTIONS_URL = "https://api.hypixel.net/v2/skyblock/auctions?page=";
    private static final Pattern PET = Pattern.compile("^\\[Lvl \\d+] (.+)$");
    private static final Pattern STARS = Pattern.compile("[✪➊➋➌➍➎]");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private volatile Map<String, Double> bzSell = Map.of();
    private volatile Map<String, Double> bzOffer = Map.of();
    /** Quantité achetée en 7 jours, par ID. */
    private volatile Map<String, Double> bzWeekly = Map.of();
    private volatile Map<String, Double> ah = Map.of();
    private volatile Map<String, Double> npc = Map.of();
    private volatile Map<String, String> nameToId = Map.of();
    /** Modèle d'item (pack de ressources SkyBlock) par nom, d'après l'API officielle des items. */
    private volatile Map<String, String> itemModels = Map.of();
    /** Apparence « classique » des objets sans modèle : matériau 1.8, durabilité, texture de tête. */
    public record Look(String material, int durability, String skin, boolean glowing, String tier) {}
    private volatile Map<String, Look> looks = Map.of();
    /** Lowest BIN par nom d'objet, calculé en parcourant l'AH officiel. */
    private volatile Map<String, Double> ahByName = Map.of();
    private volatile boolean scanning;
    private volatile long lastAhScan;
    private volatile long ahScanDone;
    private volatile long lastFetch, lastItemsFetch;
    private RateConfig cfg;

    public RateConfig config() {
        return cfg;
    }

    public Prices(RateConfig cfg) {
        this.cfg = cfg;
    }

    public void setConfig(RateConfig cfg) {
        this.cfg = cfg;
    }

    public boolean loaded() {
        return !bzSell.isEmpty();
    }

    /** À appeler régulièrement : relance les téléchargements asynchrones quand les prix sont trop vieux. */
    public void refreshIfNeeded(long now) {
        if (now - lastFetch >= cfg.bazaarRefreshMinutes * 60_000L) {
            lastFetch = now;
            fetch(BAZAAR_URL, this::parseBazaar);
            if (cfg.ahPriceUrl != null && !cfg.ahPriceUrl.isBlank()) fetch(cfg.ahPriceUrl, this::parseAh);
        }
        if (cfg.ahScanMinutes > 0 && !scanning && now - lastAhScan >= cfg.ahScanMinutes * 60_000L) {
            scanning = true;
            lastAhScan = now;
            Thread t = new Thread(this::scanAuctions, "Rate-AH-scan");
            t.setDaemon(true);
            t.start();
        }
        if (now - lastItemsFetch >= (itemsCount == 0 ? 2 * 60_000L : 60 * 60_000L)) { // la liste des objets change rarement
            lastItemsFetch = now;
            fetch(ITEMS_URL, this::parseItems);
        }
    }

    private void fetch(String url, Consumer<String> parser) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "Rate-mod").GET().build();
        http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenAccept(resp -> {
            if (resp.statusCode() != 200) return;
            try {
                parser.accept(resp.body());
            } catch (Exception e) {
                System.err.println("[Rate] Réponse de prix illisible (" + url + ") : " + e);
            }
        });
    }

    /** Parcourt toutes les pages de l'AH officiel et garde le plus petit prix BIN de chaque objet. */
    private void scanAuctions() {
        try {
            Map<String, Double> best = new HashMap<>();
            int page = 0, total = 1;
            while (page < total && page < 300) {
                HttpRequest req = HttpRequest.newBuilder(URI.create(AUCTIONS_URL + page)).timeout(Duration.ofSeconds(30))
                        .header("User-Agent", "Rate-mod").GET().build();
                HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() != 200) break;
                try (JsonReader r = new JsonReader(new InputStreamReader(resp.body(), java.nio.charset.StandardCharsets.UTF_8))) {
                    total = parseAuctionPage(r, best);
                }
                page++;
                Thread.sleep(250); // reste gentil avec l'API
            }
            if (!best.isEmpty()) {
                ahByName = best;
                ahScanDone = System.currentTimeMillis();
            }
        } catch (Exception e) {
            System.err.println("[Rate] Scan de l'AH interrompu : " + e);
        } finally {
            scanning = false;
        }
    }

    /** Lecture en flux d'une page d'enchères (évite de charger tout le JSON en mémoire). Renvoie totalPages. */
    static int parseAuctionPage(JsonReader r, Map<String, Double> best) throws IOException {
        int totalPages = 0;
        r.beginObject();
        while (r.hasNext()) {
            String k = r.nextName();
            if (k.equals("totalPages")) {
                totalPages = r.nextInt();
            } else if (k.equals("auctions")) {
                r.beginArray();
                while (r.hasNext()) {
                    String name = null;
                    double bid = -1;
                    boolean bin = false;
                    r.beginObject();
                    while (r.hasNext()) {
                        switch (r.nextName()) {
                            case "item_name" -> name = r.nextString();
                            case "starting_bid" -> bid = r.nextDouble();
                            case "bin" -> bin = r.nextBoolean();
                            default -> r.skipValue();
                        }
                    }
                    r.endObject();
                    if (bin && name != null && bid > 0) best.merge(auctionName(name), bid, Math::min);
                }
                r.endArray();
            } else {
                r.skipValue();
            }
        }
        r.endObject();
        return totalPages;
    }

    /** "[Lvl 1] Hound" -> "Hound Pet", retire les étoiles de dungeon. */
    static String auctionName(String raw) {
        String n = STARS.matcher(Tracker.clean(raw)).replaceAll("").trim();
        Matcher pet = PET.matcher(n);
        return pet.matches() ? pet.group(1) + " Pet" : n;
    }

    /** Heure du dernier scan complet de l'AH (0 si pas encore fait). */
    public long ahScanTime() {
        return ahScanDone;
    }

    public boolean ahScanning() {
        return scanning;
    }

    void parseBazaar(String body) {
        Map<String, Double> sell = new HashMap<>(), offer = new HashMap<>(), weekly = new HashMap<>();
        JsonObject products = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("products");
        for (Map.Entry<String, JsonElement> e : products.entrySet()) {
            JsonObject qs = e.getValue().getAsJsonObject().getAsJsonObject("quick_status");
            if (qs == null) continue;
            if (qs.has("sellPrice")) sell.put(e.getKey(), qs.get("sellPrice").getAsDouble());
            if (qs.has("buyPrice")) offer.put(e.getKey(), qs.get("buyPrice").getAsDouble());
            if (qs.has("buyMovingWeek")) weekly.put(e.getKey(), qs.get("buyMovingWeek").getAsDouble());
        }
        bzSell = sell;
        bzOffer = offer;
        bzWeekly = weekly;
        updates++;
    }

    private volatile int updates;

    /** Change à chaque nouvelle liste de prix du Bazaar. */
    public int version() {
        return updates;
    }

    // ---- prix par ID exact (minions), -1 si inconnu

    public double bazaarSell(String id) {
        return bzSell.getOrDefault(id, -1.0);
    }

    public double bazaarOffer(String id) {
        return bzOffer.getOrDefault(id, -1.0);
    }

    public double bazaarWeekly(String id) {
        return bzWeekly.getOrDefault(id, -1.0);
    }

    public double npcById(String id) {
        return npc.getOrDefault(id, -1.0);
    }

    void parseAh(String body) {
        Map<String, Double> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : JsonParser.parseString(body).getAsJsonObject().entrySet()) {
            if (e.getValue().isJsonPrimitive()) out.put(e.getKey(), e.getValue().getAsDouble());
        }
        ah = out;
    }

    void parseItems(String body) {
        Map<String, Double> prices = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        Map<String, String> models = new HashMap<>();
        Map<String, Look> lk = new HashMap<>();
        int errors = 0;
        for (JsonElement el : JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("items")) {
            try { // un objet mal formé ne doit pas faire échouer toute la liste
                JsonObject it = el.getAsJsonObject();
                if (!it.has("id")) continue;
                String id = it.get("id").getAsString();
                String name = it.has("name") && it.get("name").isJsonPrimitive() ? Tracker.clean(it.get("name").getAsString()) : null;
                if (name != null) names.putIfAbsent(name, id);
                if (it.has("npc_sell_price")) prices.put(id, it.get("npc_sell_price").getAsDouble());
                if (name == null) continue;
                if (it.has("item_model") && it.get("item_model").isJsonPrimitive()) models.putIfAbsent(name, it.get("item_model").getAsString());
                if (it.has("material")) {
                    String skin = null;
                    JsonElement sk = it.get("skin");
                    if (sk != null && sk.isJsonObject() && sk.getAsJsonObject().has("value")) skin = sk.getAsJsonObject().get("value").getAsString();
                    else if (sk != null && sk.isJsonPrimitive()) skin = sk.getAsString();
                    int dur = it.has("durability") && it.get("durability").isJsonPrimitive() ? it.get("durability").getAsInt() : 0;
                    boolean glow = it.has("glowing") && it.get("glowing").isJsonPrimitive() && it.get("glowing").getAsBoolean();
                    String tier = it.has("tier") && it.get("tier").isJsonPrimitive() ? it.get("tier").getAsString() : null;
                    lk.putIfAbsent(name, new Look(it.get("material").getAsString(), dur, skin, glow, tier));
                }
            } catch (Exception e) {
                errors++;
            }
        }
        npc = prices;
        nameToId = names;
        itemModels = models;
        looks = lk;
        itemsCount = names.size();
        itemsErrors = errors;
    }

    private volatile int itemsCount, itemsErrors;

    /** "12345 objets (0 erreurs)" ou "pas chargée" : pour /rate icons. */
    public String itemsStatus() {
        return itemsCount == 0 ? "pas chargée" : itemsCount + " objets" + (itemsErrors > 0 ? " (" + itemsErrors + " illisibles)" : "");
    }

    public boolean itemsLoaded() {
        return itemsCount > 0;
    }

    /** Pour les tests. */
    void setData(Map<String, Double> bzSell, Map<String, Double> bzOffer, Map<String, Double> ah,
                 Map<String, Double> npc, Map<String, String> names) {
        this.bzSell = bzSell;
        this.bzOffer = bzOffer;
        this.ah = ah;
        this.npc = npc;
        this.nameToId = names;
    }

    /** Pour les tests. */
    void setAhByName(Map<String, Double> m) {
        ahByName = m;
    }

    /** Modèle d'item SkyBlock pour ce nom (ex. "hypixel_skyblock:item/..."), ou null. */
    public String itemModel(String name) {
        return itemModels.get(name);
    }

    /** Couleur de la rareté de l'objet (COMMON blanc … MYTHIC rose), doré par défaut. */
    private static Map<String, String> rarities;

    /** Rareté du loot de slayer absent de la liste officielle sous ce nom (runes, livres, shards) : rate_rarity.json. */
    private static synchronized Map<String, String> rarities() {
        if (rarities == null) {
            rarities = Map.of();
            try (var in = Prices.class.getResourceAsStream("/rate_rarity.json")) {
                if (in != null) {
                    rarities = new com.google.gson.Gson().fromJson(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8),
                            new com.google.gson.reflect.TypeToken<Map<String, String>>() {}.getType());
                }
            } catch (Exception ignored) {
                // sans ce fichier : couleur par défaut
            }
        }
        return rarities;
    }

    /** Rareté de l'objet (« EPIC »…), vide si inconnue. */
    public String rarity(String name) {
        Look l = looks.get(name);
        return l == null || l.tier() == null ? rarities().getOrDefault(name, "") : l.tier();
    }

    /** Code couleur du jeu pour cette rareté ; bleu clair si elle est inconnue. */
    public String rarityCode(String name) {
        return tierCode(rarity(name), "§b");
    }

    /** Code couleur du jeu pour une rareté, {@code other} si elle est inconnue. */
    public static String tierCode(String tier, String other) {
        return switch (tier) {
            case "COMMON" -> "§f";
            case "UNCOMMON" -> "§a";
            case "RARE" -> "§9";
            case "EPIC" -> "§5";
            case "LEGENDARY" -> "§6";
            case "MYTHIC" -> "§d";
            case "SPECIAL", "VERY SPECIAL", "VERY_SPECIAL" -> "§c";
            default -> other;
        };
    }

    public int rarityColor(String name) {
        return switch (rarity(name)) {
            case "COMMON" -> 0xFFFFFF;
            case "UNCOMMON" -> 0x55FF55;
            case "RARE" -> 0x5555FF;
            case "EPIC" -> 0xAA00AA;
            case "MYTHIC" -> 0xFF55FF;
            case "DIVINE" -> 0x55FFFF;
            case "SPECIAL", "VERY SPECIAL", "VERY_SPECIAL" -> 0xFF5555;
            default -> 0xFFAA00;
        };
    }

    /** Apparence classique (matériau, tête texturée) pour ce nom, ou null. */
    public Look look(String name) {
        return looks.get(name);
    }

    public static String toId(String item) {
        return item.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9 ]", "").trim().replaceAll(" +", "_");
    }

    /** ID SkyBlock d'un objet : réglage manuel, sinon liste officielle des objets, sinon conversion du nom. */
    public String resolveId(String item) {
        String id = cfg.itemIds.get(item);
        if (id != null) return id;
        id = nameToId.get(item);
        return id != null ? id : toId(item);
    }

    private static final java.util.regex.Pattern BOOK = java.util.regex.Pattern.compile("^(.+) (I|II|III|IV|V|VI|VII|VIII|IX|X)$");
    private static final List<String> ROMAN = List.of("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X");
    /** Enchantements dont l'ID Bazaar ne suit pas le nom. */
    private static final Map<String, String> ENCHANT_IDS = Map.of("DUPLEX", "ULTIMATE_REITERATE", "BOBBIN_TIME", "ULTIMATE_BOBBIN_TIME");

    /**
     * IDs possibles d'un objet, du plus probable au moins probable : ID connu, puis
     * livres d'enchantement ("Smoldering I" → ENCHANTMENT_SMOLDERING_1, ou ENCHANTMENT_ULTIMATE_… pour les ultimates),
     * puis shards ("Cretan Bull Shard" → SHARD_CRETAN_BULL).
     */
    public List<String> candidateIds(String item) {
        List<String> out = new java.util.ArrayList<>();
        out.add(resolveId(item));
        java.util.regex.Matcher m = BOOK.matcher(item);
        if (m.matches()) {
            String base = toId(m.group(1));
            int lvl = ROMAN.indexOf(m.group(2)) + 1;
            String special = ENCHANT_IDS.get(base);
            if (special != null) out.add("ENCHANTMENT_" + special + "_" + lvl);
            out.add("ENCHANTMENT_" + base + "_" + lvl);
            out.add("ENCHANTMENT_ULTIMATE_" + base + "_" + lvl);
        }
        if (item.endsWith(" Shard")) out.add("SHARD_" + toId(item.substring(0, item.length() - 6)));
        return out;
    }

    /** Premier ID possible qui a un prix dans cette table, sinon -1. */
    private double lookup(String item, Map<String, Double> table) {
        for (String id : candidateIds(item)) {
            Double v = table.get(id);
            if (v != null && v > 0) return v;
        }
        return -1;
    }

    public Source sourceFor(String item) {
        RateConfig.ItemPrice p = cfg.itemPrices.get(item);
        if (p != null) return Source.parse(p.source);
        Double legacy = cfg.manualPrices.get(item);
        return legacy != null && legacy > 0 ? Source.MANUAL : Source.AUTO;
    }

    public Quote quote(String item) {
        return quote(item, sourceFor(item));
    }

    public Quote quote(String item, Source source) {
        String id = resolveId(item);
        return switch (source) {
            case AUTO -> {
                Quote q = quote(item, Source.BAZAAR_SELL);
                if (!q.known()) q = quote(item, Source.AH);
                if (!q.known()) q = quote(item, Source.NPC);
                yield q;
            }
            case BAZAAR_SELL -> new Quote(lookup(item, bzSell), source);
            case BAZAAR_OFFER -> new Quote(lookup(item, bzOffer), source);
            case AH -> {
                Double direct = ahByName.get(item); // scan de l'AH officiel
                yield new Quote(direct != null ? direct : lookup(item, ah), source);
            }
            case NPC -> new Quote(lookup(item, npc), source);
            case MANUAL -> {
                RateConfig.ItemPrice p = cfg.itemPrices.get(item);
                double v = p != null && p.manual > 0 ? p.manual : cfg.manualPrices.getOrDefault(item, -1.0);
                yield new Quote(v > 0 ? v : -1, source);
            }
            case NONE -> new Quote(0, source);
        };
    }

    private static final java.util.regex.Pattern THOUSANDS = java.util.regex.Pattern.compile("\\d{1,3}([.,]\\d{3})+");

    /** Prix tapé à la main : « 1500000 », « 1 500 000 », « 1,500,000 », « 1.5m », « 250k », « 1,2b ». -1 si illisible. */
    public static double parseTyped(String text) {
        String t = text.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s\u00A0\u202F_]", "");
        if (t.isEmpty()) return -1;
        double mult = switch (t.charAt(t.length() - 1)) {
            case 'k' -> 1e3;
            case 'm' -> 1e6;
            case 'b' -> 1e9;
            default -> 1;
        };
        if (mult > 1) t = t.substring(0, t.length() - 1);
        else if (THOUSANDS.matcher(t).matches()) t = t.replaceAll("[.,]", "");
        t = t.replace(',', '.');
        return t.matches("\\d+(\\.\\d*)?|\\.\\d+") ? Double.parseDouble(t) * mult : -1;
    }

    /** L'inverse : 1500000 → « 1.5m », sans rien arrondir. */
    public static String typed(double v) {
        java.math.BigDecimal d = java.math.BigDecimal.valueOf(v);
        String suffix = "";
        for (Object[] u : new Object[][]{{1e9, "b"}, {1e6, "m"}, {1e3, "k"}}) {
            java.math.BigDecimal q = d.divide(java.math.BigDecimal.valueOf((Double) u[0]));
            if (v >= (Double) u[0] && q.stripTrailingZeros().scale() <= 3) {
                d = q;
                suffix = (String) u[1];
                break;
            }
        }
        return d.stripTrailingZeros().toPlainString() + suffix;
    }

    public double price(String item) {
        return quote(item).price();
    }

    public double value(Map<String, Long> drops) {
        double total = 0;
        for (Map.Entry<String, Long> e : drops.entrySet()) {
            double p = price(e.getKey());
            if (p > 0) total += p * e.getValue();
        }
        return total;
    }

    /** Objets sans prix connu (hors objets volontairement ignorés). */
    public int unpricedCount(Map<String, Long> drops) {
        int n = 0;
        for (String item : drops.keySet()) {
            Quote q = quote(item);
            if (q.source() != Source.NONE && !q.known()) n++;
        }
        return n;
    }
}

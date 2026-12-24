package fr.rate.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lit les messages du chat, ouvre/ferme les sessions et met à jour les compteurs. */
public class Tracker {
    private static final Pattern FORMATTING = Pattern.compile("§.");
    private static final Pattern BOOK = Pattern.compile("^Enchanted Book \\((.+)\\)$");
    /** Icônes des resource packs Hypixel (zone Unicode privée), ex. l'étoile de la Magic Find. */
    private static final Pattern PRIVATE_USE = Pattern.compile("[\\uE000-\\uF8FF]");
    /** Compteurs ajoutés en fin de message par d'autres mods : "(2)", "(0)"... */
    private static final Pattern TRAILING_COUNTERS = Pattern.compile("(\\s+\\(\\d+\\))+$");
    private static final Pattern QTY = Pattern.compile("^(\\d+)x (.+)$");
    private static final Pattern ITEM_NOISE = Pattern.compile(
            "\\s*\\((?:\\+[\\d,.]+%?\\s*\\S?\\s*Magic Find|[\\d.,]+% Chance)\\)");

    private RateConfig cfg;
    private final History history;
    private final Prices prices;
    private final Map<String, Session> open = new LinkedHashMap<>();
    /** Appelé quand une session est clôturée et enregistrée (message de résumé dans le chat). */
    private Consumer<Session> onClose = s -> {};

    public Tracker(RateConfig cfg, History history, Prices prices) {
        this.cfg = cfg;
        this.history = history;
        this.prices = prices;
    }

    public synchronized void setConfig(RateConfig cfg) {
        this.cfg = cfg;
    }

    private Mayors mayors;
    /** Tier en cours par activité de slayer (XP de la quête, corrigé par le scoreboard). */
    private final Map<String, String> tiers = new java.util.HashMap<>();

    /** Tier lu dans le scoreboard (ex. "IV") : prioritaire sur l'estimation par l'XP. */
    public synchronized void setTier(String activity, String tier) {
        tiers.put(activity, tier);
    }

    public synchronized String tier(String activity) {
        return tiers.get(activity);
    }
    /** Appelé à chaque drop (nom de l'objet), ex. pour le suivi des dyes. */
    private Consumer<DropEvent> onDrop = e -> {};
    private static final Pattern PREFIX = Pattern.compile("^((?:[A-Z][A-Z ]*!\\s*)+)");

    public void setOnDrop(Consumer<DropEvent> onDrop) {
        this.onDrop = onDrop;
    }

    /** Événements pour les alertes sonores : "fishing.sc.EPIC", "fishing.double_hook", "slayer.boss", "loot_share"… */
    private java.util.function.Consumer<String> onEvent = e -> {};

    public void setOnEvent(java.util.function.Consumer<String> onEvent) {
        this.onEvent = onEvent;
    }

    private void emit(String event) {
        try {
            onEvent.accept(event);
        } catch (RuntimeException ignored) {
            // une alerte ne doit jamais casser le suivi
        }
    }

    public void setMayors(Mayors mayors) {
        this.mayors = mayors;
    }

    public void setOnClose(Consumer<Session> onClose) {
        this.onClose = onClose;
    }

    public static String clean(String raw) {
        String s = FORMATTING.matcher(raw).replaceAll("");
        s = PRIVATE_USE.matcher(s).replaceAll("");
        s = s.replace('\u00A0', ' ').replaceAll(" {2,}", " ").trim();
        return TRAILING_COUNTERS.matcher(s).replaceAll("");
    }

    /** @return une description de ce qui a été compté (pour /rate debug), ou null si le message est ignoré. */
    public synchronized String onMessage(String raw, long now) {
        String msg = clean(raw);
        if (msg.isEmpty()) return null;
        lastNow = now;

        String rng = RngMeter.onMessage(msg, recentSlayer(), cfg, now);
        if (rng != null) return rng;
        String fish = fishing(msg, now);
        if (fish != null) return fish;
        Matcher cocoon = COCOON.matcher(msg);
        if (cocoon.find()) {
            String mob = cocoon.group(1).trim();
            Session s = recentFishing(now);
            if (s == null) s = mostRecentOpen();
            RateConfig.Activity ca = s == null ? null : cfg.activity(s.activity);
            if (ca == null || now - s.lastEvent > idleMs(ca)) return null;
            advance(s, ca, now);
            s.counters.merge("cocooned", 1L, Long::sum);
            s.counters.merge("cocoon:" + mob, 1L, Long::sum);
            emit("cocoon");
            return s.activity + " · cocon : " + mob;
        }
        Matcher dye = DYE_FOUND.matcher(msg);
        if (dye.find()) { // le jeu annonce les dyes à tout le monde, sans « RARE DROP! » : on ne compte que les tiennes
            String me = self.get();
            Session s = mostRecentOpen();
            if (me == null || !me.equalsIgnoreCase(dye.group(1)) || s == null) return null;
            RateConfig.Activity da = cfg.activity(s.activity);
            if (da != null) advance(s, da, now);
            recordDrop(s, normalizeItem(dye.group(2)), 1, -1, "WOW!");
            return s.activity + " · dye " + dye.group(2);
        }
        Matcher shard = SHARDS.matcher(msg);
        if (shard.find()) {
            String item = shard.group(3);
            Session s = shardSession(item, now);
            if (s == null) return null;
            advance(s, cfg.activity(s.activity), now);
            long n = parseLong(shard.group(2), 1);
            recordDrop(s, item, n, -1, shard.group(1).startsWith("CHARM") ? "CHARM!" : shard.group(1).startsWith("LOOT") ? "LOOT SHARE!" : "SHARD");
            return s.activity + " · " + n + "x " + item;
        }
        if (LOOT_SHARE.matcher(msg).find()) {
            Session s = mostRecentOpen();
            RateConfig.Activity la = s == null ? null : cfg.activity(s.activity);
            if (la == null || now - s.lastEvent > idleMs(la)) return null;
            s.counters.merge("lootShare", 1L, Long::sum);
            emit("loot_share");
            return s.activity + " · loot share";
        }

        for (RateConfig.Activity a : cfg.activities) {
            for (RateConfig.Rule rule : a.rules) {
                Matcher m = rule.pattern().matcher(msg);
                if (m.find()) {
                    apply(rule, m, touch(a, now), msg);
                    return a.name + " · " + describe(rule, m);
                }
            }
        }
        for (RateConfig.Rule rule : cfg.dropRules) {
            Matcher m = rule.pattern().matcher(msg);
            if (m.find()) {
                Session s = mostRecentOpen();
                if (s == null) return null; // drop hors d'une activité suivie
                if (rule.onlyGroup != null) {
                    RateConfig.Activity act = cfg.activity(s.activity);
                    if (act == null || !rule.onlyGroup.equals(act.group)) continue;
                }
                RateConfig.Activity own = cfg.activity(s.activity);
                if (own != null) advance(s, own, now); // le temps jusqu'au drop compte aussi
                else s.lastEvent = Math.max(s.lastEvent, now);
                apply(rule, m, s, msg);
                return s.activity + " · " + describe(rule, m);
            }
        }
        return null;
    }

    private static String describe(RateConfig.Rule rule, Matcher m) {
        String name = group(m, "name");
        return switch (rule.kind) {
            case "coins" -> "pièces +" + group(m, "coins");
            case "quest" -> "quête lancée (" + group(m, "xp") + " XP)";
            case "drop" -> "drop " + normalizeItem(group(m, "item"))
                    + (group(m, "mf") != null ? " (MF " + group(m, "mf") + ")" : "");
            default -> {
                List<String> keys = new ArrayList<>();
                for (String k : rule.keys) keys.add(name == null ? k : k.replace("{name}", name));
                yield "+1 " + String.join(", ", keys);
            }
        };
    }

    /** Activité slayer de la session ouverte la plus récente (ou null). */
    private String recentSlayer() {
        Session best = null;
        for (Session s : open.values()) {
            RateConfig.Activity a = cfg.activity(s.activity);
            if (a != null && "slayer".equals(a.group) && (best == null || s.lastEvent > best.lastEvent)) best = s;
        }
        return best == null ? null : best.activity;
    }

    private Session touch(RateConfig.Activity a, long now) {
        Session s = open.get(a.id);
        if (s == null) {
            s = new Session();
            s.activity = a.id;
            s.start = now;
            s.lastEvent = now;
            if (mayors != null) s.setMayor(mayors.current());
            open.put(a.id, s);
        } else {
            advance(s, a, now);
        }
        return s;
    }

    /** Ajoute le temps écoulé depuis le dernier événement (plafonné au délai d'inactivité) au temps actif. */
    private static void advance(Session s, RateConfig.Activity a, long now) {
        if (now <= s.lastEvent) return;
        s.activeMs += Math.min(now - s.lastEvent, idleMs(a));
        s.lastEvent = now;
    }

    private static long idleMs(RateConfig.Activity a) {
        return Math.max(1, a.idleMinutes) * 60_000L;
    }

    private void apply(RateConfig.Rule rule, Matcher m, Session s, String msg) {
        String name = group(m, "name");
        long qty = parseLong(group(m, "qty"), 1);
        switch (rule.kind) {
            case "coins" -> s.coins += parseLong(group(m, "coins"), 0);
            case "drop" -> {
                String item = normalizeItem(group(m, "item"));
                boolean copy = TOOK.matcher(msg).find();
                if (copy && item != null) item = TOOK.matcher(item).replaceFirst("").trim();
                Matcher q = item == null ? null : QTY.matcher(item);
                if (q != null && q.matches()) { // "(4x Hamster Wheel)"
                    qty = Long.parseLong(q.group(1));
                    item = q.group(2);
                }
                if (item != null && !item.isEmpty()) {
                    Matcher p = PREFIX.matcher(msg);
                    String prefix = p.find() ? p.group(1).trim() : "";
                    if (!seenTwice(s, item, copy)) recordDrop(s, item, qty, parseLong(group(m, "mf"), -1), prefix);
                }
            }
            case "quest" -> { // lancement d'une quête de slayer : le tier vient de l'XP demandée
                RateConfig.Activity act = cfg.activity(s.activity);
                long xp = parseLong(group(m, "xp"), -1);
                if (act != null && xp > 0) tiers.put(s.activity, act.tierFor(xp));
                for (String k : rule.keys) s.counters.merge(k, 1L, Long::sum);
            }
            default -> {
                for (String k : rule.keys) {
                    String key = (name == null ? k : k.replace("{name}", name))
                            .replace("{tier}", tiers.getOrDefault(s.activity, "?"));
                    s.counters.merge(key, qty, Long::sum);
                    if (key.equals("bosses")) emit("slayer.boss");
                    else if (key.equals("fails")) emit("slayer.fail");
                    else if (key.startsWith("mob:") && "diana".equals(s.activity)) emit("diana." + key.substring(4));
                }
            }
        }
    }

    /**
     * Drops annoncés dans le chat (RARE DROP!, CATCH!…) : quand l'objet part ensuite dans un sack, il revient
     * dans le résumé « [Sacks] +X items ». On garde ce « crédit » pour ne pas le compter deux fois.
     */
    private final Map<String, long[]> chatCredit = new java.util.HashMap<>();
    private long lastNow;

    private void recordDrop(Session s, String item, long qty, long mf, String prefix) {
        if (item.endsWith(" Dye")) { // annoncée deux fois (WOW! puis RARE DROP!) : une seule dye
            if (item.equals(lastDye) && lastNow - lastDyeAt < 15_000) return;
            lastDye = item;
            lastDyeAt = lastNow;
        }
        dropLog.accept("CHAT  " + s.activity + " +" + qty + " " + item + "  [" + prefix + "]");
        long[] c = chatCredit.computeIfAbsent(item, k -> new long[2]);
        c[0] += qty;
        c[1] = lastNow;
        s.drops.merge(item, qty, Long::sum);
        onDrop.accept(new DropEvent(s.activity, item, qty, mf, prefix, s));
        if (mf >= 0) {
            s.mfSum.merge(item, mf, Long::sum);
            s.mfCount.merge(item, 1L, Long::sum);
        }
    }

    // ------------------------------------------------------------------ pêche

    private static final Pattern LOOT_SHARE = Pattern.compile("^LOOT SHARE You received loot for assisting");
    /** Cocon (wiki : « CAUGHT! You cocooned a &lt;mob&gt;! ») : le mob revient en vie et t'appartient. */
    private static final Pattern COCOON = Pattern.compile("^CAUGHT! You cocooned (?:an? |the )?(.+?)!?$");
    /**
     * Shards gagnés, tous annoncés par des messages à part (jamais de « RARE DROP! ») :
     * « CHARM! You charmed the Water Hydra and received 2 Water Hydra Shards! »,
     * « LOOT SHARE! You received a Water Hydra Shard for assisting X! », « You caught x4 Sea Archer Shards! » (Black Hole).
     * Ceux des trésors (« GOOD CATCH! You caught a Shinyfish Shard! ») passent par {@link #TREASURE}.
     */
    private static final Pattern SHARDS = Pattern.compile("^(CHARM! You charmed .+? and received|LOOT SHARE! You received|You caught) (?:an? )?(?:x?([\\d,]+) )?"
            + "([A-Z].*? Shard)s?(?: for assisting .+?)?[!.]*$");
    private static final Pattern DOUBLE_HOOK = Pattern.compile("^It's a Double Hook!(?: Woot woot!)?$");
    /** Message compact de certains mods : "You caught a Frog Man!", "DOUBLE HOOK! You caught a Sea Archer!". */
    private static final Pattern COMPACT = Pattern.compile("^(DOUBLE HOOK! )?You (?:caught|reeled in) an? (.+?)[.!]$");
    private static final Pattern TREASURE = Pattern.compile("(GOOD|GREAT|OUTSTANDING) CATCH! You (?:found|caught) (.+?)[.!]$");
    private static final Pattern TREASURE_COINS = Pattern.compile("^([\\d,]+) Coins$");
    private static final Pattern TROPHY = Pattern.compile("^TROPHY FISH! You caught an? (.+?) (BRONZE|SILVER|GOLD|DIAMOND)[.!]?$");
    private static final Pattern LEADING_QTY = Pattern.compile("^(?:an? )?(?:\\[Lvl \\d+\\] )?(?:(\\d+)x )?(.+?)(?: x(\\d+))?$");

    private long doubleHookAt;
    private String lastCreature;
    private long lastCreatureAt;
    private long pendingCasts, pendingFirst, pendingLast, pendingActive;
    private final Map<String, Long> pendingBait = new LinkedHashMap<>();

    private String fishing(String msg, long now) {
        if (DOUBLE_HOOK.matcher(msg).matches()) {
            doubleHookAt = now;
            return "pêche · double hook";
        }
        Object[] hit = FishingData.byMessage(msg);
        boolean compactDouble = false;
        if (hit == null) {
            Matcher m = COMPACT.matcher(msg);
            if (m.matches()) {
                hit = FishingData.byName(m.group(2));
                compactDouble = m.group(1) != null;
            }
        }
        if (hit != null) return seaCreature((FishingData.Location) hit[0], (FishingData.Creature) hit[1], compactDouble, now);

        Matcher t = TREASURE.matcher(msg);
        if (t.find()) {
            Session s = recentFishing(now);
            if (s == null) return null;
            advance(s, cfg.activity(s.activity), now);
            String tier = t.group(1);
            s.counters.merge("treasure:" + tier, 1L, Long::sum);
            emit("fishing.treasure." + tier);
            Matcher coins = TREASURE_COINS.matcher(t.group(2));
            if (coins.matches()) {
                s.coins += parseLong(coins.group(1), 0);
                return s.activity + " · " + tier + " CATCH (pièces)";
            }
            Matcher q = LEADING_QTY.matcher(t.group(2));
            String item = t.group(2);
            long qty = 1;
            if (q.matches()) {
                item = q.group(2);
                qty = parseLong(q.group(1) != null ? q.group(1) : q.group(3), 1);
            }
            item = normalizeItem(item);
            recordDrop(s, item, qty, -1, tier + " CATCH!");
            return s.activity + " · " + tier + " CATCH : " + item;
        }
        Matcher tr = TROPHY.matcher(msg);
        if (tr.find()) {
            Session s = recentFishing(now);
            if (s == null) return null;
            advance(s, cfg.activity(s.activity), now);
            String tier = tr.group(2);
            s.counters.merge("trophy:" + tier, 1L, Long::sum);
            emit("fishing.trophy");
            String item = tr.group(1) + " " + tier; // "Blobfish BRONZE", comme dans la liste du lieu
            recordDrop(s, item, 1, -1, "TROPHY FISH!");
            return s.activity + " · trophy " + item;
        }
        return null;
    }

    private String seaCreature(FishingData.Location l, FishingData.Creature c, boolean compactDouble, long now) {
        // même créature annoncée deux fois (message Hypixel + message compact d'un autre mod) : une seule capture
        if (c.name.equals(lastCreature) && now - lastCreatureAt < 600) return "pêche · doublon ignoré";
        lastCreature = c.name;
        lastCreatureAt = now;
        boolean dbl = compactDouble || now - doubleHookAt <= 3000;
        if (dbl) doubleHookAt = 0;
        String actId = l.id;
        if (c.hotspot) actId = hotspotActivity(l.kind);
        if (c.event) actId = eventActivity(now, "hub");
        else if ("water".equals(l.id)) actId = eventActivity(now, "water"); // créatures classiques : elles vivent partout
        RateConfig.Activity a = cfg.activity(actId);
        if (a == null) return null;
        boolean fresh = !open.containsKey(a.id);
        Session s = touch(a, now);
        if (fresh) flushPending(s, a, now);
        long n = dbl ? 2 : 1;
        s.counters.merge("catches", 1L, Long::sum);
        s.counters.merge("spawned", n, Long::sum);
        if (dbl) s.counters.merge("doubleHooks", 1L, Long::sum);
        s.counters.merge("mob:" + c.name, n, Long::sum);
        s.counters.merge(c.dye + ":" + c.rarity, n, Long::sum);
        if (c.event) {
            if (s.eventLast > 0 && now > s.eventLast) s.eventMs += Math.min(now - s.eventLast, idleMs(a));
            s.eventLast = now;
        }
        if (c.dye2 != null) s.counters.merge(c.dye2 + ":" + c.rarity, n, Long::sum);
        emit("fishing.sc." + c.rarity);
        if (dbl) emit("fishing.double_hook");
        return a.name + " · " + c.name + (dbl ? " ×2 (double hook)" : "");
    }

    /** « WOW! [MVP+] Pseudo found a Midnight Dye! », « SUPER WOW! … lootshared a … Dye! » */
    private static final Pattern DYE_FOUND = Pattern.compile("^(?:[A-Z]+ )*WOW! (?:\\[[^\\]]+\\] )?(\\w{1,16}) (?:found|lootshared) an? (.+ Dye)!");
    /** Ton pseudo, donné par le mod (sert aussi à la lecture des logs). */
    public static java.util.function.Supplier<String> self = () -> null;
    /** Fin ajoutée par RiccioFishingUtils quand il réécrit un drop : « (Took 24 catches, 30m 4s since last) ». */
    private static final Pattern TOOK = Pattern.compile("\\s*\\(Took [\\d,]+ catch.*$");
    /** Derniers drops, pour réunir le message du jeu et sa copie réécrite : {objet, heure, copie ?}. */
    private final java.util.ArrayDeque<Object[]> recentDrops = new java.util.ArrayDeque<>();

    /** « Piscary » (copie) et « Piscary VI » (jeu) sont le même objet. */
    private static boolean sameDrop(String copy, String real) {
        return real.equals(copy) || real.startsWith(copy + " ") && real.substring(copy.length() + 1).matches("[IVXL]+");
    }

    /** @return true si ce drop a déjà été compté avec l'autre version du message */
    private boolean seenTwice(Session s, String item, boolean copy) {
        recentDrops.removeIf(d -> lastNow - (Long) d[1] > 3000);
        for (Object[] d : recentDrops) {
            boolean other = (Boolean) d[2];
            String o = (String) d[0];
            if (other == copy || !(copy ? sameDrop(item, o) : sameDrop(o, item))) continue;
            recentDrops.remove(d);
            if (copy || o.equals(item)) return true;
            s.drops.computeIfPresent(o, (k, v) -> v > 1 ? v - 1 : null); // la copie est arrivée d'abord, sans le niveau
            return false;
        }
        recentDrops.add(new Object[]{item, lastNow, copy});
        return false;
    }

    private String lastDye;
    private long lastDyeAt;

    /** Île où tu es (« Area: … » du Tab), null si inconnue. Donnée par le mod. */
    public java.util.function.Supplier<String> area = () -> null;

    /** Créature présente partout : le lieu où tu es, sinon ta session de pêche en cours, sinon le lieu donné. */
    private String eventActivity(long now, String or) {
        String a = area.get();
        if (a != null && !a.isBlank()) return placeOf(a);
        Session s = recentFishing(now);
        return s != null && !"crimson".equals(s.activity) ? s.activity : or;
    }

    /** Tracker de pêche d'une île. */
    static String placeOf(String area) {
        String a = area.toLowerCase(java.util.Locale.ROOT);
        if (a.equals("hub")) return "hub";
        if (a.contains("dwarven")) return "mines";
        if (a.contains("hollows")) return "hollows";
        if (a.contains("bayou")) return "bayou";
        if (a.contains("jerry")) return "winter";
        if (a.contains("galatea")) return "moonglade";
        if (a.contains("lotus")) return "lotus";
        if (a.contains("torrhus")) return "torrhus";
        if (a.contains("crimson")) return "crimson";
        return "water";
    }

    /** Hotspot : même lieu que la session de pêche en cours du même type d'eau, sinon Hub (eau) ou Crimson (lave). */
    private String hotspotActivity(String kind) {
        String fallback = "lava".equals(kind) ? "crimson" : "hub";
        Session best = null;
        for (Session s : open.values()) {
            RateConfig.Activity a = cfg.activity(s.activity);
            if (a == null || !"fishing".equals(a.group)) continue;
            FishingData.Location loc = FishingData.get().location(a.id);
            if (loc == null || !kind.equals(loc.kind)) continue;
            if (best == null || s.lastEvent > best.lastEvent) best = s;
        }
        return best != null ? best.activity : fallback;
    }

    /** Session active la plus récente où ce shard peut tomber (loot de l'activité, ou n'importe quel shard de pêche en pêchant). */
    private Session shardSession(String item, long now) {
        Session best = null;
        for (Session s : open.values()) {
            RateConfig.Activity a = cfg.activity(s.activity);
            if (a == null || now - s.lastEvent > idleMs(a)) continue;
            if (!a.knownLoot.contains(item) && !("fishing".equals(a.group) && FishingData.get().shards.contains(item))) continue;
            if (best == null || s.lastEvent > best.lastEvent) best = s;
        }
        return best;
    }

    /** Session de pêche ouverte la plus récente encore active, ou null. */
    private Session recentFishing(long now) {
        Session best = null;
        for (Session s : open.values()) {
            RateConfig.Activity a = cfg.activity(s.activity);
            if (a == null || !"fishing".equals(a.group) || now - s.lastEvent > idleMs(a)) continue;
            if (best == null || s.lastEvent > best.lastEvent) best = s;
        }
        return best;
    }

    /**
     * Lancer de canne (détecté par le mod côté client : le bouchon apparaît).
     * Compté dans la session de pêche en cours ; sinon gardé en attente jusqu'à la première sea creature.
     * @param bait appât vu sur le bouchon au lancer, "none" si aucun, ou null si inconnu (appât par défaut)
     */
    public synchronized void onCast(long now, String bait) {
        onCast(now, bait, false);
    }

    /**
     * @param measured la consommation d'appâts est mesurée sur le stock du sac ({@link BaitStock}) :
     *                 le lancer n'ajoute pas d'appât estimé (sinon il serait compté deux fois)
     */
    public synchronized void onCast(long now, String bait, boolean measured) {
        String key = measured ? null : "bait:" + (bait == null ? "?" : bait);
        Session s = recentFishing(now);
        if (s != null) {
            advance(s, cfg.activity(s.activity), now);
            s.counters.merge("casts", 1L, Long::sum);
            if (key != null) s.counters.merge(key, 1L, Long::sum);
            return;
        }
        long idle = 5 * 60_000L;
        if (pendingCasts > 0 && now - pendingLast > idle) clearPending();
        if (pendingCasts == 0) pendingFirst = now;
        else pendingActive += Math.min(now - pendingLast, idle);
        pendingLast = now;
        pendingCasts++;
        if (key != null) pendingBait.merge(key, 1L, Long::sum);
    }

    /**
     * Appâts vraiment consommés (baisse du stock du sac d'appâts), compteur « baitUsed:<nom> ».
     * Dans la session de pêche en cours, sinon en attente avec les lancers.
     */
    public synchronized void onBaitUsed(long now, String bait, int n) {
        if (bait == null || n <= 0) return;
        String key = "baitUsed:" + bait;
        Session s = recentFishing(now);
        if (s != null) {
            s.counters.merge(key, (long) n, Long::sum);
            return;
        }
        if (pendingCasts > 0) pendingBait.merge(key, (long) n, Long::sum);
    }

    /** Lancers en attente (avant la première sea creature). */
    public synchronized long pendingCasts() {
        return pendingCasts;
    }

    private void flushPending(Session s, RateConfig.Activity a, long now) {
        if (pendingCasts == 0) return;
        if (now - pendingLast <= idleMs(a)) {
            s.counters.merge("casts", pendingCasts, Long::sum);
            for (Map.Entry<String, Long> e : pendingBait.entrySet()) s.counters.merge(e.getKey(), e.getValue(), Long::sum);
            s.start = Math.min(s.start, pendingFirst);
            s.activeMs += pendingActive + Math.min(now - pendingLast, idleMs(a));
        }
        clearPending();
    }

    private void clearPending() {
        pendingCasts = 0;
        pendingActive = 0;
        pendingBait.clear();
    }

    static String normalizeItem(String item) {
        if (item == null) return null;
        String s = ITEM_NOISE.matcher(item).replaceAll("").trim();
        while (s.endsWith("!")) s = s.substring(0, s.length() - 1).trim();
        if (s.startsWith("(") && s.endsWith(")")) s = s.substring(1, s.length() - 1).trim();
        if (s.startsWith("◆ ")) s = s.substring(2); // runes
        Matcher book = BOOK.matcher(s);
        if (book.matches()) s = book.group(1);
        return s;
    }

    private static final Pattern MF_IN_NAME = Pattern.compile("\\(\\+([\\d,.]+)%?\\s*\\S?\\s*Magic Find\\)");

    /** Corrige les noms d'objets enregistrés par une ancienne version (MF collée au nom, icônes...). */
    public static void repair(Session s) {
        Map<String, Long> drops = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : s.drops.entrySet()) {
            String raw = clean(e.getKey());
            String item = normalizeItem(raw);
            Matcher q = QTY.matcher(item);
            long n = e.getValue();
            if (q.matches()) {
                item = q.group(2);
                n *= Long.parseLong(q.group(1));
            }
            drops.merge(item, n, Long::sum);
            Matcher mf = MF_IN_NAME.matcher(raw);
            if (mf.find() && !raw.equals(item)) {
                s.mfSum.merge(item, parseLong(mf.group(1), 0) * e.getValue(), Long::sum);
                s.mfCount.merge(item, e.getValue(), Long::sum);
            }
        }
        // sessions d'avant la 1.5.1 : « Deep Sea Orb (Took 24 catches… » en plus de « Deep Sea Orb », et « other items. »
        drops.remove("other items.");
        List<String> real = new ArrayList<>(), copies = new ArrayList<>();
        for (String k : drops.keySet()) (TOOK.matcher(k).find() ? copies : real).add(k);
        for (String k : copies) {
            String base = TOOK.matcher(k).replaceFirst("").trim();
            long n = drops.remove(k);
            if (real.stream().noneMatch(o -> sameDrop(base, o))) drops.merge(base, n, Long::sum); // le message du jeu n'avait pas été lu (dyes)
        }
        s.drops = drops;
    }

    private static String group(Matcher m, String g) {
        try {
            return m.group(g);
        } catch (IllegalArgumentException e) {
            return null; // groupe absent de la regex
        }
    }

    private static long parseLong(String s, long def) {
        if (s == null) return def;
        try {
            return Long.parseLong(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** Activité de la session ouverte la plus récente si elle a bougé depuis moins de {@code within} ms, sinon null. */
    public synchronized String recentActivity(long now, long within) {
        Session s = mostRecentOpen();
        return s != null && now - s.lastEvent <= within ? s.activity : null;
    }

    private Session mostRecentOpen() {
        Session best = null;
        for (Session s : open.values()) if (best == null || s.lastEvent > best.lastEvent) best = s;
        return best;
    }

    /**
     * Objets ajoutés aux sacks (info-bulle d'un message [Sacks]) : seuls ceux listés dans {@code sackLoot}
     * de l'activité en cours (active dans la dernière minute) sont comptés.
     */
    public synchronized int onSackItems(Map<String, Long> items, long now) {
        return onSackItems(items, now, false);
    }

    /** Le sack a transformé ces objets en version Enchanted (comptée à part) : ils ne sont plus là. */
    public synchronized void onSackCompacted(String raw, long qty, long now) {
        Session s = mostRecentOpen();
        if (s == null || now - s.lastEvent > 60_000L || !s.drops.containsKey(raw)) return;
        long left = s.drops.get(raw) - qty;
        if (left > 0) s.drops.put(raw, left);
        else s.drops.remove(raw);
    }

    /**
     * @param noMenu aucun menu ouvert pendant la période du message : en pêchant, un objet inconnu de nos listes
     *               (ajouté au jeu récemment) est alors forcément un drop
     */
    public synchronized int onSackItems(Map<String, Long> items, long now, boolean noMenu) {
        Session s = mostRecentOpen();
        if (s == null || now - s.lastEvent > 60_000L) return 0;
        RateConfig.Activity a = cfg.activity(s.activity);
        if (a == null || a.sackLoot.isEmpty()) return 0;
        int n = 0;
        for (Map.Entry<String, Long> e : items.entrySet()) {
            if (!a.sackLoot.contains(e.getKey())) {
                boolean accept = noMenu && "fishing".equals(a.group) && !e.getKey().endsWith(" Bait") && !e.getKey().startsWith("Obfuscated");
                dropLog.accept((accept ? "NOUVEAU  " : "INCONNU  ") + s.activity + " " + e.getValue() + " " + e.getKey()
                        + (accept ? " : pas dans la liste, compté quand même" : " : pas dans la liste, pas compté"));
                if (!accept) continue;
            }
            long qty = e.getValue();
            long[] c = chatCredit.get(e.getKey());
            if (c != null && now - c[1] < 120_000L && c[0] > 0) { // déjà compté via le chat
                long used = Math.min(qty, c[0]);
                c[0] -= used;
                qty -= used;
            }
            if (qty != e.getValue()) dropLog.accept("SACK  " + s.activity + " " + e.getKey() + " : " + e.getValue() + " dans le sack, "
                    + (e.getValue() - qty) + " déjà compté(s) via le chat");
            if (qty <= 0) continue;
            dropLog.accept("SACK  " + s.activity + " +" + qty + " " + e.getKey());
            s.drops.merge(e.getKey(), qty, Long::sum);
            onDrop.accept(new DropEvent(s.activity, e.getKey(), qty, -1, "SACKS", s));
            n++;
        }
        return n;
    }

    /**
     * Objets apparus dans l'inventaire sans message (Water Hydra Head…), vus par {@link PickupWatch}.
     * Comptés dans la session de pêche en cours s'ils font partie du loot du lieu et que le chat ne les a pas déjà annoncés.
     */
    public synchronized int onPickup(Map<String, Long> items, long now) {
        Session s = recentFishing(now);
        RateConfig.Activity a = s == null ? null : cfg.activity(s.activity);
        if (a == null) return 0;
        int n = 0;
        for (Map.Entry<String, Long> e : items.entrySet()) {
            if (!a.knownLoot.contains(e.getKey())) continue;
            long qty = e.getValue();
            long[] c = chatCredit.get(e.getKey());
            if (c != null && now - c[1] < 120_000L && c[0] > 0) { // déjà compté via le chat
                long used = Math.min(qty, c[0]);
                c[0] -= used;
                qty -= used;
            }
            if (qty <= 0) continue;
            dropLog.accept("INVENTAIRE  " + s.activity + " +" + qty + " " + e.getKey());
            s.drops.merge(e.getKey(), qty, Long::sum);
            onDrop.accept(new DropEvent(s.activity, e.getKey(), qty, -1, "SACKS", s));
            n++;
        }
        return n;
    }

    /** Correction à la main (boutons − et + de l'inventaire) : ajoute ou retire des objets à la session en cours. */
    public synchronized boolean adjustDrop(String activity, String item, long delta) {
        Session s = open.get(activity);
        if (s == null) return false;
        long had = s.drops.getOrDefault(item, 0L), now = Math.max(0, had + delta);
        if (now == had) return false;
        if (now == 0) s.drops.remove(item);
        else s.drops.put(item, now);
        dropLog.accept("MANUEL  " + activity + " " + (delta > 0 ? "+" : "") + (now - had) + " " + item);
        return true;
    }

    /** Clôture les sessions inactives. */
    public synchronized void tick(long now) {
        List<String> toClose = new ArrayList<>();
        for (Map.Entry<String, Session> e : open.entrySet()) {
            // L'API des maires a pu répondre après le début de la session.
            if (e.getValue().mayor == null && mayors != null) e.getValue().setMayor(mayors.current());
            RateConfig.Activity a = cfg.activity(e.getKey());
            long idle = a == null ? 5 * 60_000L : idleMs(a);
            if (now - e.getValue().lastEvent > idle) toClose.add(e.getKey());
        }
        for (String id : toClose) close(id);
    }

    /** Remet la session en cours de cette activité à zéro, sans l'enregistrer (l'historique ne change pas). */
    public synchronized boolean discard(String activity) {
        boolean had = open.remove(activity) != null;
        RateConfig.Activity a = cfg.activity(activity);
        if (a != null && "fishing".equals(a.group)) clearPending();
        return had;
    }

    /** Remet une session en cours effacée par erreur (annulation). */
    public synchronized void restore(Session s) {
        open.putIfAbsent(s.activity, s);
    }

    /** Oublie toutes les sessions en cours sans les enregistrer. */
    public synchronized void discardAll() {
        open.clear();
        clearPending();
        chatCredit.clear();
    }

    /** Journal des drops comptés ou ignorés (diagnostic, fichier drops_log.txt). */
    public static java.util.function.Consumer<String> dropLog = l -> {};

    public synchronized void closeAll() {
        for (String id : new ArrayList<>(open.keySet())) close(id);
    }

    private void close(String id) {
        Session s = open.remove(id);
        if (s == null) return;
        s.end = s.lastEvent;
        s.closed = true;
        s.dropValue = prices.value(s.drops);
        if (s.eventCount() >= 2) { // ignore les sessions d'un seul message
            history.add(s);
            onClose.accept(s);
        }
    }

    public synchronized Session current(String activity) {
        if (Spooky.ID.equals(activity)) return Spooky.current(open.values());
        if (AllFishing.ID.equals(activity)) return AllFishing.current(open.values());
        return open.get(activity);
    }

    public synchronized List<Session> openSessions() {
        return new ArrayList<>(open.values());
    }
}

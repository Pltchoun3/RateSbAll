package fr.rate.core;

import com.google.gson.Gson;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Calculateur « Minion rentable » : profit par jour de chaque type de minion pour une configuration donnée
 * (tier, carburant, upgrades, coffre, entonnoir, bonus de l'île), ou avec le meilleur carburant et les meilleurs upgrades.
 * <ul>
 *   <li>temps entre actions = base / (1 + somme des bonus) ({@link MinionSpeed}) ; une récolte toutes les 2 actions (1 pour Fishing et Sponge) ;</li>
 *   <li>quantités moyennes par récolte, compactage et upgrades : rate_minion_calc.json ;</li>
 *   <li>ce qui dépasse le stockage entre deux visites part dans l'entonnoir (prix NPC × 50 ou 70 %), ou est perdu.</li>
 * </ul>
 */
public final class MinionProfit {
    private MinionProfit() {}

    // ------------------------------------------------------------------ données

    public static final class Item {
        public String n;
        public double npc;
        /** [objet obtenu, quantité nécessaire, quantité obtenue] */
        Object[] compact, block;
    }

    /** Un carburant ou un upgrade. */
    public static final class Mod {
        public String id, name, kind, desc;
        public double speed;
        /** Durée d'un carburant, 0 = illimité. */
        public double hours;
        public double mult = 1;
        /** Type ou catégorie de minion qui l'accepte, null = tous. */
        public String only;
        /** Un seul par île : jamais proposé par le choix automatique. */
        public boolean single;
        /** Deux du même s'additionnent dans un minion. */
        public boolean stack;
        boolean smelt;
        String compact;
        double token;
        Map<String, Double> bonus, add, spread, every;
        Map<String, Map<String, Double>> replace;
        /** Carburant Inferno : 1 = Fuel, 2 = Heavy, 3 = Hypergolic. */
        public int grade;
        String special;
        double amount;

        public boolean fuel() {
            return "fuel".equals(kind);
        }

        public boolean fits(String type) {
            if (only == null || only.equals(type)) return true;
            Minion m = data().minions.get(type);
            return m != null && m.tags.contains(only);
        }
    }

    static final class Minion {
        List<String> tags = List.of();
        Map<String, Double> drops = Map.of();
        int actions = 2;
        /** Ce que coûte chaque tier depuis le précédent : ID → quantité (COIN = pièces, @T1 = ne se fabrique pas). */
        Map<String, Map<String, Double>> cost = Map.of();
    }

    static final class Data {
        Map<String, Minion> minions = Map.of();
        Map<String, Item> items = Map.of();
        Map<String, String> smelt = Map.of();
        Map<String, Object[]> tokens = Map.of();
        /** Craft des upgrades et carburants illimités, pour ceux qui n'ont pas de prix de vente. */
        Map<String, Map<String, Double>> recipes = Map.of();
        Map<String, Double> infernoRares = Map.of();
        List<Mod> mods = List.of();
    }

    private static Data data;

    static synchronized Data data() {
        if (data != null) return data;
        try (var in = MinionProfit.class.getResourceAsStream("/rate_minion_calc.json")) {
            if (in != null) data = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Data.class);
        } catch (Exception e) {
            System.err.println("[Rate] Données du calculateur de minions illisibles : " + e);
        }
        if (data == null) data = new Data();
        return data;
    }

    public static List<Mod> mods(boolean fuel) {
        List<Mod> out = new ArrayList<>();
        for (Mod m : data().mods) if (m.fuel() == fuel) out.add(m);
        return out;
    }

    public static Mod mod(String id) {
        for (Mod m : data().mods) if (m.id.equals(id)) return m;
        return null;
    }

    public static boolean has(String type, String tag) {
        Minion m = data().minions.get(type);
        return m != null && m.tags.contains(tag);
    }

    public static String itemName(String id) {
        Item i = data().items.get(id);
        return i == null || i.n == null ? id : i.n;
    }

    // ------------------------------------------------------------------ configuration du joueur

    /** AUTO = le meilleur, AUTO_DAY = le meilleur qui tient 24 h, AUTO_PERM = le meilleur illimité. */
    public static final String AUTO = "AUTO", AUTO_DAY = "AUTO_DAY", AUTO_PERM = "AUTO_PERM", NONE = "NONE";
    /** Tier choisi pour chaque minion d'après ce que coûte son craft. */
    public static final int BEST_TIER = -1;
    public static final int[] CHESTS = {0, 3, 9, 15, 21, 27};
    public static final double[] HOPPERS = {0, 0.5, 0.7};

    /** Configuration choisie dans l'écran, enregistrée avec les réglages. */
    public static final class Setup {
        /** {@link #BEST_TIER} = le plus rentable, 0 = le maximum, sinon le tier voulu. */
        @com.google.gson.annotations.SerializedName("tierPick")
        public int tier = BEST_TIER;
        /** Jours sur lesquels le craft doit être remboursé ; 0 = coût du craft ignoré. */
        public int horizon = 30;
        @com.google.gson.annotations.SerializedName("fuelPick")
        public String fuel = AUTO_DAY;
        public String up1 = AUTO, up2 = AUTO;
        /** Rang dans {@link #CHESTS} et {@link #HOPPERS}. */
        public int chest = 4, hopper = 2;
        /** Heures entre deux visites. */
        public int visitH = 24;
        /** OFFER = ordre de vente, INSTA = vente immédiate, NPC. */
        public String sell = "OFFER";
        public int count = 25;
        // ---- bonus externes
        public int beacon = 0;
        public boolean scorched, infusion, freeWill, postcard;
        /** 0 = aucun, 1 = Farm Crystal, 2 = Cornucopia Crystal. */
        public int farmCrystal = 0;
        /** Minions de farming différents posés (Cornucopia : +1 % chacun). */
        public int uniqueFarming = 5;
        public boolean woodCrystal, mithrilCrystal, winterCrystal;
        /** 0 = aucun, 1 = Potato Talisman, 2 = Potato Ring. */
        public int potato = 0;
        /** Pet équipé, seulement quand tu restes sur l'île. */
        public String pet = NONE;
        /** AUTO = le maire en place, sinon NONE, COLE ou DERPY. */
        public String mayor = AUTO;
    }

    /** Pets de niveau 100 : +30 % sur ces minions. */
    public static final Map<String, List<String>> PETS = new LinkedHashMap<>();
    static {
        PETS.put("Rabbit", List.of("crop"));
        PETS.put("Ocelot", List.of("foraging"));
        PETS.put("Spider", List.of("SPIDER", "CAVESPIDER", "TARANTULA"));
        PETS.put("Magma Cube", List.of("SLIME", "MAGMA_CUBE"));
        PETS.put("Pigman", List.of("PIG"));
        PETS.put("Snail", List.of("RED_SAND"));
    }

    /** Prix du marché. Chaque méthode renvoie 0 si le prix est inconnu. */
    public interface Market {
        /** Vente d'un objet, taxe déduite. */
        double sell(String id, String name);

        double npc(String id);

        double buy(Mod mod);

        /** Prix d'un Capsaicin Eyedrops (24 h pour un minion), 0 si inconnu. */
        default double eyedrops() {
            return 0;
        }

        /** Achat d'un objet de craft. */
        default double cost(String id, String name) {
            return 0;
        }

        /** Vente immédiate, taxe déduite : pour ce que les ordres de vente n'écoulent pas. */
        default double insta(String id) {
            return 0;
        }

        /** Quantité achetée au Bazaar par semaine, -1 si inconnue. */
        double weekly(String id);
    }

    /** @param amount par jour, @param hopper vendu par l'entonnoir */
    public record Line(String id, double amount, double value, boolean hopper) {}

    /**
     * @param speedPct   somme des bonus (hors carburant Inferno, qui multiplie)
     * @param fillH      heures avant que le stockage soit plein (infini s'il ne se remplit pas entre deux visites)
     * @param lostPct    part de la production perdue faute de place
     * @param noPrice    carburant sans prix connu : son coût n'est pas compté
     * @param thin       le Bazaar n'achète pas assez de l'objet principal pour tous tes minions, ou son prix est instable
     */
    public record Result(String type, int tier, Mod fuel, Mod up1, Mod up2, double seconds, double speedPct, List<Line> lines,
                         double value, double fuelCost, double fillH, double lostPct, boolean noPrice, boolean thin, Cost craft, double gear) {
        public double net() {
            return value - fuelCost;
        }

        /** Craft du minion, upgrades et carburant illimité. */
        public double invest() {
            return craft.coins() + gear;
        }

        /** Jours pour rembourser ce que le minion a coûté, infini s'il ne rapporte rien. */
        public double payback() {
            return net() <= 0 ? Double.POSITIVE_INFINITY : invest() / net();
        }

        /** Profit par jour une fois le coût étalé sur {@code horizon} jours. */
        public double score(int horizon) {
            return horizon <= 0 ? net() : net() - invest() / horizon;
        }
    }

    /** @param extra ce qui ne s'achète pas en pièces ou n'a pas de prix connu : « 75 Pelts » */
    public record Cost(double coins, List<String> extra) {
        static final Cost FREE = new Cost(0, List.of());
    }

    /** Prix d'un objet : à l'achat, ou en le fabriquant si c'est moins cher ou s'il ne se vend pas. 0 si inconnu. */
    static double priceOrCraft(String id, double market, Market m, int depth) {
        Map<String, Double> r = depth > 4 ? null : data().recipes.get(id);
        if (r == null) return market;
        double sum = 0;
        for (Map.Entry<String, Double> e : r.entrySet()) {
            double p = priceOrCraft(e.getKey(), m.cost(e.getKey(), itemName(e.getKey())), m, depth + 1);
            if (p <= 0) return market; // un ingrédient sans prix : on ne sait pas
            sum += p * e.getValue();
        }
        return market > 0 ? Math.min(market, sum) : sum;
    }

    /** Ce que coûte un minion de ce tier fabriqué depuis le tier I. */
    public static Cost craft(String type, int tier, Market market) {
        Minion m = data().minions.get(type);
        MinionData.Type t = MinionData.type(type);
        if (m == null || t == null) return Cost.FREE;
        double coins = 0;
        Map<String, Double> missing = new LinkedHashMap<>();
        for (int k = 1; k <= tier; k++) {
            for (Map.Entry<String, Double> e : m.cost.getOrDefault(String.valueOf(k), Map.of()).entrySet()) {
                if (e.getKey().equals("COIN")) {
                    coins += e.getValue();
                    continue;
                }
                String name = e.getKey().equals("@T1") ? t.name + " I" : itemName(e.getKey());
                double p = market.cost(e.getKey(), name);
                if (p > 0) coins += p * e.getValue();
                else missing.merge(name, e.getValue(), Double::sum);
            }
        }
        List<String> extra = new ArrayList<>();
        missing.forEach((n, q) -> extra.add(q == 1 ? n : Stats.fmt(q) + " " + n));
        return new Cost(coins, extra);
    }

    // ------------------------------------------------------------------ calcul

    /** Bonus externes et propres au minion (+%), par nom, sans le carburant ni les upgrades. */
    public static Map<String, Double> bonuses(String type, Setup s, String mayor) {
        Map<String, Double> b = new LinkedHashMap<>();
        if (s.beacon > 0) b.put("Balise " + MinionData.roman(s.beacon), 2.0 * s.beacon + (s.scorched ? 1 : 0));
        if (s.infusion) b.put("Mithril Infusion", 10.0);
        if (s.freeWill) b.put("Free Will", 10.0);
        if (s.postcard) b.put("Postcard", 5.0);
        if (has(type, "crop") || has(type, "animal")) {
            if (s.farmCrystal == 1) b.put("Farm Crystal", 10.0);
            if (s.farmCrystal == 2) b.put("Cornucopia Crystal", 10.0 + Math.max(0, s.uniqueFarming));
        }
        if (s.woodCrystal && has(type, "foraging")) b.put("Woodcutting Crystal", 10.0);
        if (s.mithrilCrystal && has(type, "mining")) b.put("Mithril Crystal", 10.0);
        if (s.winterCrystal && has(type, "winter")) b.put("Winter Crystal", 5.0);
        if (type.equals("POTATO") && s.potato > 0) b.put(s.potato == 1 ? "Potato Talisman" : "Potato Ring", 5.0 * s.potato);
        List<String> pet = PETS.get(s.pet);
        if (pet != null) for (String t : pet) if (t.equals(type) || has(type, t)) b.put("Pet " + s.pet, 30.0);
        if ("COLE".equals(mayor) && has(type, "mining")) b.put("Cole", 25.0);
        double celsius = MinionSpeed.celsius(type, s.count);
        if (celsius > 0) b.put("Rising Celsius", celsius);
        return b;
    }

    private static double[] step(Object[] c) {
        return new double[]{((Number) c[1]).doubleValue(), ((Number) c[2]).doubleValue()};
    }

    /** Production de {@code hours} heures, rangée par les compacteurs. */
    private static Map<String, Double> pack(Map<String, Double> perHour, double hours, boolean block, boolean compact) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : perHour.entrySet()) out.merge(e.getKey(), e.getValue() * hours, Double::sum);
        if (!block && !compact) return out;
        Map<String, Item> items = data().items;
        for (int pass = 0; pass < 2; pass++) { // d'abord les blocs si demandé, puis l'enchanté
            if (pass == 0 && (!block || compact) || pass == 1 && !compact) continue;
            List<String> todo = new ArrayList<>(out.keySet());
            for (int i = 0; i < todo.size(); i++) {
                String id = todo.get(i);
                Item it = items.get(id);
                Object[] c = it == null ? null : pass == 0 ? it.block : it.compact;
                if (c == null) continue;
                double[] n = step(c);
                double have = out.getOrDefault(id, 0.0), times = Math.floor(have / n[0] + 1e-9);
                if (times <= 0) continue;
                out.put(id, have - times * n[0]);
                out.merge((String) c[0], times * n[1], Double::sum);
                todo.add((String) c[0]);
            }
        }
        return out;
    }

    private static int slots(Map<String, Double> items) {
        int n = 0;
        for (double v : items.values()) n += (int) Math.ceil(Math.floor(v + 1e-9) / 64);
        return n;
    }

    public static Result compute(String type, Setup s, Mod fuel, Mod up1, Mod up2, String mayor, boolean eyedrops, Market market) {
        MinionData.Type t = MinionData.type(type);
        if (t == null) return null;
        int tier = s.tier <= 0 ? t.maxTier() : Math.min(s.tier, t.maxTier());
        return compute(type, tier, craft(type, tier, market), s, fuel, up1, up2, mayor, eyedrops, market);
    }

    static Result compute(String type, int tier, Cost craft, Setup s, Mod fuel, Mod up1, Mod up2, String mayor, boolean eyedrops, Market market) {
        MinionData.Type t = MinionData.type(type);
        Minion m = data().minions.get(type);
        if (t == null || m == null) return null;
        MinionData.Tier base = t.tier(tier);
        if (base == null || base.seconds() <= 0) return null;
        if (fuel != null && !fuel.fits(type)) fuel = null;
        if (up1 != null && !up1.fits(type)) up1 = null;
        if (up2 != null && (!up2.fits(type) || up2 == up1 && !up2.stack)) up2 = null;
        List<Mod> ups = new ArrayList<>(2);
        if (up1 != null) ups.add(up1);
        if (up2 != null) ups.add(up2);

        // ---- vitesse
        double pct = 0;
        for (double v : bonuses(type, s, mayor).values()) pct += v;
        for (Mod u : ups) pct += u.speed;
        boolean inferno = fuel != null && fuel.grade > 0;
        if (fuel != null && !inferno) {
            pct += fuel.speed;
            if (fuel.bonus != null) for (Map.Entry<String, Double> e : fuel.bonus.entrySet()) if (has(type, e.getKey())) pct += e.getValue();
        }
        double sec = base.seconds() / (1 + pct / 100) / (inferno ? 1 + fuel.speed / 100 : 1);

        // ---- objets par récolte
        boolean smelt = false, block = false, compact = false;
        double mult = "DERPY".equals(mayor) ? 2 : 1, token = 0;
        if (fuel != null) mult *= fuel.mult;
        Map<String, Double> raw = new LinkedHashMap<>(m.drops);
        if (inferno) {
            raw.clear();
            raw.put("CRUDE_GABAGOOL", 0.2);
            raw.merge(fuel.special, 0.8 * fuel.amount, Double::sum);
        }
        Map<String, Double> spread = new LinkedHashMap<>(), every = new LinkedHashMap<>();
        for (Mod u : ups) {
            mult *= u.mult;
            smelt |= u.smelt;
            block |= "block".equals(u.compact);
            compact |= "compact".equals(u.compact);
            token += u.token;
            if (u.add != null) u.add.forEach((k, v) -> raw.merge(k, v, Double::sum));
            if (u.spread != null) spread.putAll(u.spread);
            if (u.every != null) every.putAll(u.every);
        }
        if (fuel != null && fuel.every != null) every.putAll(fuel.every);
        Map<String, Double> per = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : raw.entrySet()) {
            Map<String, Double> to = null;
            for (Mod u : ups) if (u.replace != null && u.replace.containsKey(e.getKey())) to = u.replace.get(e.getKey());
            if (fuel != null && fuel.replace != null && fuel.replace.containsKey(e.getKey())) to = fuel.replace.get(e.getKey());
            if (to == null && smelt && data().smelt.containsKey(e.getKey())) to = Map.of(data().smelt.get(e.getKey()), 1.0);
            if (to == null) per.merge(e.getKey(), e.getValue(), Double::sum);
            else for (Map.Entry<String, Double> r : to.entrySet()) per.merge(r.getKey(), e.getValue() * r.getValue(), Double::sum);
        }
        double total = 0;
        for (double v : per.values()) total += v;
        for (Map.Entry<String, Double> e : spread.entrySet()) per.merge(e.getKey(), total * e.getValue(), Double::sum);
        Object[] tk = data().tokens.get(type);
        if (token > 0 && tk != null) per.merge((String) tk[0], token * ((Number) tk[1]).doubleValue(), Double::sum);
        if (inferno && fuel.grade == 3) {
            for (Map.Entry<String, Double> e : data().infernoRares.entrySet()) {
                per.merge(e.getKey(), e.getValue() * (eyedrops ? 1.3 : 1) * (e.getKey().equals("INFERNO_APEX") && tier >= 10 ? 2 : 1), Double::sum);
            }
        }
        double harvestsH = 3600 / (sec * m.actions) * mult;
        Map<String, Double> hour = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : per.entrySet()) if (e.getValue() > 0) hour.put(e.getKey(), e.getValue() * harvestsH);
        for (Map.Entry<String, Double> e : every.entrySet()) hour.merge(e.getKey(), 1 / e.getValue(), Double::sum);
        if (inferno && fuel.grade == 3) hour.merge("HYPERGOLIC_IONIZED_CERAMICS", 1 / fuel.hours, Double::sum);

        // ---- stockage entre deux visites
        int cap = Math.max(1, base.storage() / 64) + CHESTS[Math.max(0, Math.min(s.chest, CHESTS.length - 1))];
        double visit = Math.max(1, s.visitH), kept = visit, fill = Double.POSITIVE_INFINITY;
        Map<String, Double> stored = pack(hour, visit, block, compact);
        if (slots(stored) > cap) {
            double lo = 0, hi = visit;
            for (int i = 0; i < 24; i++) {
                double mid = (lo + hi) / 2;
                if (slots(pack(hour, mid, block, compact)) > cap) hi = mid;
                else lo = mid;
            }
            fill = kept = lo;
            stored = pack(hour, kept, block, compact);
        }
        double day = 24 / visit, value = 0, best = -1;
        boolean thin = false;
        List<Line> lines = new ArrayList<>();
        for (Map.Entry<String, Double> e : stored.entrySet()) {
            double n = e.getValue() * day;
            if (n < 1e-9) continue;
            double npc = market.npc(e.getKey()), v = n * ("NPC".equals(s.sell) ? npc : Math.max(npc, market.sell(e.getKey(), itemName(e.getKey()))));
            boolean over = false;
            if ("OFFER".equals(s.sell) && v > n * npc + 1e-9) {
                // un ordre de vente ne part que si des joueurs achètent : au plus 10 % de leurs achats, le reste en vente immédiate
                double week = market.weekly(e.getKey()), room = week < 0 ? n : week * SHARE / 7 / Math.max(1, s.count);
                if (n > room) {
                    v = v / n * room + (n - room) * Math.max(npc, market.insta(e.getKey()));
                    over = true;
                }
            }
            lines.add(new Line(e.getKey(), n, v, false));
            value += v;
            if (v > best) {
                best = v;
                thin = over;
            }
        }
        double hopper = HOPPERS[Math.max(0, Math.min(s.hopper, HOPPERS.length - 1))], lost = 0;
        if (kept < visit) {
            if (hopper <= 0) {
                lost = 1 - kept / visit;
            } else {
                for (Map.Entry<String, Double> e : hour.entrySet()) {
                    double n = e.getValue() * (visit - kept) * day, v = n * market.npc(e.getKey()) * hopper;
                    lines.add(new Line(e.getKey(), n, v, true));
                    value += v;
                }
            }
        }
        lines.sort((a, b) -> Double.compare(b.value(), a.value()));
        double cost = 0;
        boolean noPrice = false;
        if (fuel != null && fuel.hours > 0) {
            double p = market.buy(fuel);
            if (p > 0) cost = p * 24 / fuel.hours;
            else noPrice = true;
            if (eyedrops && inferno && fuel.grade == 3) { // une dose par minion et par jour
                double eye = market.eyedrops();
                if (eye > 0) cost += eye;
                else noPrice = true;
            }
        }
        double gear = 0;
        List<Mod> bought = new ArrayList<>(ups);
        if (fuel != null && fuel.hours <= 0) bought.add(fuel);
        for (Mod u : bought) {
            double p = market.buy(u);
            if (p > 0) {
                gear += p;
            } else { // prix inconnu : signalé avec ce qui ne s'achète pas en pièces
                List<String> extra = new ArrayList<>(craft.extra());
                extra.add(u.name);
                craft = new Cost(craft.coins(), extra);
            }
        }
        return new Result(type, tier, fuel, up1, up2, sec, pct, lines, value, cost, fill, lost, noPrice, thin, craft, gear);
    }

    /** Ce même minion, avec le même équipement, à chaque tier. */
    public static List<Result> tiers(Result r, Setup s, String mayor, boolean eyedrops, Market market) {
        List<Result> out = new ArrayList<>();
        for (int k = 1; k <= MinionData.type(r.type()).maxTier(); k++) {
            Result o = compute(r.type(), k, craft(r.type(), k, market), s, r.fuel(), r.up1(), r.up2(), mayor, eyedrops, market);
            if (o != null) out.add(o);
        }
        return out;
    }

    private static Result bestTier(Result r, Setup s, String mayor, boolean eyedrops, Market market) {
        Result best = r;
        for (Result o : tiers(r, s, mayor, eyedrops, market)) if (o.score(s.horizon) > best.score(s.horizon) + 1e-6) best = o;
        return best;
    }

    /** Meilleur carburant et meilleurs upgrades pour ce type ; ce qui est choisi à la main n'est pas touché. */
    public static Result best(String type, Setup s, String mayor, boolean eyedrops, Market market) {
        MinionData.Type t = MinionData.type(type);
        if (t == null) return null;
        Result r = best(type, s.tier <= 0 ? t.maxTier() : Math.min(s.tier, t.maxTier()), s, mayor, eyedrops, market);
        if (r == null || s.tier != BEST_TIER) return r;
        // le meilleur équipement dépend un peu du tier, et l'inverse : on affine deux fois
        for (int i = 0; i < 2; i++) {
            Result b = bestTier(r, s, mayor, eyedrops, market);
            if (b.tier() == r.tier()) break;
            Result again = best(type, b.tier(), s, mayor, eyedrops, market);
            r = again != null && again.score(s.horizon) > b.score(s.horizon) ? again : b;
        }
        return r;
    }

    private static Result best(String type, int tier, Setup s, String mayor, boolean eyedrops, Market market) {
        Cost craft = craft(type, tier, market);
        List<Mod> fuels = options(s.fuel, true, type), a = options(s.up1, false, type), b = options(s.up2, false, type);
        if (s.horizon > 0) { // sans prix connu, impossible de dire si l'achat vaut le coup
            for (List<Mod> l : List.of(fuels, a, b)) if (l.size() > 1) l.removeIf(m -> m != null && m.hours <= 0 && market.buy(m) <= 0);
        }
        Result best = null;
        for (Mod f : fuels) {
            if (s.fuel != null && s.fuel.startsWith(AUTO) && f != null && f.hours > 0 && market.buy(f) <= 0) continue; // coût inconnu : on ne peut pas le conseiller
            for (int i = 0; i < a.size(); i++) {
                for (int j = 0; j < b.size(); j++) {
                    if (AUTO.equals(s.up1) && AUTO.equals(s.up2) && j < i) continue; // même paire dans l'autre sens
                    if (a.get(i) != null && a.get(i) == b.get(j) && !a.get(i).stack) continue;
                    Result r = compute(type, tier, craft, s, f, a.get(i), b.get(j), mayor, eyedrops, market);
                    if (r != null && (best == null || r.score(s.horizon) > best.score(s.horizon) + 1e-6)) best = r;
                }
            }
        }
        // les deux choisis à la main et identiques : le second ne sert à rien, mais on affiche quand même le résultat
        return best != null ? best : compute(type, tier, craft, s, fuels.get(0), a.get(0), null, mayor, eyedrops, market);
    }

    private static List<Mod> options(String id, boolean fuel, String type) {
        List<Mod> out = new ArrayList<>();
        if (id == null || !id.startsWith(AUTO)) {
            Mod m = id == null || NONE.equals(id) ? null : mod(id);
            out.add(m != null && m.fits(type) ? m : null);
            return out;
        }
        out.add(null);
        for (Mod m : mods(fuel)) {
            if (m.single || !m.fits(type)) continue;
            if (fuel && m.hours > 0 && (AUTO_PERM.equals(id) || AUTO_DAY.equals(id) && m.hours < 24)) continue;
            out.add(m);
        }
        return out;
    }

    /** Tous les minions, du plus rentable au moins rentable. @param stop calcul à abandonner (la configuration a changé) */
    public static List<Result> ranking(Setup s, String mayor, boolean eyedrops, Market market, BooleanSupplier stop) {
        List<Result> out = new ArrayList<>();
        for (MinionData.Type t : MinionData.all()) {
            if (stop.getAsBoolean()) return null;
            Result r = best(t.id, s, mayor, eyedrops, market);
            if (r != null) out.add(r);
        }
        out.sort((x, y) -> Double.compare(y.score(s.horizon), x.score(s.horizon)));
        return out;
    }

    /** « COLE », « DERPY » ou « NONE » d'après le maire et ses perks. */
    public static String mayorOf(Setup s, Mayors.Term now) {
        if (!AUTO.equals(s.mayor)) return s.mayor;
        if (now == null) return NONE;
        for (String p : now.perks == null ? List.<String>of() : now.perks) {
            String c = p.toUpperCase(java.util.Locale.ROOT);
            if (c.contains("TURBO MINIONS")) return "DERPY";
            if (c.contains("PROSPECTION")) return "COLE";
        }
        return NONE;
    }

    /** Tous les objets dont le calculateur a besoin, ce que vendent les minions d'abord. */
    public static List<String> priceIds(Prices p) {
        java.util.Set<String> first = new java.util.LinkedHashSet<>(), out = new java.util.LinkedHashSet<>();
        for (Minion m : data().minions.values()) first.addAll(m.drops.keySet());
        for (String id : first) {
            String at = id;
            for (int i = 0; i < 4 && at != null && out.add(at); i++) {
                Item it = data().items.get(at);
                at = it == null || it.compact == null ? null : (String) it.compact[0];
            }
        }
        out.addAll(data().items.keySet());
        out.add(InfernoModel.EYEDROPS_ID);
        List<String> ids = new ArrayList<>();
        for (String id : out) if (p.bazaarSell(id) > 0 || p.bazaarOffer(id) > 0) ids.add(id);
        return ids;
    }

    /** Copie pour le calcul en arrière-plan. */
    public static Setup copy(Setup s) {
        Gson g = new Gson();
        return g.fromJson(g.toJson(s), Setup.class);
    }

    /** Part des achats de la semaine que tes ordres de vente peuvent prendre. */
    private static final double SHARE = 0.1;
    /** Taxe du Bazaar sur les ventes. */
    static final double TAX = 1 - 0.0125;

    /** Marché réel : Bazaar (l'hôtel des ventes pour ce qui n'y est pas), prix saisis à la main pour les carburants. */
    public static Market market(Prices p, DayPrices days, String sell, java.util.function.ToDoubleFunction<String> manualFuel) {
        Map<String, Double> cache = new java.util.concurrent.ConcurrentHashMap<>();
        return new Market() {
            /** Prix d'hier si on l'a, sinon celui du moment. */
            private double insta0(String id) {
                double d = days == null ? -1 : days.insta(id);
                return Math.max(0, d > 0 ? d : p.bazaarSell(id));
            }

            private double offer0(String id) {
                double d = days == null ? -1 : days.offer(id);
                return Math.max(0, d > 0 ? d : p.bazaarOffer(id));
            }

            @Override
            public double insta(String id) {
                return insta0(id) * TAX;
            }

            @Override
            public double sell(String id, String name) {
                return cache.computeIfAbsent(id, k -> {
                    double insta = insta0(k), offer = offer0(k);
                    // hors Bazaar : l'hôtel des ventes seulement pour les vrais objets rares. Un Block of Diamond posé à
                    // 5 000 pièces par un troll ne vaut pas ce prix pour les milliers que sort un minion.
                    if (insta <= 0 && offer <= 0) return data().infernoRares.containsKey(k) ? Math.max(0, p.quote(name, Prices.Source.AH).price()) : 0;
                    // ordre de vente d'un objet que presque personne n'achète : prix fantaisiste, on garde la vente immédiate
                    boolean real = p.bazaarWeekly(k) < 0 || p.bazaarWeekly(k) >= 1000;
                    return ("INSTA".equals(sell) || !real || offer <= 0 ? insta : offer) * TAX;
                });
            }

            @Override
            public double npc(String id) {
                double v = p.npcById(id);
                Item i = v > 0 ? null : data().items.get(id);
                return v > 0 ? v : i == null ? 0 : i.npc;
            }

            @Override
            public double buy(Mod f) {
                Double known = cache.get("buy:" + f.id);
                if (known != null) return known;
                double v = manualFuel.applyAsDouble(f.name);
                if (v <= 0) v = priceOrCraft(f.id, cost(f.id, f.name), this, 0);
                cache.put("buy:" + f.id, v);
                return v;
            }

            @Override
            public double eyedrops() {
                return cache.computeIfAbsent("eyedrops", k -> {
                    double mine = manualFuel.applyAsDouble(InfernoModel.EYEDROPS);
                    return mine > 0 ? mine : cost(InfernoModel.EYEDROPS_ID, InfernoModel.EYEDROPS);
                });
            }

            @Override
            public double cost(String id, String name) {
                return cache.computeIfAbsent("cost:" + (id.equals("@T1") ? name : id), k -> {
                    double v = offer0(id);
                    return v > 0 ? v : Math.max(0, p.quote(name, Prices.Source.AH).price());
                });
            }

            @Override
            public double weekly(String id) {
                // ordre de vente plus de 3 fois au-dessus de la vente immédiate : prix instable, tout est compté en vente immédiate
                if ("OFFER".equals(sell) && insta0(id) > 0 && offer0(id) > 3 * insta0(id)) return 0;
                return p.bazaarWeekly(id);
            }
        };
    }
}

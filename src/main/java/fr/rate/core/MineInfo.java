package fr.rate.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ce que le jeu écrit déjà pendant que tu mines, réuni en un seul endroit : commissions, pity du mineshaft, capacité de la pioche,
 * froid, Sky Mall, événement en cours. Tout vient du Tab, du scoreboard et du chat.
 */
public final class MineInfo {
    /** @param progress de 0 à 1 */
    public record Commission(String name, double progress, boolean done) {}

    public List<Commission> commissions = List.of();
    /** Pity du mineshaft (sur 2000), -1 si le Tab ne la montre pas. */
    public int pity = -1;
    /** Capacité de la pioche et son état (« Available » ou « 23s »), ou null. */
    public String ability, abilityState;
    public int cold;
    public String skyMall, event;
    public long eventEnd, lastShaft, shaftSince;

    private static final Pattern COMMISSION = Pattern.compile("^([A-Z][^:]{2,60}): (DONE|[\\d.,]+%)$");
    private static final Pattern PITY = Pattern.compile("^Glacite Mineshafts: ([\\d,]+)/2,?000");
    private static final Pattern ABILITY = Pattern.compile("^(Pickobulus|Mining Speed Boost|Vein Seeker|Maniac Miner|Hazardous Miner|Gemstone Infusion|Sheer Force|Anomalous Desire|Tunnel Vision): (.+)$");
    private static final Pattern COLD = Pattern.compile("Cold: -?(\\d+)");
    private static final Pattern EVENT = Pattern.compile("^(2X POWDER|GONE WITH THE WIND|BETTER TOGETHER|GOBLIN RAID|RAFFLE|MITHRIL GOURMAND) (STARTED|ENDED)!");
    private static final Pattern SOON = Pattern.compile("The (.+?) event starts in (\\d+) seconds");
    private static final Map<String, Long> LENGTH = Map.of("2X POWDER", 900L, "GONE WITH THE WIND", 1080L, "BETTER TOGETHER", 1080L,
            "GOBLIN RAID", 300L, "RAFFLE", 160L, "MITHRIL GOURMAND", 600L);

    /** Une alerte à montrer : sa clé de réglage et son texte. */
    public record Alert(String key, String text) {}

    /** Lignes du Tab, sans couleurs. @return les commissions qui viennent d'être finies */
    public List<Alert> onTab(List<String> tab) {
        List<Commission> now = new ArrayList<>();
        boolean in = false;
        int p = -1;
        String ab = null, state = null;
        for (String l : tab) {
            String s = l.trim();
            Matcher m = PITY.matcher(s);
            if (m.find()) p = Integer.parseInt(m.group(1).replace(",", ""));
            m = ABILITY.matcher(s);
            if (m.find()) {
                ab = m.group(1);
                state = m.group(2);
            }
            if (s.startsWith("Commissions")) {
                in = true;
                continue;
            }
            if (!in) continue;
            m = COMMISSION.matcher(s);
            if (!m.matches()) {
                in = false;
                continue;
            }
            boolean done = m.group(2).equals("DONE");
            now.add(new Commission(m.group(1), done ? 1 : number(m.group(2)) / 100, done));
        }
        List<Alert> out = new ArrayList<>();
        for (Commission c : now) {
            if (!c.done()) continue;
            for (Commission old : commissions) if (old.name().equals(c.name()) && !old.done()) out.add(new Alert("comm", c.name() + " ✔"));
        }
        commissions = now;
        pity = p;
        if ("Available".equals(state) && ab.equals(ability) && !"Available".equals(abilityState)) out.add(new Alert("ability", ab));
        ability = ab;
        abilityState = state;
        return out;
    }

    private static double number(String s) {
        try {
            return Double.parseDouble(s.replace("%", "").replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Scoreboard. @return l'alerte de froid, une seule fois par montée */
    public Alert onBoard(List<String> board, int limit) {
        int c = 0;
        for (String l : board) {
            Matcher m = COLD.matcher(l);
            if (m.find()) c = Integer.parseInt(m.group(1));
        }
        int before = cold;
        cold = c;
        return before < limit && c >= limit ? new Alert("cold", "Cold " + c) : null;
    }

    private boolean buffNext;

    /** @return l'alerte de ce message, ou null */
    public Alert onChat(String raw, long now) {
        String s = Tracker.clean(raw);
        if (s.startsWith("New day! Your Sky Mall buff changed")) buffNext = true;
        else if (s.startsWith("New buff: ") && buffNext) {
            buffNext = false;
            skyMall = s.substring(10).replaceAll("\\.$", "");
        }
        Matcher m = EVENT.matcher(s);
        if (m.find()) {
            boolean start = m.group(2).equals("STARTED");
            event = start ? title(m.group(1)) : null;
            eventEnd = start ? now + LENGTH.get(m.group(1)) * 1000 : 0;
            return start ? new Alert("event", event) : null;
        }
        m = SOON.matcher(s);
        if (m.find()) return new Alert("event", m.group(1) + " · " + m.group(2) + "s");
        if (s.startsWith("WOW! You found a Glacite Mineshaft portal")) {
            lastShaft = now;
            return new Alert("shaft", "Mineshaft !");
        }
        if (s.startsWith("EXCAVATOR! You found a Suspicious Scrap")) return new Alert("scrap", "Suspicious Scrap");
        if (s.startsWith("A Golden Goblin has spawned")) return new Alert("goblin", "Golden Goblin");
        if (s.startsWith("A Diamond Goblin has spawned")) return new Alert("goblin", "Diamond Goblin");
        return null;
    }

    private static String title(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.toLowerCase(Locale.ROOT).split(" ")) b.append(b.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }

    /** Chance d'un mineshaft au prochain bloc d'après la pity, sans tes perks. */
    public double shaftChance() {
        return pity < 0 ? 0 : 1.0 / Math.max(1, 2000 - pity);
    }

    /** Changement de serveur. */
    public void reset() {
        commissions = List.of();
        pity = -1;
        ability = abilityState = null;
        cold = 0;
        shaftSince = 0;
    }

    // ------------------------------------------------------------------ Fetchur et Puzzler

    private static final Map<String, String> FETCHUR = Map.ofEntries(Map.entry("yellow and see through", "20x Yellow Stained Glass"),
            Map.entry("circular and sometimes moves", "Compass"), Map.entry("expensive minerals", "20x Mithril"),
            Map.entry("useful during celebrations", "Firework Rocket"), Map.entry("hot and gives energy", "Cheap Coffee / Decent Coffee / Black Coffee"),
            Map.entry("tall and can be opened", "Wooden Door / Iron Door"), Map.entry("brown and fluffy", "3x Rabbit's Foot"),
            Map.entry("explosive but more than usual", "Superboom TNT"), Map.entry("wearable and grows", "Pumpkin"),
            Map.entry("shiny and makes sparks", "Flint and Steel"), Map.entry("green and some dudes trade stuff for it", "50x Emerald"),
            Map.entry("red and soft", "50x Red Wool"));

    /** Ce que Fetchur veut, ou null si ce n'est pas son énigme. */
    public static String fetchur(String raw) {
        Matcher m = Pattern.compile("^\\[NPC] Fetchur: (?:its|theyre) (.+)$").matcher(Tracker.clean(raw));
        return m.find() ? FETCHUR.get(m.group(1).trim()) : null;
    }

    /** Bloc à miner {x, y, z} d'après les flèches de Puzzler, ou null. */
    public static int[] puzzler(String raw) {
        Matcher m = Pattern.compile("^\\[NPC] Puzzler: ([▲▶◀▼]{10})").matcher(Tracker.clean(raw));
        if (!m.find()) return null;
        int x = 181, z = 135;
        for (char c : m.group(1).toCharArray()) {
            if (c == '▲') z++;
            else if (c == '▼') z--;
            else if (c == '◀') x++;
            else x--;
        }
        return new int[]{x, 195, z};
    }

    // ------------------------------------------------------------------ lieux des commissions

    /** Un lieu à montrer pour une commission. */
    public record Place(String name, int color, int x, int y, int z) {}

    // Positions : données publiques de Skyblocker (CommissionLabels).
    private static final Map<String, int[][]> DWARVEN = new LinkedHashMap<>(), GLACITE = new LinkedHashMap<>();
    private static final Map<String, Integer> COLOR = Map.of("Aquamarine", 0x5CA8FF, "Onyx", 0xB9B9C9, "Peridot", 0x8FD14F, "Citrine", 0xE0A050);
    private static final int[][] EMISSARIES = {{58, 198, -8}, {42, 134, 22}, {-72, 153, -10}, {-132, 174, -50}, {171, 150, 31}, {-37, 200, -131}, {89, 198, -92}};

    static {
        DWARVEN.put("Lava Springs", new int[][]{{60, 197, -15}});
        DWARVEN.put("Cliffside Veins", new int[][]{{40, 128, 40}});
        DWARVEN.put("Rampart's Quarry", new int[][]{{-100, 150, -20}});
        DWARVEN.put("Upper Mines", new int[][]{{-130, 174, -50}});
        DWARVEN.put("Royal Mines", new int[][]{{130, 154, 30}});
        DWARVEN.put("Glacite Walker", new int[][]{{0, 128, 150}});
        GLACITE.put("Aquamarine", new int[][]{{20, 136, 370}, {-14, 132, 386}, {6, 137, 411}, {50, 117, 302}});
        GLACITE.put("Onyx", new int[][]{{4, 127, 307}, {-3, 139, 434}, {77, 118, 411}, {-68, 130, 404}});
        GLACITE.put("Peridot", new int[][]{{66, 144, 284}, {94, 154, 284}, {-62, 147, 303}, {-77, 119, 283}, {87, 122, 394}, {-73, 122, 456}});
        GLACITE.put("Citrine", new int[][]{{-86, 143, 261}, {74, 150, 327}, {63, 137, 343}, {38, 119, 386}, {55, 150, 400}, {-45, 127, 415}, {-60, 144, 424}, {-54, 132, 410}});
    }

    /** @param emissaries montrer les émissaires quand une commission est finie */
    public List<Place> places(boolean glacite, boolean emissaries) {
        List<Place> out = new ArrayList<>();
        boolean done = false;
        for (Commission c : commissions) {
            done |= c.done();
            if (c.done()) continue;
            for (Map.Entry<String, int[][]> e : (glacite ? GLACITE : DWARVEN).entrySet()) {
                if (!c.name().contains(e.getKey())) continue;
                for (int[] p : e.getValue()) {
                    Place pl = new Place(e.getKey(), c.name().contains("Titanium") ? 0xE4E2E4 : COLOR.getOrDefault(e.getKey(), 0x45BDE0), p[0], p[1], p[2]);
                    if (!out.contains(pl)) out.add(pl);
                }
            }
        }
        if (done && emissaries && !glacite) for (int[] p : EMISSARIES) out.add(new Place("Emissary", 0xFFE066, p[0], p[1], p[2]));
        return out;
    }
}

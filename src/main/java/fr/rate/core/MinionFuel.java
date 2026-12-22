package fr.rate.core;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Carburant d'un minion, lu dans la description de l'objet (slot carburant du menu).
 * Inferno Minion Fuel : « Speed multiplier: 20x », « Specialty: Crude Gabagool », « Specialty amount: 1 » (ou « 3 to 7 »),
 * grade 10x = Fuel, 15x = Heavy, 20x = Hypergolic (seul le Hypergolic donne les objets rares). Dure 24 h.
 * Autres carburants : « … speed of your minion by 25% … for 24 hours » ou durée illimitée (Enchanted Lava Bucket…).
 *
 * @param key           nom utilisé pour le prix (réglable à la main : prix d'achat ou de craft)
 * @param id            ID SkyBlock (prix du marché), ou null
 * @param speedPct      bonus de vitesse (+%) ; Inferno 20x = +2000 %
 * @param durationH     durée d'un carburant en heures, 0 = illimité
 * @param infernoGrade  0 = pas un carburant Inferno, 1 = Fuel (10x), 2 = Heavy (15x), 3 = Hypergolic (20x)
 * @param remainingH    temps restant lu dans le menu (heures), -1 si inconnu
 */
public record MinionFuel(String key, String id, double speedPct, double durationH, int infernoGrade,
                         String specialty, double specialtyAmount, boolean hypergolic, double remainingH) {

    public static final String[] GRADES = {"", "Fuel", "Heavy", "Hypergolic"};
    private static final String[] GRADE_IDS = {"", "INFERNO_FUEL_", "INFERNO_HEAVY_", "INFERNO_HYPERGOLIC_"};
    /** Distillats possibles (ce que le minion produit à la place des 4/5 de son Crude Gabagool). */
    public static final String[] SPECIALTIES = {"Crude Gabagool", "Blaze Rod", "Magma Cream", "Glowstone Dust", "Nether Wart"};

    private static final Pattern MULT = Pattern.compile("(?i)speed multiplier:\\s*(\\d+(?:\\.\\d+)?)x");
    private static final Pattern SPEC = Pattern.compile("(?i)^specialty:\\s*(.+)$");
    private static final Pattern AMOUNT = Pattern.compile("(?i)specialty amount:\\s*(\\d+)(?:\\s*(?:to|-)\\s*(\\d+))?");
    private static final Pattern SPEED = Pattern.compile("(?i)speed[^%]{0,40}?(\\d+(?:\\.\\d+)?)%");
    private static final Pattern FOR = Pattern.compile("(?i)for (\\d+(?:\\.\\d+)?) (minute|hour|day)s?");
    private static final Pattern FOREVER = Pattern.compile("(?i)unlimited|forever|infinite|permanent");
    private static final Pattern REMAINING = Pattern.compile("(?i)(?:time (?:left|remaining)|remaining|expires? in)\\s*:?\\s*(.+)$");
    private static final Pattern PART = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*([dhms])");

    public boolean permanent() {
        return durationH <= 0;
    }

    public boolean inferno() {
        return infernoGrade > 0;
    }

    /** « Hypergolic · Crude Gabagool (20x) » ou le nom du carburant. */
    public String label() {
        if (!inferno()) return key;
        return GRADES[infernoGrade] + " · " + specialty + " (" + Math.round(speedPct / 100) + "x)";
    }

    /** Nom du prix d'un carburant Inferno : « Inferno Fuel Hypergolic · Crude Gabagool ». */
    public static String infernoKey(int grade, String specialty) {
        return "Inferno Fuel " + GRADES[grade] + " · " + specialty;
    }

    /** INFERNO_HYPERGOLIC_CRUDE_GABAGOOL (Nether Wart → NETHER_STALK). */
    public static String infernoId(int grade, String specialty) {
        String s = specialty.equalsIgnoreCase("Nether Wart") ? "NETHER_STALK"
                : specialty.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9 ]", "").trim().replace(' ', '_');
        return GRADE_IDS[grade] + s;
    }

    /** Lit le carburant d'après le nom et la description de l'objet. null si l'emplacement est vide. */
    public static MinionFuel parse(String name, List<String> lore) {
        String n = name == null ? "" : Tracker.clean(name).trim();
        if (n.isEmpty()) return null;
        StringBuilder all = new StringBuilder();
        double remaining = -1;
        for (String l : lore == null ? List.<String>of() : lore) {
            String c = Tracker.clean(l).trim();
            all.append(c).append('\n');
            Matcher r = REMAINING.matcher(c);
            if (remaining < 0 && r.find()) remaining = parseDurationH(r.group(1));
        }
        String text = all.toString();
        // emplacement vide : objet « Fuel » qui explique comment en mettre
        if (text.toLowerCase(Locale.ROOT).contains("adding minion fuel") || text.toLowerCase(Locale.ROOT).contains("place fuel")) return null;

        Matcher mm = MULT.matcher(text);
        if (n.contains("Inferno Minion Fuel") || mm.find()) {
            mm = MULT.matcher(text);
            double mult = mm.find() ? Double.parseDouble(mm.group(1)) : 10;
            int grade = mult >= 18 ? 3 : mult >= 13 ? 2 : 1;
            String spec = "Crude Gabagool";
            double amount = 1;
            for (String c : text.split("\n")) {
                Matcher s = SPEC.matcher(c);
                if (s.find()) spec = s.group(1).trim();
                Matcher a = AMOUNT.matcher(c);
                if (a.find()) {
                    double lo = Double.parseDouble(a.group(1));
                    amount = a.group(2) == null ? lo : (lo + Double.parseDouble(a.group(2))) / 2;
                }
            }
            boolean hyper = grade == 3 || text.contains("Hypergolic");
            Matcher f = FOR.matcher(text);
            double dur = f.find() ? toHours(Double.parseDouble(f.group(1)), f.group(2)) : 24;
            return new MinionFuel(infernoKey(grade, spec), infernoId(grade, spec), mult * 100, dur, grade, spec, amount, hyper, remaining);
        }

        Matcher sp = SPEED.matcher(text);
        double speed = sp.find() ? Double.parseDouble(sp.group(1)) : 0;
        Matcher f = FOR.matcher(text);
        double dur = f.find() ? toHours(Double.parseDouble(f.group(1)), f.group(2)) : 0;
        boolean forever = FOREVER.matcher(text).find();
        boolean multiplies = text.matches("(?is).*(doubles|triples|quadruples|multiplies).*");
        if (speed <= 0 && dur <= 0 && !forever && !multiplies) return null; // pas un carburant
        return new MinionFuel(n, null, speed, forever ? 0 : dur, 0, null, 0, false, remaining);
    }

    private static double toHours(double v, String unit) {
        String u = unit.toLowerCase(Locale.ROOT);
        return u.startsWith("minute") ? v / 60 : u.startsWith("day") ? v * 24 : v;
    }

    /** « 1d 2h 3m 4s », « 23h 59m », « 45s », « 12:34:56 » → heures ; -1 si illisible. */
    public static double parseDurationH(String s) {
        if (s == null) return -1;
        String t = Tracker.clean(s).trim().toLowerCase(Locale.ROOT);
        if (t.matches("\\d+:\\d{2}:\\d{2}.*")) {
            String[] p = t.split("[: ]");
            return Integer.parseInt(p[0]) + Integer.parseInt(p[1]) / 60.0 + Integer.parseInt(p[2]) / 3600.0;
        }
        Matcher m = PART.matcher(t);
        double h = 0;
        boolean any = false;
        while (m.find()) {
            any = true;
            double v = Double.parseDouble(m.group(1));
            switch (m.group(2)) {
                case "d" -> h += v * 24;
                case "h" -> h += v;
                case "m" -> h += v / 60;
                default -> h += v / 3600;
            }
        }
        return any ? h : -1;
    }
}

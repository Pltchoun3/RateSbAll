package fr.rate.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lecture du menu d'un minion (titre « Inferno Minion XI », bouton « Collect All » en bas).
 * Emplacements (comme SkyHanni) : carburant 19, entonnoir (Held Coins) 28, améliorations 37 et 46,
 * « Collect All » 48, stockage = colonnes 3 à 7 des lignes 2 à 4. Les valeurs « Time Between Actions »,
 * « Max Storage », « Resources Generated » et « Held Coins » sont cherchées dans toutes les descriptions.
 */
public final class MinionMenu {
    private MinionMenu() {}

    /** Un objet du menu : nom (sans couleurs), quantité, description. */
    public record Item(String name, int count, List<String> lore) {}

    /**
     * État d'un minion lu dans son menu.
     * @param storage     objets stockés (nom → quantité)
     * @param heldCoins   pièces de l'entonnoir, -1 sans entonnoir
     * @param resources   « Resources Generated », -1 si absent
     * @param seconds     temps entre deux actions affiché (tous les bonus compris), 0 si absent
     * @param bonuses     bonus de vitesse propres à ce minion (Mithril Infusion, Free Will, Flycatcher…) : nom → %
     */
    public record Snapshot(String type, int tier, Map<String, Long> storage, int storageSlots, boolean full,
                           long heldCoins, long resources, double seconds, int maxStorage, MinionFuel fuel,
                           List<String> upgrades, Map<String, Double> bonuses) {
        /** Super Compactor 3000 (ou Dwarven) : le Crude Gabagool est rangé en Very Crude Gabagool. */
        public boolean superCompactor() {
            for (String u : upgrades) if (u.contains("Super Compactor")) return true;
            return false;
        }

        public long stored() {
            long n = 0;
            for (long v : storage.values()) n += v;
            return n;
        }
    }

    public static final int INFO_SLOT = 4, FUEL_SLOT = 19, HOPPER_SLOT = 28, COLLECT_SLOT = 48, PICKUP_SLOT = 53;
    static final int[] UPGRADE_SLOTS = {37, 46};
    static final int[] STORAGE_SLOTS = {21, 22, 23, 24, 25, 30, 31, 32, 33, 34, 39, 40, 41, 42, 43};

    private static final Pattern TIME = Pattern.compile("(?i)time between actions:\\s*([\\d.,]+)\\s*s");
    private static final Pattern BOOST = Pattern.compile("(?i)grants an?\\s*\\+?([\\d.]+)%\\s*(?:minion )?speed");
    private static final Pattern UPGRADE_SPEED = Pattern.compile("(?i)increases? (?:the )?speed of your minion\\s+by\\s+([\\d.]+)%");
    private static final Pattern MAX = Pattern.compile("(?i)max storage:\\s*([\\d,]+)");
    private static final Pattern RES = Pattern.compile("(?i)resources generated:\\s*([\\d,]+)");
    private static final Pattern HELD = Pattern.compile("(?i)held coins:\\s*([\\d,.]+)");

    /** C'est bien le menu principal d'un minion (pas sa page de recettes ni un coffre). */
    public static boolean isMinionMenu(String title, Map<Integer, Item> slots) {
        if (MinionData.parseTitle(title) == null) return false;
        Item collect = slots.get(COLLECT_SLOT);
        return collect != null && collect.name().toLowerCase(java.util.Locale.ROOT).contains("collect all");
    }

    public static Snapshot parse(String title, Map<Integer, Item> slots) {
        MinionData.Ref ref = MinionData.parseTitle(title);
        if (ref == null) return null;
        double seconds = 0;
        int max = 0;
        long res = -1, held = -1;
        // la fiche du minion d'abord (slot 4), les autres objets ensuite (« Next Tier » affiche aussi un temps)
        java.util.TreeMap<Integer, Item> ordered = new java.util.TreeMap<>((a, b) ->
                a.equals(b) ? 0 : a == INFO_SLOT ? -1 : b == INFO_SLOT ? 1 : Integer.compare(a, b));
        ordered.putAll(slots);
        for (Map.Entry<Integer, Item> e : ordered.entrySet()) {
            for (String l : e.getValue().lore()) {
                String c = Tracker.clean(l);
                Matcher m;
                if (seconds <= 0 && (m = TIME.matcher(c)).find()) seconds = num(m.group(1));
                if (max <= 0 && (m = MAX.matcher(c)).find()) max = (int) num(m.group(1));
                if (res < 0 && (m = RES.matcher(c)).find()) res = (long) num(m.group(1));
                if (held < 0 && (m = HELD.matcher(c)).find()) held = (long) num(m.group(1));
            }
        }
        MinionData.Type type = MinionData.type(ref.type());
        MinionData.Tier tier = type == null ? null : type.tier(ref.tier());
        if (max <= 0 && tier != null) max = tier.storage();

        Map<String, Long> storage = new LinkedHashMap<>();
        int occupied = 0;
        boolean allFull = true;
        for (int s : STORAGE_SLOTS) {
            Item it = slots.get(s);
            if (it == null || !isStored(it)) continue;
            occupied++;
            if (it.count() < 64) allFull = false;
            storage.merge(it.name(), (long) it.count(), Long::sum);
        }
        long total = 0;
        for (long v : storage.values()) total += v;
        int slotsAvail = max > 0 ? (int) Math.ceil(max / 64.0) : STORAGE_SLOTS.length;
        boolean full = (max > 0 && total >= max) || (occupied > 0 && occupied >= slotsAvail && allFull);

        Item fuelItem = slots.get(FUEL_SLOT);
        MinionFuel fuel = fuelItem == null ? null : MinionFuel.parse(fuelItem.name(), fuelItem.lore());
        List<String> upgrades = new ArrayList<>();
        Map<String, Double> bonuses = new LinkedHashMap<>();
        Item info = slots.get(INFO_SLOT);
        if (info != null) {
            String title2 = null;
            for (String l : info.lore()) { // « Mithril Infusion » puis « Grants a +10% Speed Boost »
                String c = Tracker.clean(l).trim();
                Matcher b = BOOST.matcher(c);
                if (b.find() && title2 != null) bonuses.put(title2, num(b.group(1)));
                title2 = c.isEmpty() ? null : c;
            }
        }
        for (int s : UPGRADE_SLOTS) {
            Item it = slots.get(s);
            if (it != null && isStored(it) && !it.name().toLowerCase(java.util.Locale.ROOT).contains("upgrade slot")) {
                upgrades.add(it.name());
                Matcher u = UPGRADE_SPEED.matcher(Tracker.clean(String.join(" ", it.lore())));
                if (u.find()) bonuses.merge(it.name(), num(u.group(1)), Double::sum);
            }
        }
        return new Snapshot(ref.type(), ref.tier(), storage, slotsAvail, full, held, res, seconds, max, fuel, upgrades, bonuses);
    }

    private static final Pattern CHEST_TITLE = Pattern.compile("(?i)^(?:(?:large |double )?chest"
            + "|(?:small|medium|large|x-?large|xx-?large) (?:minion )?(?:storage|chest)|.*\\bminion\\b.*(?:storage|chest).*)$");
    private static final Pattern MENU_BUTTON = Pattern.compile("(?i)^(?:close|go back|next page|previous page|sort|search|filter.*|item tier)$");
    private static final Pattern MENU_LORE = Pattern.compile("(?i)^(?:seller:|buy it now:|starting bid:|top bid:|ends in:|click to (?:inspect|view|open|browse|equip|select|toggle)).*");

    /**
     * Ce menu est bien un coffre de stockage de minion, pas un menu du jeu (hôtel des ventes, Loadouts, Bazaar…)
     * ouvert pendant que le joueur visait le coffre : titre de coffre, et aucun bouton ni texte de menu dedans.
     */
    public static boolean isStorageChest(String title, java.util.Collection<Item> items) {
        String t = title == null ? "" : Tracker.clean(title).trim();
        if (!CHEST_TITLE.matcher(t).matches()) return false;
        for (Item it : items) {
            if (it.name() != null && MENU_BUTTON.matcher(it.name().trim()).matches()) return false;
            for (String l : it.lore()) if (MENU_LORE.matcher(Tracker.clean(l).trim()).matches()) return false;
        }
        return true;
    }

    /** Un vrai objet (pas une vitre de décor ni un emplacement verrouillé). */
    public static boolean isStored(Item it) {
        String n = it.name() == null ? "" : it.name().trim();
        if (n.isEmpty()) return false;
        String low = n.toLowerCase(java.util.Locale.ROOT);
        if (low.contains("storage") || low.contains("locked") || low.contains("glass pane")) return false;
        for (String l : it.lore()) {
            String c = Tracker.clean(l).toLowerCase(java.util.Locale.ROOT);
            if (c.contains("unlock") || c.contains("superior storage")) return false;
        }
        return true;
    }

    private static double num(String s) {
        try {
            return Double.parseDouble(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}

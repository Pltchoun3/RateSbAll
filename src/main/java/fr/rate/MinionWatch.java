package fr.rate;

import fr.rate.core.MinionBook;
import fr.rate.core.MinionData;
import fr.rate.core.MinionMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Menu d'un minion ouvert : lu à chaque tick (lecture seule). À la première lecture complète, ce que le minion
 * a produit depuis ta dernière visite part dans le fichier de son type ; à la fermeture, l'état après ta récolte
 * devient la nouvelle référence. Le minion est celui que tu visais en ouvrant le menu (sinon le plus proche du même type).
 */
final class MinionWatch {
    /** Menu de minion ouvert (null sinon). */
    static volatile MinionMenu.Snapshot current;
    static volatile String currentKey;
    /** Production depuis la visite précédente (null à la première visite). */
    static volatile MinionBook.Interval interval;
    /** Coffre posé à côté du minion ouvert ("x,y,z"), ou null. */
    static volatile String chestNearby;

    /** Coffre de stockage d'un minion ouvert : à qui il est, son contenu, sa place, ce qui y est apparu. */
    static volatile String chestMinion;
    static volatile Map<String, Long> chestNow;
    static volatile int chestSlotsNow, chestRows;
    static volatile Map<String, Long> chestGain;
    private static String pickedBlock;
    private static boolean chestOpened;
    /** Dernier titre refusé (pour ne l'écrire qu'une fois dans le journal). */
    private static String refused;
    private static boolean chestFullNow;

    private static Object screen;
    private static String pickedKey;
    private static boolean opened;
    private static String lastSig;
    private static int stable;
    private static String recentKey;
    private static long recentAt;

    private MinionWatch() {}

    /** Un écran vient de s'ouvrir : on note le minion que tu visais (celui sur lequel tu as cliqué). */
    static void onScreenInit(Minecraft mc, Object s) {
        if (s == screen) return;
        finish();
        screen = s;
        pickedKey = targeted(mc);
        pickedBlock = EntityScan.targetedBlock(mc);
    }

    static void tick(Minecraft mc) {
        Object sc = mc.gui.screen();
        if (sc != screen) {
            finish();
            screen = sc;
            pickedKey = null;
            pickedBlock = null;
        }
        if (!(sc instanceof AbstractContainerScreen<?> cs)) return;
        String title = cs.getTitle() == null ? "" : cs.getTitle().getString();
        boolean minionTitle = MinionData.parseTitle(title) != null;
        if (!minionTitle && pickedBlock == null) return; // ni menu de minion, ni coffre ouvert à la main
        Map<Integer, MinionMenu.Item> slots = minionTitle ? read(cs, 54) : null;
        if (!minionTitle || !MinionMenu.isMinionMenu(title, slots)) {
            if (pickedBlock != null) chestTick(cs, title);
            return;
        }
        MinionMenu.Snapshot snap = MinionMenu.parse(title, slots);
        if (snap == null) return;
        current = snap;
        if (opened) return;
        // le menu se remplit en un ou deux paquets : on attend deux lectures identiques
        String sig = snap.storage() + "|" + snap.fuel() + "|" + snap.heldCoins() + "|" + snap.resources();
        stable = sig.equals(lastSig) ? stable + 1 : 0;
        lastSig = sig;
        if (stable < 1) return;
        opened = true;
        String key = pickedKey;
        MinionBook.Minion known = key == null ? null : RateMod.minions.minion(key);
        if (key == null || (known != null && !known.type.equals(snap.type()))) key = nearest(mc, snap.type(), snap.tier());
        currentKey = key;
        if (key != null) {
            interval = RateMod.minions.onOpen(key, snap, System.currentTimeMillis(), ZoneId.systemDefault());
            chestNearby = EntityScan.chestNear(mc, key);
        }
        dump(title, slots, key);
    }

    /**
     * Coffre ouvert juste à côté d'un minion de ton île : c'est son coffre de stockage (Small à XX-Large Storage).
     * Son contenu est lu comme le stockage du minion : ce qui est apparu depuis la dernière ouverture est compté.
     */
    private static void chestTick(AbstractContainerScreen<?> cs, String title) {
        String owner = RateMod.minions.chestOwner(pickedBlock);
        if (owner == null) return;
        int size = cs.getMenu().slots.size() - 36;
        if (size <= 0) return;
        Map<Integer, MinionMenu.Item> all = read(cs, size);
        if (!MinionMenu.isStorageChest(title, all.values())) { // hôtel des ventes, Loadouts… ouverts en visant le coffre
            if (!title.equals(refused)) DropLog.write("MENU ignoré (pas un coffre de minion) : « " + title + " » devant " + pickedBlock);
            refused = title;
            chestOpened = false;
            chestMinion = null;
            chestNow = null;
            return;
        }
        Map<String, Long> contents = new java.util.LinkedHashMap<>();
        int usable = 0, occupied = 0;
        boolean allFull = true;
        for (int i = 0; i < size; i++) {
            MinionMenu.Item it = all.get(i);
            if (it == null) { // case vide = place libre
                usable++;
                allFull = false;
                continue;
            }
            if (!MinionMenu.isStored(it)) continue; // vitre de décor, case verrouillée
            usable++;
            occupied++;
            if (it.count() < 64) allFull = false;
            contents.merge(it.name(), (long) it.count(), Long::sum);
        }
        chestMinion = owner;
        chestNow = contents;
        chestSlotsNow = usable;
        chestRows = (size + 8) / 9;
        chestFullNow = usable > 0 && occupied >= usable && allFull;
        if (chestOpened) return;
        String sig = contents.toString();
        stable = sig.equals(lastSig) ? stable + 1 : 0;
        lastSig = sig;
        if (stable < 1) return;
        chestOpened = true;
        DropLog.write("COFFRE de minion : « " + title + " » " + pickedBlock + " → " + contents);
        chestGain = RateMod.minions.onChestOpen(owner, pickedBlock, contents, System.currentTimeMillis(), ZoneId.systemDefault());
    }

    private static void finish() {
        if (opened && currentKey != null && current != null) {
            RateMod.minions.onClose(currentKey, current, System.currentTimeMillis());
            recentKey = currentKey;
            recentAt = System.currentTimeMillis();
        }
        if (chestOpened && chestMinion != null && chestNow != null && pickedBlock != null) {
            RateMod.minions.onChestClose(chestMinion, pickedBlock, chestNow, chestSlotsNow, chestFullNow, System.currentTimeMillis());
        }
        chestOpened = false;
        chestMinion = null;
        chestNow = null;
        chestGain = null;
        chestNearby = null;
        opened = false;
        stable = 0;
        lastSig = null;
        current = null;
        currentKey = null;
        interval = null;
    }

    /** « You picked up a minion! » : retiré de l'île (son fichier de rates est gardé). */
    static void onChat(String text) {
        if (!fr.rate.core.Tracker.clean(text).trim().equals("You picked up a minion!")) return;
        String key = currentKey != null ? currentKey : System.currentTimeMillis() - recentAt < 30_000 ? recentKey : null;
        if (key != null) RateMod.minions.remove(key);
    }

    private static Map<Integer, MinionMenu.Item> read(AbstractContainerScreen<?> cs, int max) {
        Map<Integer, MinionMenu.Item> out = new HashMap<>();
        List<Slot> slots = cs.getMenu().slots;
        for (int i = 0; i < Math.min(max, slots.size()); i++) {
            ItemStack st = slots.get(i).getItem();
            if (st == null || st.isEmpty()) continue;
            List<String> lore = new ArrayList<>();
            ItemLore l = st.get(DataComponents.LORE);
            if (l != null) for (Component c : l.lines()) lore.add(c.getString());
            out.put(i, new MinionMenu.Item(fr.rate.core.Tracker.clean(st.getHoverName().getString()), st.getCount(), lore));
        }
        return out;
    }

    /** Minion visé par le joueur (entité sous le viseur), ou null. */
    private static String targeted(Minecraft mc) {
        try {
            Object e = mc.getClass().getField("crosshairPickEntity").get(mc);
            if (e == null || !EntityScan.isArmorStand(e) || EntityScan.head(e) == null) return null; // un minion porte une tête
            double[] p = EntityScan.pos(e);
            return p == null ? null : MinionBook.key(p[0], p[1], p[2]);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Minion de ce type le plus proche (même tier de préférence), à moins de 8 blocs ; sinon (minion avec un skin)
     * l'armor stand à tête le plus proche à moins de 5 blocs.
     */
    private static String nearest(Minecraft mc, String type, int tier) {
        double[] me = EntityScan.pos(mc.player);
        if (me == null) return null;
        String best = null;
        double bestScore = Double.MAX_VALUE;
        for (Object e : EntityScan.entities(mc)) {
            if (!EntityScan.isArmorStand(e)) continue;
            net.minecraft.world.item.ItemStack head = EntityScan.head(e);
            if (head == null) continue;
            MinionData.Ref r = MinionData.byTexture(HeadTexture.hash(head));
            double[] p = EntityScan.pos(e);
            if (p == null) continue;
            double d = EntityScan.dist2(p, me);
            if (r != null && !r.type().equals(type)) continue;
            if (d > (r == null ? 25 : 64)) continue;
            double score = d + (r == null ? 5000 : r.tier() == tier ? 0 : 1000);
            if (score < bestScore) {
                bestScore = score;
                best = MinionBook.key(p[0], p[1], p[2]);
            }
        }
        return best;
    }

    /** Diagnostic : contenu du dernier menu de minion lu (config/rate/minion_menu.txt). */
    private static void dump(String title, Map<Integer, MinionMenu.Item> slots, String key) {
        try {
            StringBuilder sb = new StringBuilder(title + "  (minion " + key + ")\n");
            for (int i = 0; i < 54; i++) {
                MinionMenu.Item it = slots.get(i);
                if (it == null || it.name().isBlank()) continue;
                sb.append(i).append(" : ").append(it.name()).append(" ×").append(it.count()).append('\n');
                for (String l : it.lore()) sb.append("      ").append(fr.rate.core.Tracker.clean(l)).append('\n');
            }
            java.nio.file.Files.writeString(RateMod.dir.resolve("minion_menu.txt"), sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // diagnostic seulement
        }
    }
}

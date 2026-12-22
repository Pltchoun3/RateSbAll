package fr.rate.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Objets qui apparaissent dans l'inventaire sans aucun message (Water Hydra Head, Emperor's Skull, Fairy's Fedora…) :
 * ils ne passent ni par le chat ni par un sack. On compare l'inventaire à lui-même toutes les demi-secondes.
 * Ce qui n'est PAS un drop est écarté : objet pris dans un coffre, un menu, l'hôtel des ventes ou un échange, objet racheté
 * ou crafté, objet jeté puis repris, inventaire qui se recharge après un changement d'île.
 */
public final class PickupWatch {
    /** Inventaire considéré comme chargé après ce temps sans changement (arrivée sur une île). */
    static final long LOAD_MS = 3_500;
    /** Après un menu ou un message d'achat : les objets arrivent parfois un peu plus tard. */
    static final long GRACE_MS = 2_500;
    /** Attente avant de compter : laisse le temps au message du chat d'arriver (sinon compté deux fois). */
    static final long CONFIRM_MS = 2_500;
    private static final long LEFT_MS = 600_000;

    /** Messages qui annoncent un objet acheté, rendu, échangé, crafté ou sorti d'un sack. */
    private static final Pattern NOT_A_DROP = Pattern.compile("^(?:\\[Bazaar\\] |You bought |You Supercrafted |Moved [\\d,]+ .+ from your Sacks"
            + "|You canceled your auction|You claimed |You collected |Trade completed with |.* cancelled the trade!)");
    private static final Pattern PET = Pattern.compile("^\\[Lvl \\d+\\] (.+)$");

    private record Gain(String item, int qty, long at) {}

    private Map<String, Integer> base;
    private Object world;
    private Map<String, Integer> lastAll = Map.of();
    private long stableSince, blockedUntil;
    private boolean loaded;
    private final List<Gain> pending = new ArrayList<>();
    private final Map<String, long[]> left = new HashMap<>();

    /** « [Lvl 1] Guardian » → « Guardian Pet », comme dans les listes de loot. */
    static String name(String shown) {
        var m = PET.matcher(shown);
        return m.matches() ? m.group(1) + " Pet" : shown;
    }

    /** Message du chat : si c'est un achat, un échange…, ce qui arrive autour n'est pas un drop. */
    public synchronized void onChat(String msg, long now) {
        if (NOT_A_DROP.matcher(Tracker.clean(msg)).find()) block(now);
    }

    private void block(long now) {
        blockedUntil = Math.max(blockedUntil, now + GRACE_MS);
        pending.removeIf(g -> now - g.at() <= GRACE_MS);
    }

    /**
     * Nouvelle lecture de l'inventaire (armure comprise : enfiler ou retirer une pièce ne change pas le total).
     * @param all      tout l'inventaire, nom affiché → quantité
     * @param menu     un menu du jeu est ouvert (coffre, hôtel des ventes, échange…)
     * @param ownInv   ton propre inventaire est ouvert (objet peut-être sur le curseur) : on attend qu'il se ferme
     * @param level    monde actuel ; quand il change, l'inventaire se recharge
     * @return objets gagnés, confirmés (à compter comme drops)
     */
    public synchronized Map<String, Long> update(Map<String, Integer> all, java.util.Collection<String> watched, boolean menu, boolean ownInv,
                                                 Object level, long now) {
        Map<String, Integer> cur = new HashMap<>();
        for (Map.Entry<String, Integer> e : all.entrySet()) {
            String n = name(e.getKey());
            if (watched.contains(n)) cur.merge(n, e.getValue(), Integer::sum);
        }
        if (level != world) {
            world = level;
            loaded = false;
            base = null;
            stableSince = now;
            lastAll = Map.of();
        }
        if (!loaded) {
            if (!cur.equals(lastAll) || all.isEmpty()) { // seulement les objets suivis : d'autres changent de nom sans arrêt
                lastAll = cur;
                stableSince = now;
            } else if (now - stableSince >= LOAD_MS) {
                loaded = true;
                base = cur;
            }
            return confirmed(now);
        }
        if (menu) {
            blockedUntil = Math.max(blockedUntil, now + GRACE_MS);
            base = cur;
            return confirmed(now);
        }
        if (now < blockedUntil) {
            base = cur;
            return confirmed(now);
        }
        if (ownInv) return confirmed(now);
        for (String item : watched) {
            int d = cur.getOrDefault(item, 0) - base.getOrDefault(item, 0);
            if (d == 0) continue;
            long[] l = left.computeIfAbsent(item, k -> new long[2]);
            if (now - l[1] > LEFT_MS) l[0] = 0;
            if (d < 0) { // jeté : s'il revient, ce n'est pas un drop
                l[0] -= d;
                l[1] = now;
                continue;
            }
            int back = (int) Math.min(d, l[0]);
            l[0] -= back;
            if (d > back) pending.add(new Gain(item, d - back, now));
        }
        base = cur;
        return confirmed(now);
    }

    private Map<String, Long> confirmed(long now) {
        if (pending.isEmpty()) return Map.of();
        Map<String, Long> out = new LinkedHashMap<>();
        pending.removeIf(g -> {
            if (now - g.at() < CONFIRM_MS) return false;
            out.merge(g.item(), (long) g.qty(), Long::sum);
            return true;
        });
        return out;
    }
}

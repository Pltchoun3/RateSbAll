package fr.rate;

import fr.rate.core.CatchMessages;
import fr.rate.core.Lang;
import fr.rate.core.LootShare;
import fr.rate.core.Party;
import fr.rate.core.RateConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sea creatures autour de toi : contour vert (loot assuré) ou rouge (pas encore), et mobs choisis rendus invisibles.
 * Affichage seulement. Le contour suit la forme du modèle, et ne s'allume que si le mob est dans ton champ de vision,
 * jamais derrière un mur : ce serait un avantage interdit par Hypixel.
 */
public final class MobWatch {
    static final LootShare SHARE = new LootShare();
    private static final int GREEN = 0xFF40FF60, RED = 0xFFFF4040;

    /** Entité → couleur de son contour. */
    private static volatile java.util.Map<Integer, Integer> outlines = java.util.Map.of();
    private static volatile Set<Integer> hidden = Set.of();
    /** Étiquette → compteur de joueurs à écrire au bout. */
    private static volatile java.util.Map<Integer, String> counters = java.util.Map.of();
    private static final fr.rate.core.ShareCount COUNT = new fr.rate.core.ShareCount();
    private static int ticks;
    private static boolean broken;

    private MobWatch() {}

    /** Appelé par le mixin de rendu, pour chaque entité et à chaque image. */
    public static boolean isHidden(Entity e) {
        if (SlayerHud.hides(e)) return true;
        Set<Integer> h = hidden;
        return !h.isEmpty() && e != null && h.contains(e.getId());
    }

    /** Couleur du contour de cette entité (mixin de rendu), 0 = aucun. */
    public static int outline(Entity e) {
        java.util.Map<Integer, Integer> o = outlines;
        int share = o.isEmpty() || e == null ? 0 : o.getOrDefault(e.getId(), 0);
        return share != 0 ? share : SlayerHud.outline(e);
    }

    /** Morceaux des mobs touchés par un shuriken, et étiquettes déjà notées dans le journal. */
    private static volatile Set<Integer> starred = Set.of();
    private static final Set<Integer> STAR_SEEN = new HashSet<>();

    /** /rate testshuriken : tout le monde en bleu un moment, pour voir si la teinte marche. */
    static volatile long testUntil;
    /** Ton dernier shuriken lancé, mobs vus sans rien après leurs PV, fins de nom déjà notées, et marque apprise. */
    static volatile long thrownAt;
    private static final Set<Integer> BARE = new HashSet<>();
    private static final Set<String> TAILS = new HashSet<>();
    private static String learned;

    /** Ce mob porte-t-il la marque du shuriken ? Un signe inconnu qui apparaît juste après ton lancer est retenu comme la marque. */
    private static boolean marked(Entity stand, String name, long now) {
        if (LootShare.star(name) >= 0 && LootShare.shuriken(name, starColor(stand.getCustomName(), -1))) return true;
        String tail = LootShare.tail(name);
        if (tail == null) return false;
        if (BARE.size() > 3000) BARE.clear();
        if (tail.isEmpty()) {
            BARE.add(stand.getId());
            return false;
        }
        if (TAILS.size() < 60 && TAILS.add(tail)) {
            StringBuilder b = new StringBuilder();
            tail.chars().forEach(c -> b.append(String.format(" U+%04X", c)));
            DropLog.write("ETIQUETTE  fin « " + tail + " »" + b + "  " + name);
        }
        if (learned == null && tail.length() <= 2 && !tail.contains("ᛤ") && BARE.contains(stand.getId()) && now - thrownAt < 2000) {
            learned = tail;
            DropLog.write("SHURIKEN  marque apprise : " + String.format("U+%04X", (int) tail.charAt(0)));
        }
        return learned != null && tail.contains(learned);
    }

    /** Ce mob est-il à teinter en bleu ciel (mixin de rendu) ? */
    public static boolean starred(Entity e) {
        if (System.currentTimeMillis() < testUntil) return e instanceof net.minecraft.world.entity.LivingEntity;
        Set<Integer> s = starred;
        return !s.isEmpty() && e != null && s.contains(e.getId());
    }

    /** Couleur de l'étoile ✯ dans ce nom, -1 si le nom ne le dit pas. */
    private static int starColor(net.minecraft.network.chat.Component c, int above) {
        Object color = read(c.getStyle(), "getColor", true);
        int own = color != null && read(color, "getValue", true) instanceof Integer v ? v : above;
        for (net.minecraft.network.chat.Component s : c.getSiblings()) if (LootShare.star(s.getString()) >= 0) return starColor(s, own);
        return own;
    }

    private static void stars(List<Entity> stands, java.util.Map<Integer, Entity> byId, List<Entity> all) {
        Set<Integer> out = new HashSet<>();
        for (Entity stand : stands) {
            String name = stand.getCustomName().getString();
            if (!marked(stand, name, System.currentTimeMillis())) continue;
            LootShare.Tag tag = LootShare.tag(name);
            String who = tag == null ? "" : tag.name();
            for (Entity p : parts(stand, body(stand, who, byId, all), who, byId)) out.add(p.getId());
            if (STAR_SEEN.size() > 2000) STAR_SEEN.clear();
            if (STAR_SEEN.add(stand.getId())) DropLog.write("SHURIKEN sur  " + name);
        }
        starred = out;
    }

    /** Texte à ajouter à l'étiquette de ce mob (mixin de rendu), ou null. */
    public static String counter(Entity e) {
        java.util.Map<Integer, String> c = counters;
        return c.isEmpty() || e == null ? null : c.get(e.getId());
    }

    static boolean hiding(RateConfig cfg) {
        return !cfg.hiddenMobs.isEmpty() && ("ALWAYS".equals(cfg.hideMobsWhen) || "PARTY".equals(cfg.hideMobsWhen) && Party.in());
    }

    static void onChat(String text, long now) {
        Party.onChat(text);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (SHARE.onChat(text, mc.player.getX(), mc.player.getY(), mc.player.getZ(), now)) return;
        if (fr.rate.core.Tracker.clean(text).startsWith("It's a Double Hook!")) {
            doubleHook = now;
            return;
        }
        String c = CatchMessages.creature(text);
        if (c == null) return;
        // ligne déjà relancée quand le message arrive : c'est la place du bouchon précédent qui compte
        boolean again = now - hookBorn < 1500 && now - oldAt < 3000, known = again || now - hookAt < 3000;
        double x = again ? oldX : hookX, y = again ? oldY : hookY, z = again ? oldZ : hookZ;
        SHARE.caught(c, now - doubleHook < 3000 || text.contains("DOUBLE HOOK") ? 2 : 1, known ? x : Double.NaN, y, z, now);
        doubleHook = 0; // un double hook = une seule prise
    }

    private static long doubleHook;

    static void reset() {
        SHARE.clear();
        use = shot = swung = false;
        hookAt = oldAt = hookBorn = 0;
        hookSeen = null;
        otherHooks = java.util.Map.of();
        struck = null;
        lastHooked = null;
        CHECKED.clear();
        outlines = java.util.Map.of();
        hidden = Set.of();
        counters = java.util.Map.of();
        starred = Set.of();
        COUNT.keep(Set.of());
        FIGHTS.clear();
        NAMES.clear();
        FishHud.set(List.of());
        REELS.clear();
        hookOwners.clear();
        HOOK_MOVED.clear();
        ARMED.clear();
        AURAS.clear();
    }

    static void tick(Minecraft mc) {
        if (broken) return;
        if (CastDetector.currentHook() instanceof Entity h) {
            if (h != hookSeen) {
                oldX = hookX;
                oldY = hookY;
                oldZ = hookZ;
                oldAt = hookAt;
                hookBorn = System.currentTimeMillis();
                hookSeen = h;
            }
            hookX = h.getX();
            hookY = h.getY();
            hookZ = h.getZ();
            hookAt = System.currentTimeMillis();
        }
        // clic droit maintenu : la capacité se répète. Le clic gauche maintenu, lui, ne frappe qu'une fois.
        if (mc.player != null && mc.gui.screen() == null && mc.options.keyUse.isDown() && !holdsRod(mc)) use = true;
        if ((++ticks & 1) != 0) return;
        RateConfig cfg = RateMod.config;
        boolean outline = !"OFF".equals(cfg.shareOutline), hide = hiding(cfg), count = !"OFF".equals(cfg.shareCount), fish = FishHud.watching(cfg);
        if (mc.level == null || mc.player == null || !outline && !hide && !count && !fish && !cfg.shurikenTint) {
            if (!starred.isEmpty() || !outlines.isEmpty() || !hidden.isEmpty() || !counters.isEmpty()) reset();
            return;
        }
        try {
            scan(mc, cfg, outline, hide, System.currentTimeMillis());
        } catch (Throwable t) { // une version de Minecraft trop différente : on coupe la fonction, pas le jeu
            broken = true;
            reset();
            System.err.println("[Rate] suivi des mobs désactivé : " + t);
        }
    }

    private static void scan(Minecraft mc, RateConfig cfg, boolean outline, boolean hide, long now) {
        List<Entity> all = new ArrayList<>(), players = new ArrayList<>(), stands = new ArrayList<>();
        java.util.Map<Integer, double[]> hooks = new java.util.HashMap<>();
        for (Object o : EntityScan.entities(mc)) {
            if (!(o instanceof Entity e)) continue;
            all.add(e);
            if (e.getClass().getSimpleName().equals("FishingHook") && e != CastDetector.currentHook() && read(e, "getPlayerOwner", true) != mc.player) {
                if (read(e, "getPlayerOwner", true) instanceof Player fisher) hookOwners.put(e.getId(), fisher.getUUID());
                hooks.put(e.getId(), new double[]{e.getX(), e.getZ()});
            }
            if (e instanceof ArmorStand) {
                if (e.hasCustomName()) stands.add(e);
            } else if (e instanceof Player && e != mc.player && e.getUUID().version() == 4) {
                NAMES.put(e.getUUID(), read(e, "getName", true) instanceof net.minecraft.network.chat.Component c ? c.getString() : "?");
                players.add(e); // vrais joueurs (les PNJ et mobs « joueurs » ont un autre type d'identifiant)
            }
        }
        otherHooks.forEach((id, h) -> {
            if (hooks.containsKey(id)) return;
            SHARE.reeled(h[0], h[1], now);
            Object owner = hookOwners.remove(id);
            if (owner != null) {
                REELS.add(new Reel(owner, h[0], h[1], now));
                HOOK_MOVED.put(owner, now);
            }
        });
        for (Integer id : hooks.keySet()) if (!otherHooks.containsKey(id) && hookOwners.get(id) != null) HOOK_MOVED.put(hookOwners.get(id), now);
        REELS.removeIf(r -> now - r.at() > 3000);
        otherHooks = hooks;
        Vec3 look = mc.player.getLookAngle();
        boolean ability = use, bow = shot, far = shot || ability, shoot = far || swung;
        Entity hit = struck;
        struck = null;
        use = shot = swung = false;
        for (Entity s : all) if (s instanceof ArmorStand && !s.hasCustomName() && dist2(s, mc.player) < 40 * 40 && isCocoon(s)) SHARE.cocoon(s.getX(), s.getY(), s.getZ(), now);
        java.util.Map<Integer, Integer> out = new java.util.HashMap<>();
        java.util.Map<Integer, Entity> byId = new java.util.HashMap<>();
        for (Entity e : all) byId.put(e.getId(), e);
        if (cfg.shurikenTint) stars(stands, byId, all);
        else starred = Set.of();
        Set<Integer> hid = new HashSet<>();
        List<Entity> numbers = new ArrayList<>();
        java.util.Map<Entity, LootShare.Tag> tags = new java.util.LinkedHashMap<>();
        java.util.Map<Entity, Entity> bodies = new java.util.HashMap<>();
        for (Entity stand : stands) {
            String name = stand.getCustomName().getString();
            LootShare.Tag tag = LootShare.tag(name);
            if (tag != null) {
                tags.put(stand, tag);
                Entity found = body(stand, tag.name(), byId, all);
                bodies.put(stand, found);
                if (found != null) Sounds.learn(tag.name(), found);
            } else if (LootShare.splash(name) > 0) numbers.add(stand);
        }
        // d'abord tes coups, ensuite les PV : la perte de PV peut arriver dans le même instant
        if (shoot) {
            Entity target = null;
            double best = Double.MAX_VALUE;
            for (Entity stand : tags.keySet()) {
                double off = aimed(mc, look, stand, bodies.get(stand), far ? 40 : 8);
                if (off < best) {
                    best = off;
                    target = stand;
                }
            }
            // viser ne prouve pas que ça touche : à côté d'un autre joueur, seul un tir compte (arc, crâne de la Dreadlord Sword…),
            // car les autres capacités ont leur message
            if (target != null && ability && !bow && contested(target, players) && LootShare.shooter(lore(mc.player.getMainHandItem()))) SHARE.shoot(target.getId(), now);
            else if (target != null && (bow || !contested(target, players))) {
                SHARE.aim(target.getId(), "visé", now);
                if (!far) hit = target;
            }
            // zone autour de toi : seulement les mobs qu'aucun autre joueur ne peut être en train de taper
            if (ability) for (Entity stand : tags.keySet()) if (stand != target && dist2(stand, mc.player) < 13 * 13 && !contested(stand, players)) SHARE.aim(stand.getId(), "zone", now);
        }
        // Cleave : les voisins du mob frappé, avec la même prudence
        if (hit != null) for (Entity stand : tags.keySet()) {
            double d = dist2(stand, hit);
            if (stand != hit && bodies.get(stand) != hit && d < 5 * 5 && !contested(stand, players)) SHARE.aim(stand.getId(), "zone", now);
        }
        Entity caughtBody = hookedIn();
        if (caughtBody != null && caughtBody != lastHooked) SHARE.strike(caughtBody.getX(), caughtBody.getY(), caughtBody.getZ(), now);
        lastHooked = caughtBody;
        LootShare.Aura aura = aura(mc, now);
        boolean count = !"OFF".equals(cfg.shareCount);
        List<FishHud.Bar> bars = new ArrayList<>();
        java.util.Map<Integer, String> texts = new java.util.HashMap<>();
        java.util.Map<Integer, Integer> seen = count ? watchHits(tags.keySet(), players, now) : java.util.Map.of();
        for (Entity stand : tags.keySet()) {
            LootShare.Tag tag = tags.get(stand);
            boolean alone = true;
            for (Entity p : players) if (dist2(p, stand) < 35 * 35) alone = false;
            LootShare.Mob m = SHARE.see(stand.getId(), tag, stand.getX(), stand.getY(), stand.getZ(), alone, now);
            if (count || FishHud.watching(cfg)) others(stand, m, players, seen.getOrDefault(stand.getId(), 0), now);
            Entity body = bodies.get(stand);
            Entity at = body == null ? stand : body;
            SHARE.aura(stand.getId(), aura != null && dist2(at, mc.player) <= aura.range() * aura.range(), aura, now);
            List<Entity> parts = parts(stand, body, m.name, byId);
            if (hide && cfg.hiddenMobs.contains(m.name.replaceFirst("^Baby ", "")) && !(m.own && cfg.keepOwnMobs)) {
                hid.add(stand.getId());
                for (Entity p : parts) hid.add(p.getId());
                continue;
            }
            if (FishHud.shows(m.rarity, cfg.fishHp) && m.hp > 0 && dist2(at, mc.player) < 50 * 50) {
                Fight fight = FIGHTS.get(m.id);
                bars.add(new FishHud.Bar(m.name, m.rarity, m.hp, m.max, m.own ? Lang.t("toi") : fight == null ? null : fight.fisher,
                        m.ok(mc.player.getX(), mc.player.getY(), mc.player.getZ())));
            }
            if (count && LootShare.atLeast(m.rarity, cfg.shareCount)) {
                String text = counter(mc, stand, m, players);
                if (text != null) texts.put(stand.getId(), text);
            }
            if (outline && body != null && LootShare.atLeast(m.rarity, cfg.shareOutline) && Sight.sees(mc, body)) {
                int color = m.ok(mc.player.getX(), mc.player.getY(), mc.player.getZ()) ? GREEN : RED;
                for (Entity p : parts) out.put(p.getId(), color);
            }
        }
        for (Entity n : numbers) SHARE.onSplash(n.getId(), LootShare.splash(n.getCustomName().getString()), n.getX(), n.getY(), n.getZ(), now);
        for (String l : SHARE.report(now)) DropLog.write(l);
        if (SHARE.auraLost() && cfg.shareLost) {
            Titles.show(Lang.t("Ton aura ne tape plus : pas de lootshare !"), 0xFF5555);
            Sounds.alert("aura_lost");
        }
        SHARE.clean(now);
        bars.sort(java.util.Comparator.comparingInt((FishHud.Bar b) -> -LootShare.rank(b.rarity())).thenComparingDouble(b -> b.hp() / Math.max(1, b.max())));
        FishHud.set(bars);
        outlines = out;
        hidden = hid;
        counters = texts;
        Set<Integer> alive = new HashSet<>();
        for (Entity stand : tags.keySet()) alive.add(stand.getId());
        COUNT.keep(alive);
        FIGHTS.entrySet().removeIf(f -> {
            if (alive.contains(f.getKey()) || now - f.getValue().seen < 600) return false;
            if (f.getValue().note != null) DropLog.write(f.getValue().note);
            return true;
        });
    }

    /** Ligne remontée par un autre joueur : ce qui naît là est à lui. */
    private record Reel(Object owner, double x, double z, long at) {}

    /** Combat suivi pour le compteur. */
    private static final class Fight {
        double hp, x, z, mine;
        long seen;
        Object owner;
        /** Nom de celui qui l'a pêché, ou null. */
        String fisher;
        boolean told;
        String note, name;
        /** Début du passage dans l'aura d'un joueur en Blaze armor. */
        final java.util.Map<Object, Long> aura = new java.util.HashMap<>();
    }

    private static final java.util.Map<Integer, Fight> FIGHTS = new java.util.HashMap<>();
    /** Joueurs vus : identifiant → pseudo. */
    private static final java.util.Map<Object, String> NAMES = new java.util.HashMap<>();
    private static final List<Reel> REELS = new ArrayList<>();
    private static final java.util.Map<Integer, Object> hookOwners = new java.util.HashMap<>();
    /** Dernier lancer ou retour de ligne de chaque joueur : ce geste-là n'est pas un coup. */
    private static final java.util.Map<Object, Long> HOOK_MOVED = new java.util.HashMap<>();
    /** Dernière fois que chaque joueur tenait une arme (on repasse vite à la canne). */
    private static final java.util.Map<Object, Long> ARMED = new java.util.HashMap<>();
    private static final java.util.Map<Object, LootShare.Aura> AURAS = new java.util.HashMap<>();
    private static long aurasAt;

    /** Ce que les gestes ne montrent pas : qui a pêché le mob, les capacités sans animation, l'aura de la Blaze armor. */
    private static void others(Entity stand, LootShare.Mob m, List<Entity> players, int visible, long now) {
        Fight f = FIGHTS.get(m.id);
        if (f == null) {
            f = new Fight();
            f.hp = m.hp;
            f.name = m.name;
            f.mine = m.mine;
            if (m.name.equals("Water Hydra")) for (Fight o : FIGHTS.values()) { // divisée en deux : même pêcheur
                if (o.owner != null && o.name.equals(m.name) && now - o.seen < 2500 && Math.hypot(o.x - m.x, o.z - m.z) < 5) {
                    f.owner = o.owner;
                    f.fisher = o.fisher;
                    f.told = true; // déjà annoncée quand elle est sortie de l'eau
                }
            }
            FIGHTS.put(m.id, f);
        }
        if (f.owner == null && !m.own && !m.hatched && now - m.first < 1500) {
            double best = 3;
            for (Reel r : REELS) {
                double d = Math.hypot(r.x() - m.x, r.z() - m.z);
                if (Math.abs(r.at() - m.first) > 600 || d >= best) continue;
                best = d;
                f.owner = r.owner();
                f.fisher = NAMES.get(r.owner());
            }
        }
        if (f.fisher == null && !m.own && !m.hatched && now - m.first < 4000) f.fisher = FishHud.caller(m.name, m.first);
        if (!f.told && m.own) {
            f.told = true;
            FishHud.mine(m.name, m.rarity, now);
        } else if (!f.told && f.owner != null && now - m.first > 250) { // le temps de voir si c'est la tienne
            f.told = true;
            FishHud.near(m.name, m.rarity, f.fisher, now);
        }
        if (f.owner != null) COUNT.hit(m.id, f.owner, "pêché");
        double lost = f.hp - m.hp;
        if (lost > 0) {
            // mob « à coups » : un PV = un coup, donc un joueur ; sinon on n'en cherche qu'un par perte
            int hits = (m.max < 1000 ? (int) Math.round(lost) : 1) - visible - (m.mine > f.mine ? 1 : 0);
            if (hits > 0) {
                List<fr.rate.core.ShareCount.Suspect> list = new ArrayList<>();
                for (Entity p : players) {
                    if (now - ARMED.getOrDefault(p.getUUID(), 0L) > 1500) continue;
                    double[] a = aim(p, stand);
                    if (a[0] <= 15 || a[0] <= 40 && a[1] > 0.85) list.add(new fr.rate.core.ShareCount.Suspect(p.getUUID(), a[0] * (1.5 - a[1])));
                }
                COUNT.blame(m.id, list, hits);
            }
        }
        if (m.max >= 1000) for (Entity p : players) {
            LootShare.Aura a = AURAS.get(p.getUUID());
            if (a == null || dist2(p, stand) > (a.range() + 1) * (a.range() + 1)) {
                f.aura.remove(p.getUUID());
                continue;
            }
            double sec = (now - f.aura.computeIfAbsent(p.getUUID(), k -> now)) / 1000.0;
            if (sec >= 1 && Math.floor(sec) * a.perSecond(m.max) >= m.need()) COUNT.hit(m.id, p.getUUID(), "aura");
        }
        f.hp = m.hp;
        f.mine = m.mine;
        f.x = m.x;
        f.z = m.z;
        f.seen = now;
    }

    /** {distance, alignement du regard (1 = plein centre)} ; l'étiquette est au-dessus du mob, on prend le meilleur des deux. */
    private static double[] aim(Entity p, Entity stand) {
        Vec3 l = p.getLookAngle();
        double x = stand.getX() - p.getX(), z = stand.getZ() - p.getZ(), dist = 1e9, best = -1;
        for (double down : new double[]{0, 1.5, 3}) {
            double y = stand.getY() - down - p.getY() - 1.6, d = Math.sqrt(x * x + y * y + z * z);
            dist = Math.min(dist, d);
            best = Math.max(best, (x * l.x + y * l.y + z * l.z) / Math.max(0.1, d));
        }
        return new double[]{dist, best};
    }

    /** Joueurs en train de frapper ou de tirer : on retient les mobs qu'ils touchent sans doute. @return nombre de coups vus par mob */
    private static java.util.Map<Integer, Integer> watchHits(Set<Entity> stands, List<Entity> players, long now) {
        java.util.Map<Integer, Integer> out = new java.util.HashMap<>();
        if (now - aurasAt > 2000) {
            aurasAt = now;
            AURAS.clear();
            for (Entity p : players) {
                LootShare.Aura a = auraOf(p);
                if (a != null) AURAS.put(p.getUUID(), a);
            }
            ARMED.values().removeIf(t -> now - t > 60_000);
            HOOK_MOVED.values().removeIf(t -> now - t > 60_000);
            hookOwners.keySet().retainAll(otherHooks.keySet());
        }
        for (Entity p : players) {
            boolean swing = Boolean.TRUE.equals(read(p, "swinging", false)), use = Boolean.TRUE.equals(read(p, "isUsingItem", true));
            var held = ((Player) p).getMainHandItem();
            boolean some = held != null && !held.isEmpty(), rod = some && held.getHoverName().getString().contains("Rod"), weapon = some && !rod && weapon(held);
            if (weapon) ARMED.put(p.getUUID(), now);
            if (!swing && !use || !rod && !weapon) continue;
            // canne en main : seulement un vrai coup de près, pas le geste du lancer
            if (rod && (use || now - HOOK_MOVED.getOrDefault(p.getUUID(), 0L) < 700)) continue;
            for (Entity stand : stands) {
                double[] a = aim(p, stand);
                if (rod ? a[0] <= 6 && a[1] > 0.9 : fr.rate.core.ShareCount.hits(a[0], a[1])) {
                    COUNT.hit(stand.getId(), p.getUUID(), rod ? "canne" : "coup");
                    out.merge(stand.getId(), 1, Integer::sum);
                }
            }
        }
        return out;
    }

    private static String lore(net.minecraft.world.item.ItemStack st) {
        net.minecraft.world.item.component.ItemLore l = st == null || st.isEmpty() ? null : st.get(net.minecraft.core.component.DataComponents.LORE);
        if (l == null) return "";
        StringBuilder b = new StringBuilder();
        for (net.minecraft.network.chat.Component c : l.lines()) b.append(c.getString()).append(' ');
        return b.toString();
    }

    /** Un objet qui fait des dégâts, d'après sa description. Sans description lisible, on lui laisse le bénéfice du doute. */
    private static boolean weapon(net.minecraft.world.item.ItemStack st) {
        net.minecraft.world.item.component.ItemLore l = st.get(net.minecraft.core.component.DataComponents.LORE);
        if (l == null || l.lines().isEmpty()) return !st.getHoverName().getString().contains("SkyBlock Menu");
        for (net.minecraft.network.chat.Component c : l.lines()) {
            String s = c.getString();
            if (s.contains("Damage:") || s.contains("Ability:")) return true;
        }
        return false;
    }

    private static String counter(Minecraft mc, Entity stand, LootShare.Mob m, List<Entity> players) {
        double range = LootShare.RANGE * LootShare.RANGE;
        Set<Object> near = new HashSet<>();
        for (Entity p : players) if (dist2(p, stand) <= range) near.add(p.getUUID());
        boolean me = dist2(mc.player, stand) <= range;
        Fight f = FIGHTS.get(m.id);
        if (f != null && near.size() > 0) { // journal : qui a été compté, et qui ne l'a pas été
            StringBuilder yes = new StringBuilder(), no = new StringBuilder();
            for (Entity p : players) {
                if (!near.contains(p.getUUID())) continue;
                String how = COUNT.how(m.id, p.getUUID()), who = read(p, "getName", true) instanceof net.minecraft.network.chat.Component c ? c.getString() : "?";
                var held = ((Player) p).getMainHandItem();
                if (how != null) yes.append(' ').append(who).append(" (").append(how).append(')');
                else no.append(' ').append(who).append(" (").append(held == null || held.isEmpty() ? "rien" : held.getHoverName().getString()).append(", ").append(Math.round(Math.sqrt(dist2(p, stand)))).append(" m)");
            }
            f.note = "COMPTEUR  " + m.name + "  " + (COUNT.count(m.id, near) + (me && m.qualified() ? 1 : 0)) + "/" + (near.size() + (me ? 1 : 0)) + "  comptés :" + yes + "  pas vus :" + no;
        }
        return fr.rate.core.ShareCount.label(COUNT.count(m.id, near) + (me && m.qualified() ? 1 : 0), near.size() + (me ? 1 : 0));
    }

    /** Capacité (clic droit) ou tir à l'arc depuis le dernier passage. */
    private static volatile boolean use, shot;
    /** Coup dans le vide : la « Swing Range » de SkyBlock touche plus loin que le jeu normal. */
    private static volatile boolean swung;
    private static volatile Entity struck;
    /** Dernière place connue de ton bouchon : c'est là que naît ce que tu pêches. */
    private static double hookX, hookY, hookZ, oldX, oldY, oldZ;
    private static long hookAt, oldAt, hookBorn;
    private static Entity hookSeen;
    /** Bouchons des autres joueurs au dernier passage. */
    private static java.util.Map<Integer, double[]> otherHooks = java.util.Map.of();
    private static Entity lastHooked;

    /** Clic du joueur en jeu (mixin) : attaque, ou capacité de l'objet tenu. */
    public static void clicked(boolean right) {
        Minecraft mc = Minecraft.getInstance();
        if (broken || mc.player == null || mc.gui.screen() != null) return;
        if (right) {
            if (!holdsRod(mc)) use = true;
            return;
        }
        Object hit = read(mc, "hitResult", false);
        if (hit != null && read(hit, "getEntity", true) instanceof Entity e) {
            SHARE.strike(e.getX(), e.getY(), e.getZ(), System.currentTimeMillis());
            struck = e;
        }
        else if (mc.player.getMainHandItem().getItem() instanceof net.minecraft.world.item.BowItem) shot = true;
        else swung = true;
    }

    private static final java.util.Map<String, java.util.Optional<java.lang.reflect.AccessibleObject>> READ = new java.util.concurrent.ConcurrentHashMap<>();

    /** Champ ou méthode sans paramètre lu par son nom, null s'il n'existe pas dans cette version. */
    static Object read(Object o, String name, boolean method) {
        try {
            var a = READ.computeIfAbsent(o.getClass().getName() + "." + name, k -> {
                try {
                    java.lang.reflect.AccessibleObject x = method ? o.getClass().getMethod(name) : o.getClass().getField(name);
                    return java.util.Optional.of(x);
                } catch (ReflectiveOperationException e) {
                    return java.util.Optional.empty();
                }
            }).orElse(null);
            return a == null ? null : a instanceof Method m ? m.invoke(o) : ((java.lang.reflect.Field) a).get(o);
        } catch (Throwable t) {
            return null;
        }
    }

    private static LootShare.Aura aura;
    private static long auraReadAt;

    /** Aura de l'armure portée (Blaze, Frozen Blaze), relue chaque seconde ; null sans l'armure complète. */
    private static LootShare.Aura aura(Minecraft mc, long now) {
        if (now - auraReadAt < 1000) return aura;
        auraReadAt = now;
        return aura = auraOf(mc.player);
    }

    private static LootShare.Aura auraOf(Entity player) {
        List<String> names = new ArrayList<>();
        StringBuilder lore = new StringBuilder();
        for (String slot : new String[]{"HEAD", "CHEST", "LEGS", "FEET"}) {
            net.minecraft.world.item.ItemStack st = EntityScan.armor(player, slot);
            if (st == null) return null;
            names.add(st.getHoverName().getString());
            if (lore.length() > 0) continue;
            net.minecraft.world.item.component.ItemLore l = st.get(net.minecraft.core.component.DataComponents.LORE);
            if (l != null) for (net.minecraft.network.chat.Component c : l.lines()) lore.append(c.getString()).append(' ');
        }
        return LootShare.Aura.of(names, lore.toString());
    }

    /** Mob accroché à ton bouchon (et non un mob qui nage simplement à côté). */
    private static Entity hookedIn() {
        Object h = CastDetector.currentHook();
        return h != null && read(h, "getHookedIn", true) instanceof Entity e ? e : null;
    }

    /** Un autre joueur est à côté de ce mob ou le regarde : ses dégâts peuvent être les siens. */
    private static boolean contested(Entity stand, List<Entity> players) {
        for (Entity p : players) {
            double d2 = dist2(p, stand);
            if (d2 < 12 * 12) return true;
            if (d2 > 40 * 40) continue;
            Vec3 l = p.getLookAngle();
            double d = Math.sqrt(d2), dot = (stand.getX() - p.getX()) * l.x + (stand.getY() - p.getY() - 1.6) * l.y + (stand.getZ() - p.getZ()) * l.z;
            if (dot / d > 0.94) return true;
        }
        return false;
    }

    /** Canne à pêche en main : le clic gauche frappe (compté), le clic droit lance ou remonte la ligne (pas un coup). */
    private static boolean holdsRod(Minecraft mc) {
        var held = mc.player.getMainHandItem();
        return held != null && !held.isEmpty() && held.getHoverName().getString().contains("Rod");
    }

    /** Tête du cocon (la même que les larves du Rift ; texture relevée par SkyHanni). */
    private static final String COCOON = "4ceb0ed8fc2272b3d3d820676d52a38e7b2e8da8c687a233e0dabaa16c0e96df";
    /** Armor stands déjà regardés : nombre d'essais (la tête arrive un peu après l'entité), ou -1 si c'est un cocon. */
    private static final java.util.Map<Integer, Integer> CHECKED = new java.util.HashMap<>();

    private static boolean isCocoon(Entity stand) {
        int tries = CHECKED.getOrDefault(stand.getId(), 0);
        if (tries < 0) return true;
        if (tries > 10) return false;
        if (CHECKED.size() > 4000) CHECKED.clear();
        boolean yes = COCOON.equals(HeadTexture.hash(EntityScan.head(stand)));
        CHECKED.put(stand.getId(), yes ? -1 : tries + 1);
        return yes;
    }

    /** Écart entre ton viseur et le mob (0 = plein centre), infini s'il n'est pas visé ou trop loin. */
    private static double aimed(Minecraft mc, Vec3 look, Entity stand, Entity body, double reach) {
        Vec3 eye = mc.player.getEyePosition();
        double x = stand.getX() - eye.x, z = stand.getZ() - eye.z;
        double low = (body == null ? stand.getY() - 1.5 : body.getY()) - eye.y, high = stand.getY() - eye.y;
        double best = Double.MAX_VALUE, wide = body == null ? 1 : body.getBbWidth() / 2 + 0.6;
        for (int i = 0; i <= 2; i++) { // pieds, milieu, tête
            double y = low + (high - low) * i / 2, d = Math.sqrt(x * x + y * y + z * z);
            if (d > reach) continue;
            if (d < 1.5) return 0;
            double cos = (x * look.x + y * look.y + z * look.z) / d, off = Math.sqrt(Math.max(0, 1 - cos * cos)) * d;
            if (cos > 0 && off < Math.max(1.2, wide) + d * 0.04) best = Math.min(best, off / d);
        }
        return best;
    }

    /**
     * Hypixel crée l'étiquette juste après le mob : c'est l'entité numéro « étiquette - 1 », sauf pour ces mobs
     * faits de plusieurs morceaux (décalages relevés par le mod Feesh).
     */
    private static final java.util.Map<String, Integer> SHIFT = java.util.Map.of("Werewolf", 2, "Fire Eel", 11, "Drowned Captain", 6,
            "Puddle Jumper", 2, "Reindrake", 8, "Titanoboa", 43);

    private static boolean model(Entity e) {
        if (e instanceof ArmorStand || e == Minecraft.getInstance().player || e instanceof Player && e.getUUID().version() == 4) return false;
        return e instanceof net.minecraft.world.entity.LivingEntity || e instanceof net.minecraft.world.entity.Display;
    }

    /** Le modèle du mob sous ce nom ; sinon l'entité vivante la plus proche en dessous. */
    static Entity body(Entity stand, String name, java.util.Map<Integer, Entity> byId, List<Entity> all) {
        Entity e = byId.get(stand.getId() - SHIFT.getOrDefault(name, 1));
        if (e != null && model(e) && dist2(e, stand) < 100) return e;
        Entity best = null;
        double bd = 2.5 * 2.5;
        for (Entity o : all) {
            if (!model(o)) continue;
            double dx = o.getX() - stand.getX(), dz = o.getZ() - stand.getZ(), d = dx * dx + dz * dz;
            if (d < bd && o.getY() <= stand.getY() + 0.5 && stand.getY() - o.getY() < 8) {
                bd = d;
                best = o;
            }
        }
        return best;
    }

    /** Tous les morceaux d'un mob : son modèle, sa monture, son cavalier, et les étages du Wiki Tiki et du Magma Pillar. */
    static List<Entity> parts(Entity stand, Entity body, String name, java.util.Map<Integer, Entity> byId) {
        List<Entity> out = new ArrayList<>();
        if (body == null) return out;
        out.add(body);
        if (body.getVehicle() != null) out.add(body.getVehicle());
        out.addAll(body.getPassengers());
        int[] more = name.equals("Wiki Tiki") || name.equals("WikiTiki") ? new int[]{3, 5, 7} : name.equals("Magma Pillar") ? new int[]{2, 3, 4, 5, 6, 7, 8, 9} : new int[0];
        for (int s : more) {
            Entity e = byId.get(stand.getId() - s);
            if (e != null) out.add(e);
        }
        out.removeIf(e -> e instanceof Player && e.getUUID().version() == 4);
        return out;
    }

    static double dist2(Entity a, Entity b) {
        double dx = a.getX() - b.getX(), dy = a.getY() - b.getY(), dz = a.getZ() - b.getZ();
        return dx * dx + dy * dy + dz * dz;
    }
}

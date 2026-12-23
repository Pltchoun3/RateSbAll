package fr.rate;

import fr.rate.core.CatchMessages;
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
    private static int ticks;
    private static boolean broken;

    private MobWatch() {}

    /** Appelé par le mixin de rendu, pour chaque entité et à chaque image. */
    public static boolean isHidden(Entity e) {
        Set<Integer> h = hidden;
        return !h.isEmpty() && e != null && h.contains(e.getId());
    }

    /** Couleur du contour de cette entité (mixin de rendu), 0 = aucun. */
    public static int outline(Entity e) {
        java.util.Map<Integer, Integer> o = outlines;
        return o.isEmpty() || e == null ? 0 : o.getOrDefault(e.getId(), 0);
    }

    static boolean hiding(RateConfig cfg) {
        return !cfg.hiddenMobs.isEmpty() && ("ALWAYS".equals(cfg.hideMobsWhen) || "PARTY".equals(cfg.hideMobsWhen) && Party.in());
    }

    static void onChat(String text, long now) {
        Party.onChat(text);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (SHARE.onChat(text, mc.player.getX(), mc.player.getY(), mc.player.getZ(), now)) return;
        if (text.contains("Double Hook!")) {
            doubleHook = now;
            return;
        }
        String c = CatchMessages.creature(text);
        if (c != null) SHARE.caught(c, now - doubleHook < 1000 || text.contains("DOUBLE HOOK") ? 2 : 1, now);
    }

    private static long doubleHook;

    static void reset() {
        SHARE.clear();
        CHECKED.clear();
        outlines = java.util.Map.of();
        hidden = Set.of();
    }

    static void tick(Minecraft mc) {
        if (broken) return;
        if (mc.player != null && mc.gui.screen() == null) { // bouton maintenu : compte comme des coups répétés
            boolean rod = holdsRod(mc); // lancer la ligne balance aussi le bras : avec une canne, seul le clic gauche compte
            if (mc.options.keyAttack.isDown() || !rod && swinging(mc.player)) attackAt = System.currentTimeMillis();
            if (!rod && mc.options.keyUse.isDown()) useAt = System.currentTimeMillis();
        }
        if ((++ticks & 1) != 0) return;
        RateConfig cfg = RateMod.config;
        boolean outline = !"OFF".equals(cfg.shareOutline), hide = hiding(cfg);
        if (mc.level == null || mc.player == null || !outline && !hide) {
            if (!outlines.isEmpty() || !hidden.isEmpty()) reset();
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
        for (Object o : EntityScan.entities(mc)) {
            if (!(o instanceof Entity e)) continue;
            all.add(e);
            if (e instanceof ArmorStand) {
                if (e.hasCustomName()) stands.add(e);
            } else if (e instanceof Player && e != mc.player && e.getUUID().version() == 4) {
                players.add(e); // vrais joueurs (les PNJ et mobs « joueurs » ont un autre type d'identifiant)
            }
        }
        Vec3 look = mc.player.getLookAngle();
        boolean use = now - useAt < 450, attack = use || now - attackAt < 250;
        for (Entity s : all) if (s instanceof ArmorStand && !s.hasCustomName() && dist2(s, mc.player) < 40 * 40 && isCocoon(s)) SHARE.cocoon(s.getX(), s.getY(), s.getZ(), now);
        List<LootShare.Mob> seen = new ArrayList<>();
        LootShare.Mob target = null;
        java.util.Map<Integer, Integer> out = new java.util.HashMap<>();
        java.util.Map<Integer, Entity> byId = new java.util.HashMap<>();
        for (Entity e : all) byId.put(e.getId(), e);
        Set<Integer> hid = new HashSet<>();
        List<Entity> numbers = new ArrayList<>();
        for (Entity stand : stands) {
            String name = stand.getCustomName().getString();
            LootShare.Tag tag = LootShare.tag(name);
            if (tag == null) {
                if (LootShare.splash(name) > 0) numbers.add(stand);
                continue;
            }
            boolean alone = true;
            for (Entity p : players) if (dist2(p, stand) < 35 * 35) alone = false;
            LootShare.Mob m = SHARE.see(stand.getId(), tag, stand.getX(), stand.getY(), stand.getZ(), alone, now);
            Entity body = body(stand, m.name, byId, all);
            List<Entity> parts = parts(stand, body, m.name, byId);
            seen.add(m);
            if (hooked(stand, body)) SHARE.aim(m.id, now);
            if (attack && aimed(mc, look, stand, body)) {
                SHARE.aim(m.id, now);
                target = m;
            }
            if (hide && cfg.hiddenMobs.contains(m.name.replaceFirst("^Baby ", "")) && !(m.own && cfg.keepOwnMobs)) {
                hid.add(stand.getId());
                for (Entity p : parts) hid.add(p.getId());
                continue;
            }
            if (outline && body != null && LootShare.atLeast(m.rarity, cfg.shareOutline) && mc.player.hasLineOfSight(body)) {
int color = m.ok(mc.player.getX(), mc.player.getY(), mc.player.getZ()) ? GREEN : RED;
                for (Entity p : parts) out.put(p.getId(), color);
            }
        }
        for (LootShare.Mob m : seen) { // coups de zone : capacité autour de toi (Implosion…), ou voisins du mob frappé (Cleave)
            double dx = m.x - mc.player.getX(), dy = m.y - mc.player.getY(), dz = m.z - mc.player.getZ();
            boolean near = use && dx * dx + dy * dy + dz * dz < 13 * 13;
            boolean beside = target != null && Math.abs(m.x - target.x) < 4 && Math.abs(m.z - target.z) < 4;
            if (near || beside) SHARE.aim(m.id, now);
        }
        for (Entity n : numbers) SHARE.onSplash(n.getId(), LootShare.splash(n.getCustomName().getString()), n.getX(), n.getY(), n.getZ(), now);
        for (String l : SHARE.report(now)) DropLog.write(l);
        SHARE.clean(now);
        outlines = out;
        hidden = hid;
    }

    private static volatile long useAt, attackAt;

    /** Clic du joueur en jeu (mixin) : attaque, ou capacité de l'objet tenu. */
    public static void clicked(boolean use) {
        Minecraft mc = Minecraft.getInstance();
        if (broken || mc.player == null || mc.gui.screen() != null || use && holdsRod(mc)) return;
        if (use) useAt = System.currentTimeMillis();
        else attackAt = System.currentTimeMillis();
    }

    /** Canne à pêche en main : le clic gauche frappe (compté), le clic droit lance ou remonte la ligne (pas un coup). */
    private static boolean holdsRod(Minecraft mc) {
        var held = mc.player.getMainHandItem();
        return held != null && !held.isEmpty() && held.getHoverName().getString().contains("Rod");
    }

    /** Ton bouchon est accroché à ce mob. */
    private static boolean hooked(Entity stand, Entity body) {
        if (!(CastDetector.currentHook() instanceof Entity h)) return false;
        Entity e = body == null ? stand : body;
        double r = Math.max(0.6, e.getBbWidth() / 2) + 0.4;
        return Math.abs(h.getX() - e.getX()) < r && Math.abs(h.getZ() - e.getZ()) < r && h.getY() > e.getY() - 0.5 && h.getY() < stand.getY() + 0.5;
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

    private static java.lang.reflect.Field swingField;
    private static Method swingMethod;
    private static boolean swingSearched;

    /** Le bras frappe. Champ « swinging » en 26.2, absent en 26.3 : cherché par son nom, sinon les touches de la souris suffisent. */
    private static boolean swinging(Object player) {
        try {
            if (!swingSearched) {
                swingSearched = true;
                try {
                    swingField = player.getClass().getField("swinging");
                } catch (NoSuchFieldException gone) {
                    for (Method m : player.getClass().getMethods()) {
                        if (m.getName().equals("isSwinging") && m.getParameterCount() == 0
                                || m.getName().equals("getAttackAnim") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == float.class) swingMethod = m;
                    }
                }
            }
            if (swingField != null) return swingField.getBoolean(player);
            Object v = swingMethod == null ? null : swingMethod.getParameterCount() == 0 ? swingMethod.invoke(player) : swingMethod.invoke(player, 1f);
            return Boolean.TRUE.equals(v) || v instanceof Float f && f > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Le mob est au bout de ton viseur (cône de 12°, 40 blocs, plus large de près). */
    private static boolean aimed(Minecraft mc, Vec3 look, Entity stand, Entity body) {
        Vec3 eye = mc.player.getEyePosition();
        double x = stand.getX() - eye.x, z = stand.getZ() - eye.z;
        double low = (body == null ? stand.getY() - 1.5 : body.getY()) - eye.y, high = stand.getY() - eye.y;
        for (int i = 0; i <= 2; i++) { // pieds, milieu, tête
            double y = low + (high - low) * i / 2, d = Math.sqrt(x * x + y * y + z * z);
            if (d > 40) continue;
            if (d < 1.5) return true;
            double cos = (x * look.x + y * look.y + z * look.z) / d;
            if (cos > 0 && Math.sqrt(Math.max(0, 1 - cos * cos)) * d < Math.max(Math.max(1.3, body == null ? 0 : body.getBbWidth() / 2 + 0.6), d * 0.2)) return true;
        }
        return false;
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
    private static Entity body(Entity stand, String name, java.util.Map<Integer, Entity> byId, List<Entity> all) {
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
    private static List<Entity> parts(Entity stand, Entity body, String name, java.util.Map<Integer, Entity> byId) {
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

    private static double dist2(Entity a, Entity b) {
        double dx = a.getX() - b.getX(), dy = a.getY() - b.getY(), dz = a.getZ() - b.getZ();
        return dx * dx + dy * dy + dz * dz;
    }
}

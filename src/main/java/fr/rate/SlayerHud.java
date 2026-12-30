package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.core.SlayerFight;
import fr.rate.core.SlayerFight.Stand;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Aide pour ton boss de slayer : HUD, alertes en grand, et mobs importants entourés. Affichage seulement : aucune touche, aucun clic.
 * Un mob ou un bloc n'est marqué que si tu le vois, jamais derrière un mur.
 */
public final class SlayerHud {
    private SlayerHud() {}

    static final SlayerFight FIGHT = new SlayerFight();
    private static SlayerFight.Seen seen = new SlayerFight.Seen();
    /** Entité → couleur de son contour. */
    private static volatile Map<Integer, Integer> outlines = Map.of();
    private static final String NUKEKUBI = "eb07594e2df273921a77c101d0bfdfa1115abed5b9b2029eb496ceba9bdbb4b3";
    private static final int CYAN = 0xFF55FFFF, RED = 0xFFFF5555;
    private static Object level;
    private static int ticks;
    private static boolean broken;
    /** Beacon lancé par le boss : dernière place, puis bloc posé. */
    private static final Map<Integer, double[]> THROWN = new HashMap<>();
    private static BlockPos glyph;
    private static long glyphAt, laserAt;

    static boolean on(String key) {
        return !RateMod.config.slayerOff.contains(key);
    }

    /** Couleur du contour de cette entité (mixin de rendu), 0 = aucun. */
    static int outline(Entity e) {
        Map<Integer, Integer> o = outlines;
        return o.isEmpty() || e == null ? 0 : o.getOrDefault(e.getId(), 0);
    }

    static void onChat(String text, long now) {
        alert(FIGHT.onChat(text, now));
        SlayerFight.Kill k = FIGHT.takeKill();
        if (k == null || k.ms() < 500) return;
        long best = RateMod.config.slayerBest.getOrDefault(k.key(), 0L);
        boolean record = best == 0 || k.ms() < best;
        if (record) RateMod.config.slayerBest.put(k.key(), k.ms());
        if (!on("msg:time")) return;
        String t = Lang.t("§eBoss tué en §f") + SlayerFight.sec(k.ms()) + (best == 0 ? "" : record ? Lang.t(" §a§lRECORD ! §7avant : ") + SlayerFight.sec(best) : Lang.t(" §7record : ") + SlayerFight.sec(best));
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(RateMod.msg(t));
        });
        if (record) RateMod.pendingSave = true;
    }

    private static void alert(SlayerFight.Alert a) {
        if (a == null || !RateMod.config.slayerHelp || !on("alert") || !on(a.key())) return;
        Titles.show(a.text(), a.color());
        if (on("alert:sound")) Minecraft.getInstance().execute(() -> Sounds.alert("slayer.help"));
    }

    static void reset() {
        FIGHT.reset();
        MINIS.clear();
        clear();
    }

    private static void clear() {
        hidden = Set.of();
        outlines = Map.of();
        Waypoints.LIVE.clear();
        Waypoints.TRACES.clear();
        Waypoints.TAGS.clear();
        THROWN.clear();
        glyph = null;
        glyphAt = laserAt = 0;
        pillarSeen = 0;
        seen = new SlayerFight.Seen();
    }

    /** Une fois par seconde : la quête, au scoreboard. */
    static void board() {
        alert(FIGHT.onBoard(ScoreboardReader.lastLines));
    }

    static void tick(Minecraft mc) {
        if (broken) return;
        if (mc.level != level) {
            level = mc.level;
            reset();
        }
        if ((++ticks & 1) != 0) return;
        writeNotes();
        if (!RateMod.config.slayerHelp || mc.player == null || mc.level == null || FIGHT.quest == null && !FIGHT.fighting()) {
            if (!outlines.isEmpty() || !Waypoints.LIVE.isEmpty() || !Waypoints.TRACES.isEmpty() || !Waypoints.TAGS.isEmpty() || !hidden.isEmpty()) clear();
            return;
        }
        try {
            scan(mc, System.currentTimeMillis());
        } catch (Throwable t) { // une version de Minecraft trop différente : on coupe la fonction, pas le jeu
            broken = true;
            reset();
            System.err.println("[Rate] aide des slayers désactivée : " + t);
        }
    }

    private static void scan(Minecraft mc, long now) {
        List<Entity> all = new ArrayList<>();
        List<Stand> names = new ArrayList<>();
        Map<Integer, Entity> byId = new HashMap<>();
        for (Object o : EntityScan.entities(mc)) {
            if (!(o instanceof Entity e) || MobWatch.dist2(e, mc.player) > 48 * 48) continue;
            all.add(e);
            byId.put(e.getId(), e);
            if (e instanceof ArmorStand && e.hasCustomName()) names.add(new Stand(e.getId(), e.getCustomName().getString(), e.getX(), e.getY(), e.getZ()));
        }
        SlayerFight.Seen s = new SlayerFight.Seen();
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getLookAngle();
        s.px = eye.x;
        s.py = eye.y;
        s.pz = eye.z;
        s.lx = look.x;
        s.ly = look.y;
        s.lz = look.z;
        FIGHT.me = fr.rate.core.Tracker.self.get();
        Stand mine = FIGHT.find(names, s, now);
        Entity body = mine == null ? null : MobWatch.body(byId.get(mine.id()), "", byId, all);

        s.invisible = body != null && Boolean.TRUE.equals(MobWatch.read(body, "isInvisible", true));
        SlayerFight.Type type = FIGHT.type;
        List<Entity> heads = new ArrayList<>();
        if (type == SlayerFight.Type.VOIDGLOOM) voidgloom(mc, all, names, body, s, heads, now);
        if (type == SlayerFight.Type.INFERNO) {
            ItemStack st = mc.player.getMainHandItem();
            s.dagger = SlayerFight.dagger(st.getHoverName().getString());
            if (s.dagger != null) s.attuned = SlayerFight.attuned(lore(st));
        }
        for (SlayerFight.Alert a : FIGHT.update(mine, names, s, now)) alert(a);
        seen = s;
        note(names, s, mine != null);

        Map<Integer, Integer> out = new HashMap<>();
        List<Waypoints.Point> live = new ArrayList<>();
        List<Waypoints.Trace> traces = new ArrayList<>();
        List<Waypoints.Tag> tags = new ArrayList<>();
        if (on("tag") && FIGHT.fighting() && body != null && !s.invisible && Sight.sees(mc, body)) tags.add(new Waypoints.Tag(body, FIGHT.onBoss(s, now)));
        if (body != null && on("mark:boss") && !s.invisible && mark(mc, out, body, bossColor()) && MobWatch.dist2(body, mc.player) > 5 * 5) line(traces, "line:boss", body, bossColor());
        for (Stand n : names) {
            String mini = SlayerFight.miniboss(n.name());
            if (mini == null) continue;
            Entity e = byId.get(n.id());
            if (!ownMini(mc, e, all)) continue; // celui d'un autre joueur
            if (MobWatch.dist2(e, mc.player) < 15 * 15) alert(FIGHT.mini(n.id(), mini));
            Entity mob = MobWatch.body(e, "", byId, all);
            if (on("mark:mini") && mark(mc, out, mob, CYAN)) line(traces, "line:mini", mob, CYAN);
            String life = SlayerFight.life(n.name());
            if (on("tag") && on("tag:others") && life != null && mob != null && Sight.sees(mc, mob)) tags.add(new Waypoints.Tag(mob, List.of(life)));
        }
        if (on("void:heads")) for (Entity h : heads) if (mark(mc, out, h, 0xFFFFAA00)) line(traces, "line", h, 0xFFFFAA00);
        if (FIGHT.type == SlayerFight.Type.INFERNO && on("inferno:shield")) for (SlayerFight.Shield sh : FIGHT.shields) {
            if (sh.boss()) continue;
            Entity demon = MobWatch.body(byId.get(sh.at().id()), "", byId, all);
            if (mark(mc, out, demon, color(sh.kind()))) line(traces, "line", demon, color(sh.kind()));
            if (on("tag") && on("tag:others") && demon != null && Sight.sees(mc, demon)) tags.add(new Waypoints.Tag(demon, SlayerFight.onDemon(sh, names)));
        }
        if (FIGHT.possessed != null && on("sven:soul")) {
            Stand p = FIGHT.possessed;
            Entity wolf = MobWatch.body(byId.get(p.id()), "", byId, all);
            if (wolf != null && Sight.sees(mc, wolf)) {
                out.put(wolf.getId(), 0xFFFF55FF);
                line(traces, "line", wolf, 0xFFFF55FF);
                if (on("tag")) tags.add(new Waypoints.Tag(wolf, FIGHT.onBoss(s, now))); // le boss invisible est dans ce loup
                live.add(new Waypoints.Point(Waypoints.Kind.LABEL, wolf.getX() - 0.5, wolf.getY() + 0.6, wolf.getZ() - 0.5, Lang.t("POSSÉDÉ"), 0xFF55FF, null, 0));
            }
        }
        if (FIGHT.pillar == null) pillarSeen = 0;
        else if (on("inferno:pillar") && on("inferno:mark")) {
            Stand p = FIGHT.pillar;
            // vu une fois, son repère reste jusqu'à l'explosion, même si le boss passe devant ou si tu te retournes
            if (pillarSeen != p.id() && seesPillar(mc, p)) pillarSeen = p.id();
            if (pillarSeen == p.id()) {
                int color = SlayerFight.pillarSeconds(p) <= 3 ? 0xFF5555 : 0xFFAA00;
                live.add(new Waypoints.Point(Waypoints.Kind.PILLAR, p.x() - 0.5, p.y(), p.z() - 0.5, SlayerFight.pillarText(p), color, null, 0));
                line(traces, p.x(), p.y(), p.z(), color);
            }
        }
        if (FIGHT.eggs != null && on("tara:eggs") && box(mc, live, FIGHT.eggs, Lang.t("Œufs"), 0xFFAA00)) line(traces, FIGHT.eggs.x(), FIGHT.eggs.y() + 0.5, FIGHT.eggs.z(), 0xFFAA00);
        if (glyph != null && on("void:glyph") && Sight.point(mc, new Vec3(glyph.getX() + 0.5, glyph.getY() + 1.2, glyph.getZ() + 0.5))) {
            live.add(new Waypoints.Point(Waypoints.Kind.BLOCK, glyph.getX(), glyph.getY(), glyph.getZ(), "Glyph " + SlayerFight.sec(SlayerFight.GLYPH_MS - (now - glyphAt)), 0xFF5555, null, 0));
            line(traces, glyph.getX() + 0.5, glyph.getY() + 0.5, glyph.getZ() + 0.5, 0xFF5555);
        }
        outlines = out;
        hidden = RateMod.config.slayerHide && FIGHT.fighting() ? others(mc, names, body, byId, all) : Set.of();
        Waypoints.LIVE.clear();
        Waypoints.TRACES.clear();
        Waypoints.TAGS.clear();
        Waypoints.LIVE.addAll(live);
        Waypoints.TRACES.addAll(traces);
        Waypoints.TAGS.addAll(tags);
    }

    // ---- ce qui n'est pas à toi
    private static volatile Set<Integer> hidden = Set.of();
    /** Mini-boss déjà vus → le tien ? Le jeu n'écrit pas à qui il est : c'est au joueur le plus proche quand il apparaît. */
    private static final Map<Integer, Boolean> MINIS = new HashMap<>();

    /** Mob à ne pas dessiner pendant ton boss (mixin de rendu). Il est toujours là : on peut le frapper et il peut te frapper. */
    static boolean hides(Entity e) {
        Set<Integer> h = hidden;
        return !h.isEmpty() && e != null && h.contains(e.getId());
    }

    private static boolean player(Entity e) {
        return e instanceof net.minecraft.world.entity.player.Player && e.getUUID().version() == 4;
    }

    private static boolean ownMini(Minecraft mc, Entity stand, List<Entity> all) {
        if (MINIS.size() > 500) MINIS.clear();
        return MINIS.computeIfAbsent(stand.getId(), k -> {
            double me = MobWatch.dist2(stand, mc.player);
            if (me > 25 * 25) return false;
            for (Entity e : all) if (e != mc.player && player(e) && MobWatch.dist2(e, stand) < me) return false;
            return true;
        });
    }

    /** Tous les mobs à cacher : ni ton boss, ni ce qui va avec lui, ni tes mini-boss. */
    private static Set<Integer> others(Minecraft mc, List<Stand> names, Entity boss, Map<Integer, Entity> byId, List<Entity> all) {
        Set<Integer> out = new java.util.HashSet<>(), keep = new java.util.HashSet<>();
        if (boss != null) for (Entity p : MobWatch.parts(byId.get(boss.getId()), boss, "", byId)) keep.add(p.getId());
        List<Stand> away = new ArrayList<>();
        for (Stand n : names) {
            Entity st = byId.get(n.id());
            String mini = SlayerFight.miniboss(n.name());
            boolean hide = mini != null ? !ownMini(mc, st, all) : FIGHT.hide(names, n);
            if (hide) away.add(n);
            else if (mini != null || SlayerFight.mob(n.name())) for (Entity p : MobWatch.parts(st, MobWatch.body(st, "", byId, all), "", byId)) keep.add(p.getId());
        }
        for (Stand n : away) {
            Entity st = byId.get(n.id());
            out.add(n.id());
            for (Entity p : MobWatch.parts(st, MobWatch.body(st, "", byId, all), "", byId)) out.add(p.getId());
            if (SlayerFight.parse(n.name()) != null) for (Stand o : names) if (FIGHT.foreign(names, o) && Math.abs(o.id() - n.id()) <= 6) out.add(o.id()); // pseudo, temps, bouclier
        }
        out.removeAll(keep);
        out.removeIf(id -> player(byId.get(id)));
        return out;
    }

    // ---- noms vus pendant le dernier combat, pour comprendre si une aide manque (config/rate/slayer_names.txt)
    private static final java.util.Set<String> NOTED = new java.util.LinkedHashSet<>();
    private static String noted;
    private static boolean found;

    private static void note(List<Stand> names, SlayerFight.Seen s, boolean ok) {
        if (!FIGHT.fighting()) return;
        if (noted == null) noted = FIGHT.title();
        found |= ok;
        for (Stand n : names) {
            if (NOTED.size() >= 80 || Math.hypot(n.x() - s.px, n.z() - s.pz) > 12) continue;
            String t = SlayerFight.plain(n.name()).replaceAll("\\d[\\d,.]*", "#");
            if (!t.isEmpty()) NOTED.add(t);
        }
    }

    private static void writeNotes() {
        if (noted == null || FIGHT.fighting()) return;
        String text = java.time.LocalDateTime.now().withNano(0) + "  " + noted + (found ? "" : "  BOSS PAS TROUVÉ") + "\n  " + String.join("\n  ", NOTED) + "\n";
        noted = null;
        found = false;
        NOTED.clear();
        try {
            java.nio.file.Path f = RateMod.dir.resolve("slayer_names.txt");
            boolean big = java.nio.file.Files.exists(f) && java.nio.file.Files.size(f) > 200_000;
            java.nio.file.Files.writeString(f, text, java.nio.file.StandardOpenOption.CREATE, big ? java.nio.file.StandardOpenOption.TRUNCATE_EXISTING : java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException e) {
            // tant pis : ce fichier ne sert qu'à chercher un bug
        }
    }

    private static int pillarSeen;

    /** Le texte est au milieu ou au-dessus du pilier, dont les blocs peuvent le cacher : on regarde aussi juste devant, à plusieurs hauteurs. */
    private static boolean seesPillar(Minecraft mc, Stand p) {
        double dx = mc.player.getX() - p.x(), dz = mc.player.getZ() - p.z(), d = Math.max(0.01, Math.hypot(dx, dz)), out = Math.min(1, d);
        for (double y = -1; y <= 3; y += 1) if (Sight.point(mc, new Vec3(p.x() + dx / d * out, p.y() + y, p.z() + dz / d * out))) return true;
        return false;
    }

    /** Ligne du viseur jusqu'à ce mob, déjà marqué parce que tu le vois. */
    private static void line(List<Waypoints.Trace> out, String key, Entity mob, int color) {
        if (on("line") && on(key)) out.add(new Waypoints.Trace(mob, 0, 0, 0, color & 0xFFFFFF));
    }

    private static void line(List<Waypoints.Trace> out, double x, double y, double z, int color) {
        if (on("line")) out.add(new Waypoints.Trace(null, x, y, z, color));
    }

    private static boolean box(Minecraft mc, List<Waypoints.Point> live, Stand s, String label, int color) {
        if (!Sight.point(mc, new Vec3(s.x(), s.y() + 0.5, s.z()))) return false;
        live.add(new Waypoints.Point(Waypoints.Kind.BLOCK, s.x() - 0.5, s.y(), s.z() - 0.5, label, color, null, 0));
        return true;
    }

    private static boolean mark(Minecraft mc, Map<Integer, Integer> out, Entity body, int color) {
        if (body == null || !Sight.sees(mc, body)) return false;
        out.put(body.getId(), color);
        return true;
    }

    private static int bossColor() {
        for (SlayerFight.Shield s : FIGHT.shields) if (s.boss()) return color(s.kind());
        return FIGHT.hits > 0 ? 0xFFAA55FF : RED;
    }

    private static int color(String shield) {
        return switch (shield) {
            case "ASHEN" -> 0xFF555555;
            case "SPIRIT" -> 0xFFFFFFFF;
            case "AURIC" -> 0xFFFFFF55;
            default -> CYAN;
        };
    }

    private static List<String> lore(ItemStack st) {
        List<String> out = new ArrayList<>();
        net.minecraft.world.item.component.ItemLore l = st.get(net.minecraft.core.component.DataComponents.LORE);
        if (l != null) for (net.minecraft.network.chat.Component c : l.lines()) out.add(c.getString());
        return out;
    }

    /** Laser, Yang Glyph (porté, en l'air, posé) et têtes de Nukekubi. */
    private static void voidgloom(Minecraft mc, List<Entity> all, List<Stand> names, Entity body, SlayerFight.Seen s, List<Entity> heads, long now) {
        if (body != null) {
            Entity seat = body.getVehicle(); // pendant le laser, le boss est assis sur un support
            if (seat == null) laserAt = 0;
            else if (laserAt == 0) laserAt = now - (MobWatch.read(seat, "tickCount", false) instanceof Integer t ? Math.min(SlayerFight.LASER_MS, t * 50L) : 0);
            Object held = MobWatch.read(body, "getCarriedBlock", true);
            s.carriesGlyph = held != null && String.valueOf(held).toLowerCase(Locale.ROOT).contains("beacon");
        }
        s.laser = laserAt == 0 || now - laserAt > SlayerFight.LASER_MS ? -1 : now - laserAt;

        Map<Integer, double[]> flying = new HashMap<>();
        for (Entity e : all) {
            if (!(e instanceof ArmorStand)) continue;
            ItemStack head = EntityScan.head(e);
            if (head == null) continue;
            if ("Beacon".equals(SlayerFight.plain(head.getHoverName().getString()))) {
                // seulement un beacon parti de ton boss : d'autres joueurs peuvent combattre à côté
                if (THROWN.containsKey(e.getId()) || body != null && MobWatch.dist2(e, body) < 5 * 5) flying.put(e.getId(), new double[]{e.getX(), e.getY(), e.getZ()});
            } else if (MobWatch.dist2(e, mc.player) < 20 * 20 && NUKEKUBI.equals(HeadTexture.hash(head)) && FIGHT.ours(names, e.getX(), e.getY(), e.getZ(), 3)) {
                heads.add(e);
            }
        }
        for (Map.Entry<Integer, double[]> t : THROWN.entrySet()) {
            if (flying.containsKey(t.getKey())) continue;
            BlockPos at = beacon(mc, t.getValue());
            if (at != null) {
                glyph = at;
                glyphAt = now;
            }
        }
        THROWN.clear();
        THROWN.putAll(flying);
        if (glyph != null && (now - glyphAt > SlayerFight.GLYPH_MS + 1000 || !isBeacon(mc, glyph))) glyph = null;
        s.glyph = glyph == null ? -1 : now - glyphAt;
        s.carriesGlyph |= !flying.isEmpty();
        s.nukekubi = heads.size();
    }

    private static boolean isBeacon(Minecraft mc, BlockPos p) {
        return mc.level.getBlockState(p).getBlock().getClass().getSimpleName().contains("Beacon");
    }

    /** Le beacon posé là où celui en l'air a disparu. */
    private static BlockPos beacon(Minecraft mc, double[] at) {
        int x = (int) Math.floor(at[0]), y = (int) Math.floor(at[1]), z = (int) Math.floor(at[2]);
        for (int r = 0; r <= 2; r++) for (int dx = -r; dx <= r; dx++) for (int dy = -2; dy <= 3; dy++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            BlockPos p = new BlockPos(x + dx, y + dy, z + dz);
            if (isBeacon(mc, p)) return p;
        }
        return null;
    }

    // ------------------------------------------------------------------ HUD

    static List<MineHud.Line> lines(boolean sample) {
        List<SlayerFight.Line> l;
        if (sample) {
            SlayerFight f = new SlayerFight();
            SlayerFight.Seen s = new SlayerFight.Seen();
            s.dagger = "Twilight";
            s.attuned = "CRYSTAL";
            long now = System.currentTimeMillis();
            f.update(new Stand(1, "☠ Inferno Demonlord IV 87.2M/150M❤", 0, 2, 0), List.of(new Stand(1, "☠ Inferno Demonlord IV 87.2M/150M❤", 0, 2, 0), new Stand(2, "SPIRIT ♨5", 0, 2.3, 0), new Stand(3, "3:12", 0, 1.8, 0), new Stand(4, "4s 6 hits", 4, 0, 0)), s, now - 21_300);
            l = f.lines(s, now, 38_400, SlayerHud::on);
        } else {
            l = FIGHT.lines(seen, System.currentTimeMillis(), RateMod.config.slayerBest.getOrDefault(FIGHT.type + " " + FIGHT.tier, 0L), SlayerHud::on);
        }
        return l.stream().map(x -> new MineHud.Line(x.left(), x.right(), x.bar())).toList();
    }

    static String title(boolean sample) {
        return "§c§l" + (sample ? "Inferno Demonlord IV" : FIGHT.title());
    }

    static int x(RateConfig.HudPart p, int w) {
        return p.x >= 0 ? p.x : Math.round((Minecraft.getInstance().getWindow().getGuiScaledWidth() - w * p.scale) / 2);
    }

    static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!RateMod.config.slayerHelp || !on("hud") || FIGHT.quest == null && !FIGHT.fighting() || mc.player == null || mc.gui.hud.isHidden()
                || mc.gui.screen() instanceof HudEditorScreen || RateHud.tabHeld(mc) || RateHud.inStorage(mc)) return;
        List<MineHud.Line> lines = lines(false);
        RateConfig.Activity a = RateMod.config.activity("sven"); // les slayers partagent la même place
        if (lines.isEmpty() || a == null) return;
        RateConfig.HudPart p = RateMod.config.hudPart(a, "slayerhelp");
        String t = title(false);
        MineHud.draw(g, mc.font, lines, x(p, MineHud.width(mc.font, lines, t)), p.y, p.scale, "slayerhelp", t);
    }
}

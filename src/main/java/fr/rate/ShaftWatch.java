package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Mining;
import fr.rate.core.PartyNet;
import fr.rate.core.Shafts;
import fr.rate.core.Stats;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Glacite Mineshafts : type, endroits possibles des corpses et corpses trouvés.
 * Un corpse n'est marqué que si tu le vois vraiment, si tu l'ouvres, ou si quelqu'un donne sa position.
 */
final class ShaftWatch {
    private ShaftWatch() {}

    static final Map<String, Integer> COLORS = Map.of("LAPIS", 0x5577FF, "UMBER", 0xFFAA00, "TUNGSTEN", 0xC8CDD6, "VANGUARD", 0xFF9CF0);
    private static final int PARTY = 0x55FFFF;
    /** À cette distance, un endroit visible et sans corpse est vraiment vide (le serveur a envoyé l'entité). */
    private static final double SURE = 20;

    private static Object level;
    private static long levelAt;
    static String code;
    private static boolean announced;
    /** Corpses du mineshaft, d'après le Tab. */
    static int total;
    /** Corpses que tu as ouverts : ils restent dans le jeu, mais n'ont plus besoin de repère. */
    private static final List<int[]> OPENED = new ArrayList<>();
    /** 2e passage : des endroits remis parce qu'il manque un corpse, retirés seulement vus de près. */
    private static boolean again;
    static final int SPOT = 0x3DFF5C;

    private static boolean isOpened(double x, double y, double z) {
        for (int[] o : OPENED) if (Math.abs(o[0] - x) < 5 && Math.abs(o[1] - y) < 5 && Math.abs(o[2] - z) < 5) return true;
        return false;
    }

    static void reset() {
        Waypoints.POINTS.clear();
        code = null;
        announced = false;
        total = 0;
        OPENED.clear();
        again = false;
    }

    /** Deux fois par seconde. */
    static void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            levelAt = System.currentTimeMillis();
            reset();
        }
        long now = System.currentTimeMillis();
        // juste après un changement de serveur, le scoreboard et le Tab lus sont encore ceux d'avant
        if (mc.level == null || mc.player == null || now - levelAt < 3000) return;
        List<String> board = ScoreboardReader.lastLines;
        if (!Mining.shaft(ScoreboardReader.area, RateMod.tracker.area.get())) {
            if (code != null) reset();
            // dehors, il ne reste que les positions de la party, qui s'effacent toutes seules
            Waypoints.POINTS.removeIf(p -> p.kind == Waypoints.Kind.SPOT || p.kind == Waypoints.Kind.FOUND || p.kind == Waypoints.Kind.PARTY && p.until == 0);
            Rpf.room(null, now);
            return;
        }
        String read = Shafts.code(board), server = Shafts.server(board);
        if (read != null && !read.equals(code)) {
            code = read;
            again = false;
            spots();
        }
        if (code == null) return;
        RateMod.tracker.inShaft(code, server, now);
        Rpf.room(RateMod.config.corpseSync ? server : null, now);
        tab(mc);
        if (!announced && total > 0) announce(mc);
        look(mc, now);
    }

    private static void spots() {
        Waypoints.POINTS.removeIf(p -> p.kind == Waypoints.Kind.SPOT);
        for (int[] s : Shafts.spots(code)) {
            if (Waypoints.near(null, s[0], s[1], s[2], 5) == null && !isOpened(s[0], s[1], s[2])) {
                Waypoints.POINTS.add(new Waypoints.Point(Waypoints.Kind.SPOT, s[0], s[1], s[2], "Corpse ?", SPOT, null, 0));
            }
        }
        clean();
    }

    private static void tab(Minecraft mc) {
        int all = 0;
        for (String l : EntityScan.tabLines(mc)) if (Shafts.tab(l) != null) all++;
        total = all;
    }

    private static void announce(Minecraft mc) {
        announced = true;
        Map<String, Integer> types = new java.util.LinkedHashMap<>();
        for (String l : EntityScan.tabLines(mc)) {
            String[] c = Shafts.tab(l);
            if (c != null) types.merge(c[0], 1, Integer::sum);
        }
        StringBuilder sb = new StringBuilder();
        types.forEach((t, n) -> sb.append(sb.length() > 0 ? ", " : "").append(n).append(' ').append(Stats.pretty("corpse:" + t)));
        Shafts.Type t = Shafts.type(code);
        mc.player.sendSystemMessage(RateMod.msg("Mineshaft " + t.color() + "§l" + t.name() + "§r§7 · corpses : §f" + sb));
    }

    /** Corpses vus, et endroits vus vides. */
    private static void look(Minecraft mc, long now) {
        List<Entity> corpses = new ArrayList<>();
        List<String> types = new ArrayList<>();
        for (Object o : EntityScan.entities(mc)) {
            if (!(o instanceof ArmorStand s)) continue;
            ItemStack head = EntityScan.armor(s, "HEAD");
            String type = head == null ? null : Shafts.corpse(head.getHoverName().getString() + " " + id(head));
            if (type == null) continue;
            corpses.add(s);
            types.add(type);
        }
        for (int i = 0; i < corpses.size(); i++) {
            Entity e = corpses.get(i);
            if (isOpened(e.getX(), e.getY(), e.getZ())) continue;
            Waypoints.Point known = Waypoints.near(Waypoints.Kind.FOUND, e.getX(), e.getY(), e.getZ(), 5);
            if (known == null && Sight.sees(mc, e)) found(mc, types.get(i), (int) Math.floor(e.getX()), (int) Math.floor(e.getY()), (int) Math.floor(e.getZ()), null, now);
        }
        Vec3 eye = mc.player.getEyePosition();
        Waypoints.POINTS.removeIf(p -> {
            if (p.kind != Waypoints.Kind.SPOT || p.distance(eye.x, eye.y, eye.z) > (again ? 7 : SURE)) return false;
            for (Entity e : corpses) if (p.distance(e.getX(), e.getY(), e.getZ()) < 5) return false; // il y en a un : on attend que tu le voies
            return Sight.point(mc, new Vec3(p.x + 0.5, p.y + 1.2, p.z + 0.5));
        });
        clean();
        // plus aucun endroit alors qu'il manque un corpse : on les remet, une seule fois
        if (!again && RateMod.config.corpseSpots && total > 0 && located() < total && Waypoints.POINTS.stream().noneMatch(p -> p.kind == Waypoints.Kind.SPOT)) {
            again = true;
            spots();
        }
    }

    /** Données SkyBlock de l'objet (« id:"LAPIS_ARMOR_HELMET" »), au cas où son nom serait caché. */
    private static String id(ItemStack st) {
        try {
            Object data = net.minecraft.core.component.DataComponents.class.getField("CUSTOM_DATA").get(null);
            for (java.lang.reflect.Method m : st.getClass().getMethods()) {
                if (m.getName().equals("get") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(data)) return String.valueOf(m.invoke(st, data));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // nom seul
        }
        return "";
    }

    /** @param by joueur qui l'a trouvé, null = toi */
    private static void found(Minecraft mc, String type, int x, int y, int z, String by, long now) {
        if (Waypoints.near(Waypoints.Kind.FOUND, x, y, z, 5) != null || isOpened(x, y, z)) return;
        boolean told = Waypoints.near(Waypoints.Kind.PARTY, x, y, z, 6) != null;
        Waypoints.POINTS.removeIf(p -> p.kind != Waypoints.Kind.FOUND && p.distance(x, y, z) < 6);
        String name = Stats.pretty("corpse:" + type) + " Corpse";
        Waypoints.POINTS.add(new Waypoints.Point(Waypoints.Kind.FOUND, x, y, z, name, COLORS.get(type), type, 0));
        if (by == null) Rpf.corpse(type, x, y, z);
        clean();
        if (!RateMod.config.corpseFound || told) return;
        var line = RateMod.msg((by == null ? "" : "§b" + by + "§7 : ") + "§f" + name + "§7 " + Lang.t("trouvé") + " (" + x + " " + y + " " + z + ")");
        if (by == null) line = line.copy().append(button(Lang.t(" §b[Envoyer à la party]"), "/pc " + Shafts.share(x, y, z, name), Lang.t("Envoie la position dans le chat de la party")));
        mc.player.sendSystemMessage(line);
    }

    static Component button(String text, String command, String hover) {
        return Component.literal(text).withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }

    /** Un corpse annoncé par le serveur de Rate, dans le même mineshaft. */
    static void shared(com.google.gson.JsonObject o, long now) {
        Minecraft mc = Minecraft.getInstance();
        String type = PartyNet.string(o, "type");
        if (code == null || mc.player == null || !COLORS.containsKey(type) || !RateMod.config.corpseSync) return;
        found(mc, type, (int) PartyNet.number(o, "x"), (int) PartyNet.number(o, "y"), (int) PartyNet.number(o, "z"), PartyNet.string(o, "name"), now);
    }

    static void onChat(String text, long now) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        String msg = fr.rate.core.Tracker.clean(text);
        if (code != null && msg.matches("(?:LAPIS|UMBER|TUNGSTEN|VANGUARD) CORPSE LOOT!?(?: \\(\\d+\\))?")) { // ouvert : plus besoin du repère
            double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
            Waypoints.Point p = Waypoints.near(Waypoints.Kind.FOUND, x, y, z, 8);
            if (p == null) p = Waypoints.near(null, x, y, z, 8);
            int[] at = p == null ? new int[]{(int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)} : new int[]{(int) p.x, (int) p.y, (int) p.z};
            OPENED.add(at);
            Waypoints.POINTS.removeIf(o -> isOpened(o.x, o.y, o.z));
            clean();
            return;
        }
        if (!RateMod.config.partyWaypoints) return;
        Shafts.Shared s = Shafts.shared(text);
        if (s == null || s.player().equalsIgnoreCase(fr.rate.core.Tracker.self.get())) return;
        // dans un mineshaft jusqu'à la sortie, ailleurs deux minutes
        String corpse = s.label() == null || !s.label().endsWith("Corpse") ? null : Shafts.corpse(s.label().startsWith("Tungsten") ? "MINERAL" : s.label().startsWith("Umber") ? "YOG" : s.label());
        if (code != null && (isOpened(s.x(), s.y(), s.z()) || Waypoints.near(Waypoints.Kind.FOUND, s.x(), s.y(), s.z(), 5) != null)) return;
        Waypoints.POINTS.removeIf(p -> p.kind != Waypoints.Kind.FOUND && p.distance(s.x(), s.y(), s.z()) < 6);
        Waypoints.POINTS.add(new Waypoints.Point(Waypoints.Kind.PARTY, s.x(), s.y(), s.z(), (s.label() == null ? "" : s.label() + " §7· ") + "§b" + s.player(),
                corpse == null ? PARTY : COLORS.get(corpse), corpse, code != null ? 0 : now + 120_000));
        clean();
    }

    /** Corpses dont on connaît la place : ouverts, vus, ou donnés par la party. Chacun compte une seule fois. */
    private static int located() {
        int n = OPENED.size();
        for (Waypoints.Point p : Waypoints.POINTS) if (p.kind == Waypoints.Kind.FOUND || p.kind == Waypoints.Kind.PARTY && p.corpse != null) n++;
        return n;
    }

    /** Tous les corpses sont localisés : les endroits possibles restants ne servent plus. */
    private static void clean() {
        if (!RateMod.config.corpseSpots || total > 0 && located() >= total) Waypoints.POINTS.removeIf(p -> p.kind == Waypoints.Kind.SPOT);
    }

    /** /rate share : le repère le plus proche (à moins de 15 blocs), sinon ta position. */
    static void share() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Waypoints.Point p = Waypoints.near(Waypoints.Kind.FOUND, mc.player.getX(), mc.player.getY(), mc.player.getZ(), 15);
        RateMod.sendCommand("pc " + (p != null ? Shafts.share((int) p.x, (int) p.y, (int) p.z, p.label)
                : Shafts.share((int) Math.floor(mc.player.getX()), (int) Math.floor(mc.player.getY()), (int) Math.floor(mc.player.getZ()), null)));
    }
}

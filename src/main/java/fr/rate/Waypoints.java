package fr.rate;

import fr.rate.core.Project;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

/**
 * Repères dessinés par-dessus le jeu : une boîte de couleur autour de l'endroit, et la distance. Un repère marque un endroit
 * (liste publique, position envoyée par la party, corpse que tu as vu), jamais une entité cachée derrière un mur.
 */
public final class Waypoints {
    private Waypoints() {}

    enum Kind { SPOT, FOUND, PARTY, BLOCK, LABEL, PILLAR }

    static final class Point {
        final Kind kind;
        final double x, y, z;
        String label;
        int color;
        /** Type de corpse, ou null. */
        String corpse;
        /** Fin d'affichage, 0 = jusqu'au changement de monde. */
        long until;

        Point(Kind kind, double x, double y, double z, String label, int color, String corpse, long until) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.z = z;
            this.label = label;
            this.color = color;
            this.corpse = corpse;
            this.until = until;
        }

        double distance(double ox, double oy, double oz) {
            return Math.sqrt((x - ox) * (x - ox) + (y - oy) * (y - oy) + (z - oz) * (z - oz));
        }
    }

    static final List<Point> POINTS = new CopyOnWriteArrayList<>();
    /** Lieux des commissions : juste un nom et une distance. */
    static final List<Point> LABELS = new CopyOnWriteArrayList<>();

    /** Repères du combat en cours (slayer), refaits plusieurs fois par seconde. */
    static final List<Point> LIVE = new CopyOnWriteArrayList<>();

    /** Ligne du viseur jusqu'à un mob (suivi à chaque image) ou un endroit. */
    record Trace(net.minecraft.world.entity.Entity mob, double x, double y, double z, int color) {}

    static final List<Trace> TRACES = new CopyOnWriteArrayList<>();

    /** Infos écrites sur un mob que tu vois, suivies à chaque image. */
    record Tag(net.minecraft.world.entity.Entity mob, List<String> lines) {}

    static final List<Tag> TAGS = new CopyOnWriteArrayList<>();

    /** @param to milieu du corps du mob */
    static void tag(GuiGraphicsExtractor g, Font font, View view, int w, int h, double[] to, List<String> lines, double distance) {
        if (lines.isEmpty() || view.depth(to) <= Project.NEAR) return;
        double[] at = view.at(to);
        float scale = (float) Math.max(0.7, Math.min(1.25, 1.35 - distance / 25));
        int tw = 0;
        for (String l : lines) tw = Math.max(tw, font.width(l));
        double bw = (tw + 8) * scale, bh = (lines.size() * 10 + 4) * scale, x = at[0] - bw / 2, y = at[1] - bh / 2;
        if (distance < 5) { // collé au mob, son milieu sort vite de l'écran : le texte reste au bord
            x = Math.max(4, Math.min(w - bw - 4, x));
            y = Math.max(4, Math.min(h - bh - 60, y));
        } else if (at[0] < 0 || at[0] > w || at[1] < 0 || at[1] > h) return;
        if (x < w / 2.0 + 8 && x + bw > w / 2.0 - 8 && y < h / 2.0 + 8 && y + bh > h / 2.0 - 8) y = h / 2.0 + 10; // jamais sur le viseur
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(scale, scale);
        g.fill(0, 0, tw + 8, lines.size() * 10 + 4, 0x90000000);
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), (tw + 8 - font.width(lines.get(i))) / 2, 3 + i * 10, 0xFFFFFFFF, true);
        g.pose().popMatrix();
    }

    static Point near(Kind kind, double x, double y, double z, double range) {
        Point best = null;
        for (Point p : POINTS) {
            if (kind != null && p.kind != kind || p.distance(x, y, z) > range) continue;
            if (best == null || p.distance(x, y, z) < best.distance(x, y, z)) best = p;
        }
        return best;
    }

    static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (POINTS.isEmpty() && LABELS.isEmpty() && LIVE.isEmpty() && TRACES.isEmpty() && TAGS.isEmpty() || mc.player == null || mc.level == null || mc.gui.hud.isHidden()) return;
        long now = System.currentTimeMillis();
        POINTS.removeIf(p -> p.until > 0 && now > p.until);
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        View view = view(mc, w, h);
        for (Trace t : TRACES) {
            double[] to = {t.x, t.y, t.z};
            if (t.mob != null) {
                if (t.mob.isRemoved()) continue;
                Vec3 v = t.mob.getPosition(delta.getGameTimeDeltaPartialTick(false));
                to = new double[]{v.x, v.y + t.mob.getBbHeight() / 2, v.z};
            }
            trace(g, view, w, h, to, t.color);
        }
        // les plus loin d'abord : le plus proche est par-dessus
        List<Point> order = new ArrayList<>(POINTS);
        order.addAll(LABELS);
        order.addAll(LIVE);
        order.sort(java.util.Comparator.comparingDouble(p -> -p.distance(mc.player.getX(), mc.player.getY(), mc.player.getZ())));
        for (Point p : LIVE) if (p.kind == Kind.PILLAR && !onScreen(view, p, w, h)) {
            Vec3 look = mc.player.getLookAngle();
            aside(g, mc.font, p, look.x * (p.z + 0.5 - mc.player.getZ()) - look.z * (p.x + 0.5 - mc.player.getX()) >= 0, w, h);
        }
        for (Tag t : TAGS) {
            if (t.mob.isRemoved()) continue;
            Vec3 v = t.mob.getPosition(delta.getGameTimeDeltaPartialTick(false));
            tag(g, mc.font, view, w, h, new double[]{v.x, v.y + t.mob.getBbHeight() / 2, v.z}, t.lines, Math.sqrt(MobWatch.dist2(t.mob, mc.player)));
        }
        for (Point p : order) if (p.kind != Kind.FOUND || RateMod.config.corpseFound) draw(g, mc.font, view, w, h, p, p.distance(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
    }

    static boolean onScreen(View view, Point p, int w, int h) {
        double[] c = {p.x + 0.5, p.y + 1, p.z + 0.5};
        if (view.depth(c) <= Project.NEAR) return false;
        double[] at = view.at(c);
        return at[0] >= 0 && at[0] <= w && at[1] >= 0 && at[1] <= h;
    }

    /** Ligne du viseur jusqu'à ce point ; s'il est hors de l'écran ou derrière, elle va jusqu'au bord, du côté où tourner la tête. */
    static void trace(GuiGraphicsExtractor g, View view, int w, int h, double[] to, int color) {
        double[] from = {w / 2.0, h / 2.0}, at;
        if (view.depth(to) > Project.NEAR) {
            at = view.at(to);
        } else {
            double[] s = view.side(to);
            at = new double[]{from[0] + s[0] * (w + h), from[1] + s[1] * (w + h)};
        }
        double len = Math.hypot(at[0] - from[0], at[1] - from[1]);
        if (len < 8) return; // tu vises déjà dessus
        from = new double[]{from[0] + (at[0] - from[0]) * 5 / len, from[1] + (at[1] - from[1]) * 5 / len}; // le viseur reste visible
        double[] l = Project.clip(from, at, w, h);
        if (l == null) return;
        line(g, l, 2, 0xA0000000);
        line(g, l, 1, 0xFF000000 | color);
    }

    /** Danger hors de l'écran : son texte sur le bord, du côté où tourner la tête. */
    static void aside(GuiGraphicsExtractor g, Font font, Point p, boolean right, int w, int h) {
        String text = right ? p.label + " §l▶" : "§l◀§r " + p.label;
        int tw = font.width(text), x = right ? w * 3 / 4 - tw / 2 : w / 4 - tw / 2, y = h / 2 - 5;
        g.fill(x - 4, y - 4, x + tw + 4, y + 12, 0xB0000000);
        g.fill(x - 4, y + 12, x + tw + 4, y + 14, 0xFF000000 | p.color);
        g.text(font, text, x, y, 0xFF000000 | p.color, true);
    }

    /** Ce que voit la caméra : profondeur d'un point (négative = derrière), et sa place à l'écran. */
    interface View {
        double depth(double[] p);

        double[] at(double[] p);

        /** De quel côté est ce point (droite, bas), même derrière. */
        double[] side(double[] p);
    }

    private static final int[][] EDGES = {{0, 1}, {1, 3}, {3, 2}, {2, 0}, {4, 5}, {5, 7}, {7, 6}, {6, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

    static void draw(GuiGraphicsExtractor g, Font font, View view, int w, int h, Point p, double distance) {
        if (p.kind == Kind.LABEL) {
            double[] c = {p.x + 0.5, p.y + 1, p.z + 0.5};
            if (view.depth(c) <= Project.NEAR) return;
            double[] at = view.at(c);
            if (at[0] < 0 || at[0] > w || at[1] < 0 || at[1] > h) return;
            String name = p.label, far = "§f" + Math.round(distance) + "m";
            int nw = font.width(name), fw = font.width(far), x = (int) at[0], y = (int) at[1], half = Math.max(nw, fw) / 2 + 3;
            g.fill(x - half, y - 11, x + half, y + 10, 0x70000000);
            g.text(font, name, x - nw / 2, y - 9, 0xFF000000 | p.color & 0xFFFFFF, true);
            g.text(font, far, x - fw / 2, y + 1, 0xFFFFFFFF, true);
            return;
        }
        double grow = Math.max(1, Math.min(3, distance / 25)); // de loin, la boîte grossit pour rester visible
        double half = 0.6 * grow, top = (p.kind == Kind.BLOCK ? 1.1 : p.kind == Kind.PILLAR ? 4 : 2.1) * grow, cx = p.x + 0.5, cz = p.z + 0.5;
        double floor = p.kind == Kind.SPOT ? p.y - 1 : p.kind == Kind.PILLAR ? p.y - 2 : p.y; // la liste publique donne le bloc au-dessus du sol
        double[][] corner = new double[8][];
        boolean front = true;
        for (int i = 0; i < 8; i++) {
            corner[i] = new double[]{cx + ((i & 1) == 0 ? -half : half), floor + (i < 4 ? 0 : top), cz + ((i & 2) == 0 ? -half : half)};
            front &= view.depth(corner[i]) > Project.NEAR;
        }
        int rgb = p.color & 0xFFFFFF;
        double minX = Double.MAX_VALUE, maxX = -minX, maxY = -minX;
        if (front) {
            double[][] flat = new double[8][];
            double minY = Double.MAX_VALUE;
            for (int i = 0; i < 8; i++) {
                flat[i] = view.at(corner[i]);
                minX = Math.min(minX, flat[i][0]);
                maxX = Math.max(maxX, flat[i][0]);
                minY = Math.min(minY, flat[i][1]);
                maxY = Math.max(maxY, flat[i][1]);
            }
            if (maxX < 0 || minX > w || maxY < 0 || minY > h) return;
            for (int y = (int) Math.max(0, Math.floor(minY)); y < Math.min(h, Math.ceil(maxY)); y++) {
                double[] row = Project.row(flat, y + 0.5);
                if (row != null) g.fill((int) Math.round(Math.max(0, row[0])), y, (int) Math.round(Math.min(w, row[1])), y + 1, 0x50000000 | rgb);
            }
        }
        for (int pass = 0; pass < 2; pass++) for (int[] e : EDGES) {
            double[][] seg = Project.front(corner[e[0]], corner[e[1]], view.depth(corner[e[0]]), view.depth(corner[e[1]]));
            if (seg == null) continue;
            double[] line = Project.clip(view.at(seg[0]), view.at(seg[1]), w, h);
            if (line != null) line(g, line, pass == 0 ? 2 : 1, pass == 0 ? 0xA0000000 : 0xFF000000 | rgb);
        }
        if (!front) return; // tu es dedans : pas de texte
        String text = (p.kind == Kind.SPOT ? "" : p.label + " ") + "§f" + Math.round(distance) + "m";
        int tw = font.width(text), tx = (int) Math.round((minX + maxX) / 2) - tw / 2, ty = (int) Math.round(maxY) + 4;
        if (ty > h - 10) return;
        g.fill(tx - 2, ty - 1, tx + tw + 2, ty + 9, 0x70000000);
        g.text(font, text, tx, ty, 0xFF000000 | rgb, true);
    }

    /** Un trait entre deux points de l'écran. @param half demi-épaisseur, en demi-pixels de l'interface */
    private static void line(GuiGraphicsExtractor g, double[] l, int half, int argb) {
        double dx = l[2] - l[0], dy = l[3] - l[1];
        g.pose().pushMatrix();
        g.pose().translate((float) l[0], (float) l[1]);
        g.pose().rotate((float) Math.atan2(dy, dx));
        g.pose().scale(0.5f, 0.5f);
        g.fill(-half, -half, (int) Math.round(Math.hypot(dx, dy) * 2) + half, half, argb);
        g.pose().popMatrix();
    }

    private static Method vanilla;
    private static boolean searched;

    /** La caméra de cette image. */
    private static View view(Minecraft mc, int w, int h) {
        Object cam = Sight.cameraObject(mc);
        Vec3 pos = Sight.position(cam), eye = pos == null ? mc.player.getEyePosition() : pos;
        double yaw = angle(cam, "yRot", angle(mc.player, "getYRot", 0)), pitch = angle(cam, "xRot", angle(mc.player, "getXRot", 0));
        double fov = MobWatch.read(MobWatch.read(mc.options, "fov", true), "get", true) instanceof Number n ? n.doubleValue() : 70;
        // Minecraft a son propre calcul (barre de localisation) : il suit le sprint et le zoom
        Object renderer = MobWatch.read(mc, "gameRenderer", false);
        if (!searched && renderer != null) {
            searched = true;
            for (Object o : new Object[]{renderer, cam}) {
                if (o != null) for (Method m : o.getClass().getMethods()) {
                    if (m.getName().equals("projectPointToScreen") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == Vec3.class && m.getReturnType() == Vec3.class) vanilla = m;
                }
            }
        }
        Object on = vanilla == null ? null : vanilla.getDeclaringClass().isInstance(renderer) ? renderer : cam;
        return view(eye.x, eye.y, eye.z, yaw, pitch, fov, w, h, on);
    }

    /** @param on objet qui porte le calcul de Minecraft, ou null pour le nôtre */
    static View view(double ex, double ey, double ez, double yaw, double pitch, double fov, int w, int h, Object on) {
        return new View() {
            public double depth(double[] p) {
                return Project.depth(p[0] - ex, p[1] - ey, p[2] - ez, yaw, pitch);
            }

            public double[] side(double[] p) {
                return Project.side(p[0] - ex, p[1] - ey, p[2] - ez, yaw, pitch);
            }

            public double[] at(double[] p) {
                double[] o = null;
                if (on != null && vanilla != null) {
                    try {
                        if (vanilla.invoke(on, new Vec3(p[0], p[1], p[2])) instanceof Vec3 v && Double.isFinite(v.x) && Double.isFinite(v.y)) o = new double[]{v.x, v.y};
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        vanilla = null;
                    }
                }
                if (o == null) o = Project.point(p[0] - ex, p[1] - ey, p[2] - ez, yaw, pitch, fov, (double) w / Math.max(1, h));
                return o == null ? new double[]{-1e6, -1e6} : new double[]{(o[0] + 1) / 2 * w, (1 - o[1]) / 2 * h};
            }
        };
    }

    private static double angle(Object cam, String name, double or) {
        return cam != null && MobWatch.read(cam, name, true) instanceof Number n ? n.doubleValue() : or;
    }
}

package fr.rate;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Est-ce que tu vois au moins un bout de ce mob ? Le jeu ne teste que la tête ; ici on teste aussi le corps, les pieds
 * et les côtés. On voit à travers un bloc de feuilles (elles ont des trous), jamais à travers un mur.
 */
final class Sight {
    private Sight() {}

    private static final double RANGE = 64;

    static boolean sees(Minecraft mc, Entity body) {
        if (mc.level == null || mc.player == null) return false;
        if (!from(mc, mc.player.getEyePosition(), body)) return false;
        Vec3 cam = camera(mc);
        return cam == null || from(mc, cam, body);
    }

    /** Ce point est-il visible d'ici ? */
    static boolean point(Minecraft mc, Vec3 p) {
        return mc.level != null && mc.player != null && clear(mc, mc.player.getEyePosition(), p);
    }

    /** En F5, la caméra n'est plus à la place de tes yeux : il faut aussi que ce soit visible de là. null en vue normale. */
    private static Vec3 camera(Minecraft mc) {
        Object type = MobWatch.read(mc.options, "getCameraType", true);
        if (type == null || Boolean.TRUE.equals(MobWatch.read(type, "isFirstPerson", true))) return null;
        return position(cameraObject(mc));
    }

    static Vec3 position(Object c) {
        Object p = c == null ? null : MobWatch.read(c, "position", true);
        if (p == null && c != null) p = MobWatch.read(c, "getPosition", true);
        return p instanceof Vec3 v ? v : null;
    }

    static Object cameraObject(Minecraft mc) {
        Object r = MobWatch.read(mc, "gameRenderer", false);
        Object c = r == null ? null : MobWatch.read(r, "mainCamera", true);
        if (c == null && r != null) c = MobWatch.read(r, "getMainCamera", true);
        return c;
    }

    private static boolean from(Minecraft mc, Vec3 eye, Entity body) {
        double x = body.getX(), y = body.getY(), z = body.getZ(), w = body.getBbWidth() * 0.45, h = body.getBbHeight();
        double dx = x - eye.x, dz = z - eye.z, d = Math.hypot(dx, dz);
        if (dx * dx + dz * dz + (y - eye.y) * (y - eye.y) > RANGE * RANGE) return false;
        // direction de côté, vue par toi
        double sx = d < 0.01 ? w : -dz / d * w, sz = d < 0.01 ? 0 : dx / d * w;
        double[] heights = {0.85, 0.5, 0.1};
        for (double k : heights) if (clear(mc, eye, new Vec3(x, y + h * k, z))) return true;
        for (double k : heights) for (int side = -1; side <= 1; side += 2) {
            if (clear(mc, eye, new Vec3(x + sx * side, y + h * k, z + sz * side))) return true;
        }
        return false;
    }

    /** Rien entre les deux points, à part un seul bloc de feuilles au plus. */
    private static boolean clear(Minecraft mc, Vec3 from, Vec3 to) {
        BlockHitResult hit = clip(mc, from, to);
        if (hit.getType() == HitResult.Type.MISS) return true;
        BlockPos p = hit.getBlockPos();
        if (!mc.level.getBlockState(p).getBlock().getClass().getSimpleName().contains("LeavesBlock")) return false;
        double t = exit(from, to, p.getX(), p.getY(), p.getZ()) + 1e-4;
        if (t >= 1) return true;
        Vec3 out = new Vec3(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t, from.z + (to.z - from.z) * t);
        return clip(mc, out, to).getType() == HitResult.Type.MISS;
    }

    private static BlockHitResult clip(Minecraft mc, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
    }

    /** Où le rayon ressort du bloc (0 = départ, 1 = arrivée). */
    static double exit(Vec3 from, Vec3 to, int bx, int by, int bz) {
        return Math.min(exit(from.x, to.x, bx), Math.min(exit(from.y, to.y, by), exit(from.z, to.z, bz)));
    }

    private static double exit(double a, double b, int block) {
        double d = b - a;
        return Math.abs(d) < 1e-9 ? Double.MAX_VALUE : ((d > 0 ? block + 1 : block) - a) / d;
    }
}

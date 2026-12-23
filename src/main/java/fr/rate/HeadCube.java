package fr.rate;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Tête de joueur en vraie 3D (cube texturé, avec son calque extérieur) qui peut tourner dans tous les sens.
 * Projection à plat : chaque face est une grille de 8×8 pixels déformée par une transformation affine.
 */
final class HeadCube {
    /** Une face : coin haut-gauche, axe des colonnes (u), axe des lignes (v), en unités du cube (de -1 à 1). */
    private record Face(double[] o, double[] u, double[] v) {}

    /** Même ordre que {@link HeadFaces.Cube} : devant, droite, derrière, gauche, dessus, dessous. */
    private static final Face[] FACES = {
            new Face(new double[]{-1, 1, 1}, new double[]{2, 0, 0}, new double[]{0, -2, 0}),
            new Face(new double[]{1, 1, 1}, new double[]{0, 0, -2}, new double[]{0, -2, 0}),
            new Face(new double[]{1, 1, -1}, new double[]{-2, 0, 0}, new double[]{0, -2, 0}),
            new Face(new double[]{-1, 1, -1}, new double[]{0, 0, 2}, new double[]{0, -2, 0}),
            new Face(new double[]{-1, 1, -1}, new double[]{2, 0, 0}, new double[]{0, 0, 2}),
            new Face(new double[]{-1, -1, 1}, new double[]{2, 0, 0}, new double[]{0, 0, -2})};

    private HeadCube() {}

    /**
     * Cube centré sur (0, 0).
     * @param half demi-arête en pixels ; yaw et pitch en radians
     */
    static void draw(GuiGraphicsExtractor g, HeadFaces.Cube c, float half, double yaw, double pitch) {
        solid = c.base();
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        layer(g, c.hat(), half * 1.125f, cy, sy, cp, sp, false); // intérieur du calque, vu à travers ses trous
        layer(g, c.base(), half, cy, sy, cp, sp, true);
        layer(g, c.hat(), half * 1.125f, cy, sy, cp, sp, true);
    }

    /** Calque plein en cours de dessin (le calque extérieur, lui, a des trous). */
    private static int[][] solid;

    private static int average(int[] px) {
        long r = 0, g = 0, b = 0;
        for (int c : px) {
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
        }
        return 0xFF000000 | (int) (r / px.length) << 16 | (int) (g / px.length) << 8 | (int) (b / px.length);
    }

    private static void layer(GuiGraphicsExtractor g, int[][] px, float half, double cy, double sy, double cp, double sp, boolean front) {
        for (int f = 0; f < 6; f++) {
            if (px[f] == null) continue;
            double[] o = turn(FACES[f].o(), cy, sy, cp, sp), u = turn(FACES[f].u(), cy, sy, cp, sp), v = turn(FACES[f].v(), cy, sy, cp, sp);
            double nx = v[1] * u[2] - v[2] * u[1], ny = v[2] * u[0] - v[0] * u[2], nz = v[0] * u[1] - v[1] * u[0]; // vers l'extérieur, longueur 4
            boolean facing = nz > 0.02;
            if (facing != front || Math.abs(nz) <= 0.02) continue;
            // lumière venant d'en haut à gauche, devant
            double light = 0.62 + 0.42 * Math.max(0, (-0.35 * nx + 0.75 * ny + 0.56 * nz) / 4);
            if (!front) light *= 0.6;
            float k = half / 8;
            float ux = (float) u[0] * k, uy = (float) -u[1] * k, vx = (float) v[0] * k, vy = (float) -v[1] * k;
            float ox = (float) o[0] * half, oy = (float) -o[1] * half;
            boolean mirror = ux * vy - uy * vx < 0; // Minecraft n'affiche pas une surface retournée
            if (mirror) {
                ox += ux * 8;
                oy += uy * 8;
                ux = -ux;
                uy = -uy;
            }
            g.pose().pushMatrix();
            g.pose().mul(new org.joml.Matrix3x2f(ux, uy, vx, vy, ox, oy));
            if (px == solid) g.fill(0, 0, 8, 8, shade(average(px[f]), light)); // sous les pixels : pas de fente entre eux quand la face est inclinée
            for (int i = 0; i < 64; i++) {
                int color = px[f][i];
                if (color >>> 24 < 16) continue;
                int a = mirror ? 7 - i % 8 : i % 8, b = i / 8;
                g.fill(a, b, a + 1, b + 1, shade(color, light));
            }
            g.pose().popMatrix();
        }
    }

    /** Rotation autour de l'axe vertical, puis bascule vers l'avant (on voit le dessus). x à droite, y en haut, z vers nous. */
    private static double[] turn(double[] p, double cy, double sy, double cp, double sp) {
        double x = p[0] * cy + p[2] * sy, z = -p[0] * sy + p[2] * cy;
        return new double[]{x, p[1] * cp - z * sp, p[1] * sp + z * cp};
    }

    private static int shade(int c, double f) {
        int r = (int) Math.min(255, (c >> 16 & 255) * f), g = (int) Math.min(255, (c >> 8 & 255) * f), b = (int) Math.min(255, (c & 255) * f);
        return c & 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** En attendant la vraie texture : une fiole de la couleur de la dye. */
    static HeadFaces.Cube plain(int color) {
        int[] side = new int[64], top = new int[64], bottom = new int[64];
        for (int i = 0; i < 64; i++) {
            int x = i % 8, y = i / 8;
            boolean edge = x == 0 || x == 7 || y == 0 || y == 7;
            side[i] = 0xFF000000 | (edge ? shade(color, 0.55) : y < 2 ? 0xDDE8F0 : x == 1 || x == 2 && y < 4 ? shade(color, 1.25) : color) & 0xFFFFFF;
            top[i] = 0xFF000000 | (edge ? 0x9FB0BC : x > 1 && x < 6 && y > 1 && y < 6 ? 0x8A5A2B : 0xDDE8F0);
            bottom[i] = 0xFF000000 | shade(color, 0.6) & 0xFFFFFF;
        }
        return new HeadFaces.Cube(new int[][]{side, side, side, side, top, bottom}, new int[6][]);
    }
}

package fr.rate.core;

/** Où dessiner un point du monde sur l'écran, quand Minecraft ne donne pas le calcul lui-même. */
public final class Project {
    private Project() {}

    /**
     * @param dx,dy,dz point, par rapport à la caméra
     * @param yaw,pitch direction de la caméra en degrés (yaw 0 = sud, pitch positif = vers le bas)
     * @param fov champ de vision vertical, en degrés
     * @return {x, y} de -1 à 1 (gauche-droite, bas-haut), ou null s'il est derrière
     */
    public static double[] point(double dx, double dy, double dz, double yaw, double pitch, double fov, double aspect) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        double fx = -Math.sin(a) * Math.cos(b), fy = -Math.sin(b), fz = Math.cos(a) * Math.cos(b);
        double rx = -Math.cos(a), rz = -Math.sin(a); // droite de la caméra
        double ux = -Math.sin(a) * Math.sin(b), uy = Math.cos(b), uz = Math.cos(a) * Math.sin(b); // haut
        double depth = dx * fx + dy * fy + dz * fz;
        if (depth < 0.05) return null;
        double t = Math.tan(Math.toRadians(fov) / 2);
        return new double[]{(dx * rx + dz * rz) / (depth * t * aspect), (dx * ux + dy * uy + dz * uz) / (depth * t)};
    }

    /** En dessous, un point est trop près de la caméra (ou derrière) pour être dessiné. */
    public static final double NEAR = 0.1;

    /** Distance d'un point devant la caméra, négative derrière. */
    public static double depth(double dx, double dy, double dz, double yaw, double pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        return -dx * Math.sin(a) * Math.cos(b) - dy * Math.sin(b) + dz * Math.cos(a) * Math.cos(b);
    }

    /** Direction d'un point sur l'écran (droite, bas), même s'il est derrière la caméra : de quel côté tourner la tête. */
    public static double[] side(double dx, double dy, double dz, double yaw, double pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        double r = -dx * Math.cos(a) - dz * Math.sin(a);
        double u = -dx * Math.sin(a) * Math.sin(b) + dy * Math.cos(b) + dz * Math.cos(a) * Math.sin(b);
        double n = Math.hypot(r, u);
        return n < 1e-6 ? new double[]{0, 1} : new double[]{r / n, -u / n};
    }

    /** Partie d'un segment qui est devant la caméra, ou null. @param da,db profondeur de chaque bout */
    public static double[][] front(double[] a, double[] b, double da, double db) {
        if (da < NEAR && db < NEAR) return null;
        if (da >= NEAR && db >= NEAR) return new double[][]{a, b};
        double t = (NEAR * 1.01 - da) / (db - da);
        double[] cut = {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
        return da < NEAR ? new double[][]{cut, b} : new double[][]{a, cut};
    }

    /** Partie d'un trait qui est dans l'écran : {x1, y1, x2, y2}, ou null. */
    public static double[] clip(double[] a, double[] b, double w, double h) {
        double t0 = 0, t1 = 1, dx = b[0] - a[0], dy = b[1] - a[1];
        double[] p = {-dx, dx, -dy, dy}, q = {a[0], w - a[0], a[1], h - a[1]};
        for (int i = 0; i < 4; i++) {
            if (Math.abs(p[i]) < 1e-9) {
                if (q[i] < 0) return null;
            } else if (p[i] < 0) {
                t0 = Math.max(t0, q[i] / p[i]);
            } else {
                t1 = Math.min(t1, q[i] / p[i]);
            }
        }
        return t0 > t1 ? null : new double[]{a[0] + dx * t0, a[1] + dy * t0, a[0] + dx * t1, a[1] + dy * t1};
    }

    /** Largeur de la forme convexe couverte par ces points à la hauteur y : {gauche, droite}, ou null. */
    public static double[] row(double[][] pts, double y) {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (int i = 0; i < pts.length; i++) for (int j = i + 1; j < pts.length; j++) {
            double[] a = pts[i], b = pts[j];
            if (a[1] < y == b[1] < y) continue;
            double x = a[0] + (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]);
            lo = Math.min(lo, x);
            hi = Math.max(hi, x);
        }
        return lo > hi ? null : new double[]{lo, hi};
    }
}

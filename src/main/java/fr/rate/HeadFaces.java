package fr.rate;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Visage 8×8 des têtes SkyBlock (dyes, runes…), lu directement dans l'image du skin sur textures.minecraft.net,
 * puis dessiné pixel par pixel. Ne dépend d'aucune API de rendu de têtes de Minecraft : marche même si
 * la tête 3D ne peut pas être construite. Les images sont gardées dans config/rate/heads.
 */
final class HeadFaces {
    /** Les trois faces visibles d'une tête en vue d'inventaire, 8×8 couleurs ARGB chacune. */
    record Head(int[] top, int[] front, int[] side) {}

    /** Les six faces (devant, droite, derrière, gauche, dessus, dessous) et leur calque extérieur (transparent, ou null). */
    record Cube(int[][] base, int[][] hat) {}

    private static final Map<String, Cube> CUBES = new ConcurrentHashMap<>();

    /** Tête complète pour la dessiner en 3D, ou null tant que l'image n'est pas prête. */
    static Cube cube(String textures) {
        if (textures == null || face(textures) == null) return null;
        return CUBES.get(url(textures)[1]);
    }

    private static final Map<String, Head> FACES = new ConcurrentHashMap<>();
    private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
    private static final Pattern URL = Pattern.compile("\"url\"\\s*:\\s*\"(https?://textures\\.minecraft\\.net/texture/([0-9a-fA-F]+))\"");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    static volatile String lastError;

    private HeadFaces() {}

    /** Faces de la tête (avec le calque du chapeau), ou null tant que l'image n'est pas prête. */
    static Head face(String textures) {
        if (textures == null) return null;
        String[] url = url(textures);
        if (url == null) return null;
        Head f = FACES.get(url[1]);
        if (f != null) return f;
        if (PENDING.add(url[1])) {
            Thread t = new Thread(() -> load(url[0], url[1]), "Rate-head");
            t.setDaemon(true);
            t.start();
        }
        return null;
    }

    /** {url, hash} depuis la valeur base64 "textures" (ou un hash seul). */
    private static String[] url(String textures) {
        if (textures.matches("[0-9a-fA-F]{32,}")) return new String[]{"https://textures.minecraft.net/texture/" + textures, textures};
        try {
            String json = new String(java.util.Base64.getDecoder().decode(textures), StandardCharsets.UTF_8);
            Matcher m = URL.matcher(json);
            if (m.find()) return new String[]{m.group(1).replace("http://", "https://"), m.group(2)};
        } catch (IllegalArgumentException ignored) {
            // pas du base64
        }
        return null;
    }

    private static void load(String url, String hash) {
        try {
            Path file = RateMod.dir.resolve("heads").resolve(hash + ".png");
            byte[] png;
            if (Files.exists(file)) {
                png = Files.readAllBytes(file);
            } else {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).GET().build();
                HttpResponse<byte[]> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() != 200) throw new IllegalStateException("HTTP " + resp.statusCode());
                png = resp.body();
                Files.createDirectories(file.getParent());
                Files.write(file, png);
            }
            CUBES.put(hash, faces(png)); // avant FACES : cube() attend FACES
            FACES.put(hash, extract(png));
        } catch (Throwable t) {
            lastError = t.toString();
            PENDING.remove(hash); // on réessaiera plus tard
        }
    }

    /** Dessus (8,0), visage (8,8) et côté gauche du perso (16,8), recouverts du chapeau (+32 en x). */
    private static Head extract(byte[] png) throws Exception {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(png));
        if (img == null) throw new IllegalStateException("image illisible");
        return new Head(region(img, 8, 0), region(img, 8, 8), region(img, 16, 8));
    }

    private static final int[][] SPOTS = {{8, 8}, {16, 8}, {24, 8}, {0, 8}, {8, 0}, {16, 0}};

    static Cube faces(byte[] png) throws Exception {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(png));
        if (img == null) throw new IllegalStateException("image illisible");
        int[][] base = new int[6][64], hat = new int[6][64];
        for (int f = 0; f < 6; f++) {
            for (int i = 0; i < 64; i++) {
                int x = SPOTS[f][0] + i % 8, y = SPOTS[f][1] + i / 8;
                base[f][i] = img.getRGB(x, y) | 0xFF000000;
                hat[f][i] = img.getWidth() >= 64 ? img.getRGB(x + 32, y) : 0;
            }
        }
        return new Cube(base, hat);
    }

    private static int[] region(java.awt.image.BufferedImage img, int ox, int oy) {
        int[] out = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int c = img.getRGB(ox + x, oy + y) | 0xFF000000;
                if (img.getWidth() >= 64) {
                    int hat = img.getRGB(ox + 32 + x, oy + y);
                    int a = hat >>> 24;
                    if (a > 0) c = blend(c, hat, a / 255f);
                }
                out[y * 8 + x] = c;
            }
        }
        return out;
    }

    private static int blend(int base, int over, float a) {
        int r = (int) (((base >> 16) & 0xFF) * (1 - a) + ((over >> 16) & 0xFF) * a);
        int g = (int) (((base >> 8) & 0xFF) * (1 - a) + ((over >> 8) & 0xFF) * a);
        int b = (int) ((base & 0xFF) * (1 - a) + (over & 0xFF) * a);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static final float C = 0.866f, H = 0.5f; // cos 30°, sin 30°

    /**
     * Tête en 3D, vue comme dans l'inventaire : un cube isométrique de 16×16 px.
     * Chaque face est une grille 8×8 déformée par une transformation affine (dessus, visage, côté),
     * avec l'éclairage de Minecraft (dessus 100 %, visage 80 %, côté 60 %).
     */
    static void draw(net.minecraft.client.gui.GuiGraphicsExtractor g, Head head, int x, int y) {
        float ox = x + 1.07f, oy = y + 4f; // coin avant-gauche du dessus
        // visage : u → bas-droite, v → bas
        face(g, head.front(), 0.80f, C, H, 0, 1, ox, oy, false, false);
        // côté : u → haut-droite (vers l'arrière), v → bas ; part du coin avant-droit
        face(g, head.side(), 0.60f, C, -H, 0, 1, ox + 8 * C, oy + 8 * H, false, false);
        // dessus : axes échangés (w → haut-droite vers l'arrière, puis u → bas-droite le long du visage) pour que
        // la face reste « à l'endroit » : Minecraft n'affiche pas les surfaces retournées. La ligne 7 touche le visage.
        face(g, head.top(), 1.00f, C, -H, C, H, ox, oy, true, true);
    }

    private static void face(net.minecraft.client.gui.GuiGraphicsExtractor g, int[] px, float light,
                             float ux, float uy, float vx, float vy, float ox, float oy, boolean flipV, boolean swap) {
        g.pose().pushMatrix();
        g.pose().mul(new org.joml.Matrix3x2f(ux, uy, vx, vy, ox, oy));
        for (int i = 0; i < 64; i++) {
            int u = i % 8, v = i / 8;
            int row = flipV ? 7 - v : v;
            int a = swap ? row : u, b = swap ? u : row;
            g.fill(a, b, a + 1, b + 1, shade(px[i], light));
        }
        g.pose().popMatrix();
    }

    private static int shade(int c, float f) {
        int r = (int) (((c >> 16) & 0xFF) * f), gr = (int) (((c >> 8) & 0xFF) * f), b = (int) ((c & 0xFF) * f);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }
}

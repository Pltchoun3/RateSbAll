package fr.rate;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Logos GitHub et Discord des boutons de liens, lus une fois dans le jar puis dessinés par bandes de même couleur. */
enum Logo {
    GITHUB("github"), DISCORD("discord");

    private record Run(int x, int y, int w, int color) {}

    private final String file;
    private final List<List<Run>> runs = new ArrayList<>(List.of(List.of(), List.of()));
    private final boolean[] read = new boolean[2];

    Logo(String file) {
        this.file = file;
    }

    /** @param size côté en pixels d'interface */
    void draw(GuiGraphicsExtractor g, int x, int y, int size) {
        int i = size > 16 ? 1 : 0, res = i == 1 ? 48 : 24;
        if (!read[i]) {
            read[i] = true;
            runs.set(i, load(res));
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(size / (float) res, size / (float) res);
        for (Run r : runs.get(i)) g.fill(r.x(), r.y(), r.x() + r.w(), r.y() + 1, r.color());
        g.pose().popMatrix();
    }

    private List<Run> load(int res) {
        List<Run> out = new ArrayList<>();
        try (var in = Logo.class.getResourceAsStream("/assets/rate/logos/" + file + "_" + res + ".png")) {
            BufferedImage img = in == null ? null : javax.imageio.ImageIO.read(in);
            if (img == null) return out;
            for (int y = 0; y < img.getHeight(); y++) {
                for (int x = 0; x < img.getWidth(); ) {
                    int c = shade(img.getRGB(x, y)), from = x;
                    while (x < img.getWidth() && shade(img.getRGB(x, y)) == c) x++;
                    if (c >>> 24 != 0) out.add(new Run(from, y, x - from, c));
                }
            }
        } catch (Exception e) {
            System.err.println("[Rate] Logo illisible : " + e);
        }
        return out;
    }

    /** Transparence arrondie à 8 niveaux : beaucoup moins de bandes, sans différence visible. */
    private static int shade(int argb) {
        int a = Math.round((argb >>> 24) / 255f * 8) * 255 / 8;
        return a << 24 | argb & 0xFFFFFF;
    }
}

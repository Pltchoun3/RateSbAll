package fr.rate;

import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * Overlay en jeu, en 3 parties indépendantes (Général | Mobs | Loot) : chacune peut être affichée ou non,
 * déplacée et redimensionnée seule. 4 styles : cartes, texte seul, compact, liste (façon SkyHanni / Feesh).
 */
public final class RateHud {
    static final int PAD = 4;
    static final int BLOCK_GAP = 6;

    /** Un morceau de texte placé dans la boîte (coordonnées avant mise à l'échelle). */
    /** @param keys clé de chaque ligne ("part" pour le titre), null si elle ne se masque pas ; {@code activity} = à qui sont ces lignes */
    record Piece(int dx, int dy, List<String> lines, List<String> keys, RateConfig.Activity activity) {}

    /** Colonnes d'une session et l'activité à laquelle elles appartiennent. */
    record Block(RateConfig.Activity activity, List<Stats.Column> columns) {}

    /** Mise en page complète : morceaux + taille de la boîte (avant mise à l'échelle). */
    record Layout(List<Piece> pieces, int w, int h) {
        boolean isEmpty() {
            return pieces.isEmpty();
        }
    }

    private RateHud() {}

    /** Une activité suivie est en cours (session Diana, slayer ou pêche ouverte). */
    static boolean active() {
        return !RateMod.tracker.openSessions().isEmpty();
    }

    public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!RateMod.config.hudEnabled || !active() || mc.gui.hud.isHidden() || mc.gui.screen() instanceof RateScreen
                || mc.gui.screen() instanceof HudEditorScreen || tabHeld(mc)
                || mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) return;
        drawParts(g, false, false, false);
    }

    /** Une partie du HUD prête à dessiner : sa mise en page, sa position et sa taille à l'écran. */
    record Placed(String key, Layout layout, int x, int y, float scale) {
        int w() {
            return Math.round(layout.w() * scale);
        }

        int h() {
            return Math.round(layout.h() * scale);
        }
    }

    /**
     * Les 3 parties (général, mobs, loot), chacune à sa place. Une partie sans position est placée
     * automatiquement à droite de la précédente.
     */
    static List<Placed> placed(boolean preview, boolean scrolled) {
        RateConfig cfg = RateMod.config;
        Stats.listStyle = "LIST".equals(cfg.hudStyle);
        List<Block> blocks = blocks(preview, scrolled);
        List<Placed> out = new ArrayList<>();
        int autoX = cfg.hudPart("general").x >= 0 ? cfg.hudPart("general").x : cfg.hudX;
        int autoY = cfg.hudPart("general").y >= 0 ? cfg.hudPart("general").y : cfg.hudY;
        for (String key : RateConfig.HUD_PARTS) {
            RateConfig.HudPart part = cfg.hudPart(key);
            if (!part.enabled) continue;
            Layout l = partLayout(blocks, key);
            if (l.isEmpty()) continue;
            float scale = part.scale * ("COMPACT".equals(cfg.hudStyle) ? 0.85f : 1f);
            int x = part.x >= 0 ? part.x : autoX, y = part.y >= 0 ? part.y : autoY;
            Placed pl = new Placed(key, l, x, y, scale);
            out.add(pl);
            autoX = x + pl.w() + 4;
            autoY = y;
        }
        return out;
    }

    static void drawParts(GuiGraphicsExtractor g, boolean preview, boolean scrolled, boolean forceBackground) {
        List<Placed> parts = placed(preview, scrolled);
        lastPlaced = parts;
        for (Placed p : parts) draw(g, p.layout(), p.x(), p.y(), p.scale(), forceBackground);
    }

    /** Dernières parties dessinées (pour la molette dans l'inventaire). */
    static List<Placed> lastPlaced = List.of();

    /** Mise en page d'une partie : la colonne de ce type de chaque session en cours, l'une sous l'autre. */
    static Layout partLayout(List<Block> blocks, String key) {
        Font font = Minecraft.getInstance().font;
        boolean compact = "COMPACT".equals(RateMod.config.hudStyle);
        int lineH = font.lineHeight + (compact ? 0 : 1);
        int limit = compact ? ("loot".equals(key) ? 7 : 6) : 10_000;
        List<Piece> pieces = new ArrayList<>();
        int y = PAD, maxW = 0;
        for (Block block : blocks) {
            for (Stats.Column c : block.columns()) {
                if (!c.kind().equals(key)) continue;
                List<String> lines = with(c.title(), c.lines()), keys = with("part", c.keys());
                if (lines.size() > limit + 1) lines = new ArrayList<>(lines.subList(0, limit + 1));
                pieces.add(new Piece(PAD, y, lines, keys, block.activity()));
                maxW = Math.max(maxW, textWidth(font, lines) + PAD * 2);
                y += lines.size() * lineH + BLOCK_GAP;
            }
        }
        if (pieces.isEmpty()) return new Layout(pieces, 0, 0);
        return new Layout(pieces, maxW, y - BLOCK_GAP + PAD - 1);
    }

    /** Un coffre ou un menu est ouvert (tout sauf ton propre inventaire) : aucun HUD de Rate, sauf le panneau du minion. */
    static boolean inChest(Minecraft mc) {
        Object s = mc.gui.screen();
        return s instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && !s.getClass().getSimpleName().equals("InventoryScreen");
    }

    /** Tab enfoncé : on laisse toute la place à la liste des joueurs. */
    static boolean tabHeld(Minecraft mc) {
        return mc.options != null && mc.options.keyPlayerList.isDown();
    }

    /** Colonnes de chaque session en cours ; avec preview=true, une session d'exemple si rien n'est en cours. */
    /** Défilement des listes de loot (molette, dans l'inventaire). */
    static int lootScroll, treasureScroll;

    /** Activité montrée dans l'éditeur (null = la session en cours, ou un exemple). */
    static String previewActivity;

    static List<Block> blocks(boolean preview, boolean scrolled) {
        int lo = scrolled ? lootScroll : 0, tr = scrolled ? treasureScroll : 0;
        RateConfig cfg = RateMod.config;
        List<Block> blocks = new ArrayList<>();
        if (preview && previewActivity != null && cfg.activity(previewActivity) != null) {
            RateConfig.Activity a = cfg.activity(previewActivity);
            blocks.add(new Block(a, columns(a, previewData(a), cfg, "· aperçu", 0, 0)));
            return blocks;
        }
        long eventStart = eventStart();
        for (Session s : RateMod.tracker.openSessions()) {
            RateConfig.Activity a = cfg.activity(s.activity);
            if (a == null) continue;
            Session data = Stats.scoped(RateMod.history.of(s.activity), s, cfg.hudScope, eventStart);
            blocks.add(new Block(a, columns(a, data, cfg, "SESSION".equals(cfg.hudScope) ? "" : "· " + Stats.scopeLabel(cfg.hudScope), lo, tr)));
        }
        // Rien en cours (pas de Diana, slayer ni pêche) : le HUD ne s'affiche pas, quelle que soit la portée.
        if (blocks.isEmpty() && preview && !cfg.activities.isEmpty()) {
            RateConfig.Activity a = cfg.activities.get(0);
            blocks.add(new Block(a, columns(a, previewData(a), cfg, "· aperçu", 0, 0)));
        }
        return blocks;
    }

    /** Pour l'éditeur : ton historique de cette activité, sinon un exemple. */
    private static Session previewData(RateConfig.Activity a) {
        Session t = Stats.total(RateMod.history.of(a.id), a.id);
        return t.drops.size() >= 3 ? t : Stats.sample(a);
    }

    /** Hauteur d'une ligne du HUD (avant mise à l'échelle). */
    static int lineHeight() {
        return Minecraft.getInstance().font.lineHeight + ("COMPACT".equals(RateMod.config.hudStyle) ? 0 : 1);
    }

    /** Toutes les colonnes (général, mobs, loot) : c'est la partie du HUD qui décide de les afficher ou non. */
    private static List<Stats.Column> columns(RateConfig.Activity a, Session data, RateConfig cfg, String label, int lo, int tr) {
        return Stats.hudColumns(a, data, RateMod.prices, true, true, cfg.hudShowProfit, cfg.hudMaxItems, cfg.hudLootSort, label, lo, tr);
    }

    /** Début de l'événement en cours = début du mandat du maire actuel (sinon les dernières 124 h). */
    static long eventStart() {
        fr.rate.core.Mayors.Term t = RateMod.mayors != null ? RateMod.mayors.current() : null;
        if (t != null && t.year > 0) return fr.rate.core.Mayors.termStart(t.year);
        return System.currentTimeMillis() - 446_400_000L;
    }

    private static List<String> with(String first, List<String> rest) {
        List<String> l = new ArrayList<>();
        l.add(first);
        l.addAll(rest);
        return l;
    }

    private static int textWidth(Font font, List<String> lines) {
        int w = 0;
        for (String l : lines) w = Math.max(w, font.width(l));
        return w;
    }

    /** (x, y) = coin haut-gauche de la boîte à l'écran. */
    static void draw(GuiGraphicsExtractor g, Layout layout, int x, int y, float scale, boolean forceBackground) {
        RateConfig cfg = RateMod.config;
        String style = cfg.hudStyle == null ? "CARDS" : cfg.hudStyle;
        Font font = Minecraft.getInstance().font;
        int lineH = font.lineHeight + ("COMPACT".equals(style) ? 0 : 1);

        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        switch (style) {
            case "TEXT" -> {
                if (forceBackground) g.fill(0, 0, layout.w(), layout.h(), 0x40121620);
            }
            case "LIST" -> g.fill(0, 0, layout.w(), layout.h(), 0x78000000);
            case "COMPACT" -> fr.rate.ui.Ui.round(g, 0, 0, layout.w(), layout.h(), cfg.hudBackground || forceBackground ? 0xB0121620 : 0x50121620);
            default -> {
                if (cfg.hudBackground || forceBackground) {
                    fr.rate.ui.Ui.round(g, 0, 0, layout.w(), layout.h(), cfg.hudBackground ? 0xC8121620 : 0x50121620);
                    fr.rate.ui.Ui.outline(g, 0, 0, layout.w(), layout.h(), cfg.hudBackground ? 0xFF2A3142 : 0x602A3142);
                }
            }
        }
        if ("CARDS".equals(style)) { // filet doré sous les titres
            for (Piece p : layout.pieces()) {
                int tw = 0;
                for (String l : p.lines()) tw = Math.max(tw, font.width(l));
                g.fill(p.dx(), p.dy() + lineH - 1, p.dx() + tw, p.dy() + lineH, 0x60FFB020);
            }
        }
        for (Piece p : layout.pieces()) {
            for (int i = 0; i < p.lines().size(); i++) {
                g.text(font, p.lines().get(i), p.dx(), p.dy() + i * lineH, 0xFFFFFFFF, true);
            }
        }
        g.pose().popMatrix();
    }
}

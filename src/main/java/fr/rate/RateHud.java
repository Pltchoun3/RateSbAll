package fr.rate;

import fr.rate.core.Lang;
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
    /** @param cols bord droit de chaque colonne après la première, compté depuis dx ; {@code width} : la ligne la plus longue */
    record Piece(int dx, int dy, List<String> lines, List<String> keys, RateConfig.Activity activity, int[] cols, int width) {}

    private static final int COL_GAP = 6;

    /** Largeur d'un texte ; le gras compte pour 1 px de plus par lettre, même si un mod de police l'oublie. */
    static int textWidth(Font font, String s) {
        int bold = 0, chars = 0;
        boolean b = false;
        StringBuilder plain = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§' && i + 1 < s.length()) {
                char k = s.charAt(++i);
                if (k == 'l') b = true;
                else if ("0123456789abcdefr".indexOf(k) >= 0) b = false;
                continue;
            }
            plain.append(c);
            chars++;
            if (b) bold++;
        }
        return bold == 0 ? font.width(s) : Math.max(font.width(s), font.width(plain.toString()) + bold);
    }

    static Piece piece(Font font, int dx, int dy, List<String> lines, List<String> keys, RateConfig.Activity activity) {
        int[] max = new int[8];
        int n = 0, free = 0;
        for (String l : lines) {
            int right = l.indexOf(Stats.RIGHT);
            if (right >= 0) {
                free = Math.max(free, textWidth(font, l.substring(0, right)) + 8 + textWidth(font, l.substring(right + 1)));
                continue;
            }
            String[] c = l.split(String.valueOf(Stats.COL), -1);
            if (c.length == 1) { // titre ou texte seul : n'élargit pas les colonnes
                free = Math.max(free, textWidth(font, l));
                continue;
            }
            n = Math.max(n, c.length - 1);
            for (int i = 0; i < c.length; i++) max[i] = Math.max(max[i], textWidth(font, c[i]));
        }
        int[] cols = new int[n];
        int x = max[0];
        for (int i = 0; i < n; i++) {
            if (max[i + 1] > 0) x += COL_GAP + max[i + 1];
            cols[i] = x;
        }
        return new Piece(dx, dy, lines, keys, activity, cols, Math.max(free, n == 0 ? 0 : x));
    }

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
        return !shown().isEmpty();
    }

    public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!RateMod.config.hudEnabled || !active() || mc.gui.hud.isHidden() || mc.gui.screen() instanceof RateScreen
                || mc.gui.screen() instanceof HudEditorScreen || tabHeld(mc)
                || inStorage(mc) || ownInventory(mc)) return; // dans ton inventaire, c'est InventoryHud qui le dessine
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
        syncZone(preview);
        Stats.listStyle = "LIST".equals(cfg.hudStyle);
        List<Block> blocks = blocks(preview, scrolled, null);
        boolean live = sessionScope() && active() && !(preview && previewActivity != null);
        List<Placed> out = new ArrayList<>();
        int autoX = cfg.hudPart("general").x >= 0 ? cfg.hudPart("general").x : cfg.hudX;
        int autoY = cfg.hudPart("general").y >= 0 ? cfg.hudPart("general").y : cfg.hudY;
        for (String key : RateConfig.HUD_PARTS) {
            RateConfig.HudPart part = cfg.hudPart(key);
            if (!part.enabled) continue;
            Layout l = partLayout(live && VIEW.active(key) ? blocks(preview, scrolled, key) : blocks, key);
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
                if (lines.size() > limit + 1) {
                    int last = lines.size() - 1;
                    boolean profit = "g:profit".equals(keys.get(last)); // tout en bas : il ne doit pas être coupé
                    lines = new ArrayList<>(lines.subList(0, limit + (profit ? 0 : 1)));
                    keys = new ArrayList<>(keys.subList(0, lines.size()));
                    if (profit) {
                        lines.add(c.lines().get(last - 1));
                        keys.add("g:profit");
                    }
                }
                Piece piece = piece(font, PAD, y, lines, keys, block.activity());
                pieces.add(piece);
                maxW = Math.max(maxW, piece.width() + PAD * 2);
                y += lines.size() * lineH + BLOCK_GAP;
            }
        }
        if (pieces.isEmpty()) return new Layout(pieces, 0, 0);
        return new Layout(pieces, maxW, y - BLOCK_GAP + PAD - 1);
    }

    /** Coffre, enderchest, sac à dos ou minion ouvert : aucun HUD de Rate, sauf le panneau du minion. */
    static boolean inStorage(Minecraft mc) {
        return inChest(mc) && mc.gui.screen().getTitle() != null && fr.rate.core.Menus.isStorage(mc.gui.screen().getTitle().getString());
    }

    private static boolean ownInventory(Minecraft mc) {
        return isInventory(mc.gui.screen());
    }

    /** Un coffre ou un menu est ouvert (tout sauf ton propre inventaire). */
    static boolean inChest(Minecraft mc) {
        Object s = mc.gui.screen();
        return s instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && !isInventory(s);
    }

    /** Ton propre inventaire, y compris celui d'un autre mod qui le remplace (SkyblockInventoryScreen de Skyblocker). */
    static boolean isInventory(Object screen) {
        return screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen;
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

    /** Pause et remise à zéro de chaque colonne. */
    static final fr.rate.core.PartView VIEW = new fr.rate.core.PartView();

    /**
     * Session affichée : une seule, celle de ce que tu fais en ce moment. L'autre n'est pas perdue : elle reprend si tu y
     * retournes tout de suite, sinon elle se ferme toute seule.
     */
    static List<Session> shown() {
        // dans un mineshaft (et juste après un corpse), les corpses
        long now = System.currentTimeMillis();
        Session best = null;
        for (Session s : RateMod.tracker.openSessions()) {
            if (corpses(s)) {
                if (now - s.lastEvent < 15_000) return List.of(s);
            } else if (best == null || s.lastEvent > best.lastEvent) {
                best = s;
            }
        }
        return best == null ? List.of() : List.of(best);
    }

    /** Prend les places enregistrées pour le lieu affiché ; sans session en cours, celles du dernier lieu restent. */
    static void syncZone(boolean preview) {
        RateConfig.Activity a = null;
        if (preview && previewActivity != null) a = RateMod.config.activity(previewActivity);
        else for (Session s : shown()) a = RateMod.config.activity(s.activity);
        if (a != null) RateMod.config.useHudZone(a);
    }

    private static boolean corpses(Session s) {
        return fr.rate.core.Mining.CORPSE.equals(s.activity);
    }

    /** Type de HUD d'une activité (son fond se règle à part) : diana, slayer, fishing ou mining. */
    static String type(RateConfig.Activity a) {
        return a.group == null || a.group.isEmpty() ? a.id : a.group;
    }

    /** Les boutons pause et reset ne valent que pour la session en cours. */
    static boolean sessionScope() {
        return "SESSION".equals(RateMod.config.hudScope);
    }

    /** @param part colonne à préparer : elle peut avoir été mise en pause ou remise à zéro ; null = toutes, telles quelles */
    static List<Block> blocks(boolean preview, boolean scrolled, String part) {
        int lo = scrolled ? lootScroll : 0, tr = scrolled ? treasureScroll : 0;
        RateConfig cfg = RateMod.config;
        List<Block> blocks = new ArrayList<>();
        if (preview && previewActivity != null && cfg.activity(previewActivity) != null) {
            RateConfig.Activity a = cfg.activity(previewActivity);
            blocks.add(new Block(a, columns(a, previewData(a), cfg, Lang.t("· aperçu"), 0, 0)));
            return blocks;
        }
        long eventStart = eventStart();
        for (Session s : shown()) {
            RateConfig.Activity a = cfg.activity(s.activity);
            if (a == null) continue;
            Session data = part != null ? VIEW.view(part, s) : Stats.scoped(RateMod.history.of(s.activity), s, cfg.hudScope, eventStart);
            List<Stats.Column> cols = columns(a, data, cfg, sessionScope() ? "" : "· " + Stats.scopeLabel(cfg.hudScope), lo, tr);
            blocks.add(new Block(a, part != null ? marked(cols, part) : cols));
        }
        // Rien en cours (pas de Diana, slayer ni pêche) : le HUD ne s'affiche pas, quelle que soit la portée.
        if (blocks.isEmpty() && preview && !cfg.activities.isEmpty()) {
            RateConfig.Activity a = cfg.activities.get(0);
            blocks.add(new Block(a, columns(a, previewData(a), cfg, Lang.t("· aperçu"), 0, 0)));
        }
        return blocks;
    }

    /** Colonne en pause signalée dans son titre ; colonne vide gardée, pour pouvoir reprendre ou voir qu'elle repart de zéro. */
    private static List<Stats.Column> marked(List<Stats.Column> cols, String part) {
        List<Stats.Column> out = new ArrayList<>();
        for (Stats.Column c : cols) {
            if (!c.kind().equals(part)) continue;
            out.add(VIEW.paused(part) && out.isEmpty() ? new Stats.Column(c.title() + " §c§lPAUSE", c.lines(), c.kind(), c.keys()) : c);
        }
        if (out.isEmpty()) {
            List<String> keys = new ArrayList<>();
            keys.add(null);
            out.add(new Stats.Column("§e§l" + HudLines.partName(part) + (VIEW.paused(part) ? " §c§lPAUSE" : ""), List.of(Lang.t("§8rien pour l'instant")), part, keys));
        }
        return out;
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

    /** (x, y) = coin haut-gauche de la boîte à l'écran. */
    static void draw(GuiGraphicsExtractor g, Layout layout, int x, int y, float scale, boolean forceBackground) {
        RateConfig cfg = RateMod.config;
        String style = cfg.hudStyle == null ? "CARDS" : cfg.hudStyle;
        Font font = Minecraft.getInstance().font;
        int lineH = font.lineHeight + ("COMPACT".equals(style) ? 0 : 1);

        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        String type = layout.pieces().isEmpty() ? "diana" : type(layout.pieces().get(0).activity());
        boolean bg = cfg.hudBackground(type) && !("TEXT".equals(style) && cfg.hudLook(type).background == null);
        boolean red = Afk.on() && !bg; // pas de fond à colorer : c'est le texte qui passe au rouge
        if (bg) {
            boolean list = "LIST".equals(style);
            int alpha = cfg.hudOpacity(type, list ? 47 : "COMPACT".equals(style) ? 69 : 78) * 255 / 100;
            int color = Afk.background(alpha << 24 | (list ? 0 : 0x121620));
            if (list) g.fill(0, 0, layout.w(), layout.h(), color);
            else fr.rate.ui.Ui.round(g, 0, 0, layout.w(), layout.h(), color);
            if ("CARDS".equals(style)) fr.rate.ui.Ui.outline(g, 0, 0, layout.w(), layout.h(), Afk.background(Math.min(255, alpha + 55) << 24 | 0x2A3142));
        } else if (forceBackground) {
            g.fill(0, 0, layout.w(), layout.h(), 0x20FFFFFF); // éditeur : la zone reste visible
        }
        if ("CARDS".equals(style)) { // filet doré sous les titres
            for (Piece p : layout.pieces()) {
                g.fill(p.dx(), p.dy() + lineH - 1, p.dx() + p.width(), p.dy() + lineH, red ? 0x60FF5555 : 0x60FFB020);
            }
        }
        for (Piece p : layout.pieces()) {
            for (int i = 0; i < p.lines().size(); i++) {
                String line = Afk.text(p.lines().get(i), red);
                int ty = p.dy() + i * lineH, white = red ? Afk.TEXT : 0xFFFFFFFF, right = line.indexOf(Stats.RIGHT);
                if (right >= 0) { // le chrono, tout à droite, en gras et brillant
                    String time = line.substring(right + 1);
                    line = line.substring(0, right);
                    g.text(font, time, layout.w() - PAD - textWidth(font, time), ty, red ? Afk.TEXT : shine(), true);
                }
                String[] c = line.split(String.valueOf(Stats.COL), -1);
                g.text(font, c[0], p.dx(), ty, white, true);
                for (int k = 1; k < c.length; k++) { // chiffres alignés à droite de leur colonne
                    if (!c[k].isEmpty()) g.text(font, c[k], p.dx() + p.cols()[k - 1] - font.width(c[k]), ty, white, true);
                }
            }
        }
        g.pose().popMatrix();
    }

    /** Doré qui s'éclaircit doucement, toutes les 2 secondes. */
    private static int shine() {
        double f = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() % 2000 / 2000.0 * 2 * Math.PI);
        return 0xFFFF0000 | (int) (0xD0 + (0xFF - 0xD0) * f) << 8 | (int) (0x40 + (0xE0 - 0x40) * f);
    }
}

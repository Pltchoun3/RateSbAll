package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Prices;
import fr.rate.core.RateConfig;
import fr.rate.core.RareDrops;
import fr.rate.core.Stats;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Réglages d'un objet au bout de sa ligne : animation, source du prix, « Mon prix » et prix utilisé.
 * Partagé par « Prix des objets » et « Mobs & loots ». Un champ de saisie par ligne visible.
 */
final class PriceFields {
    static final int MAX_ROWS = 40;
    /** Largeur prise à droite de la ligne. */
    static final int WIDTH = 322;
    private static final int SRC_W = 112;

    private final Screen screen;
    private final EditBox[] boxes = new EditBox[MAX_ROWS];
    /** Objet auquel chaque champ est attaché en ce moment. */
    private final String[] bound = new String[MAX_ROWS];
    private boolean binding;
    private int used;

    PriceFields(Screen screen) {
        this.screen = screen;
    }

    void init(Font font, Consumer<EditBox> add) {
        java.util.Arrays.fill(bound, null);
        for (int i = 0; i < MAX_ROWS; i++) {
            int row = i;
            EditBox b = new EditBox(font, 0, 0, 62, 10, Component.literal(Lang.t("Mon prix")));
            b.setBordered(false);
            b.setMaxLength(16);
            b.setResponder(text -> {
                if (!binding && bound[row] != null) setPrice(bound[row], text);
            });
            b.visible = false;
            boxes[i] = b;
            add.accept(b);
        }
    }

    /** Prix tapé : utilisé tout de suite. Champ vidé : retour au prix automatique. Texte illisible : rien ne change. */
    static void setPrice(String item, String text) {
        RateConfig.ItemPrice p = RateMod.config.itemPrice(item);
        if (text.isBlank()) {
            p.manual = 0;
            p.source = Prices.Source.AUTO.name();
            return;
        }
        double v = Prices.parseTyped(text);
        if (v <= 0) return;
        p.manual = v;
        p.source = Prices.Source.MANUAL.name();
    }

    static boolean mine(String item) {
        RateConfig.ItemPrice p = RateMod.config.itemPrices.get(item);
        return p != null && p.manual > 0 && Prices.Source.parse(p.source) == Prices.Source.MANUAL;
    }

    private void blur(EditBox b) {
        screen.setFocused(null);
        b.setFocused(false);
    }

    void unfocus() {
        for (EditBox b : boxes) if (b != null && b.isFocused()) blur(b);
        java.util.Arrays.fill(bound, null);
    }

    /** Attache le champ de cette ligne à l'objet affiché (la liste a défilé, changé d'onglet ou de recherche). */
    private void bind(int row, String item) {
        EditBox b = boxes[row];
        String want = mine(item) ? Prices.typed(RateMod.config.itemPrice(item).manual) : "";
        boolean same = item.equals(bound[row]);
        if (same && (b.isFocused() || b.getValue().equals(want))) return;
        if (!same && b.isFocused()) blur(b);
        bound[row] = item;
        binding = true;
        b.setValue(want);
        binding = false;
    }

    /** À appeler avant la première ligne de l'image. */
    void begin() {
        used = 0;
    }

    static void header(GuiGraphicsExtractor g, Font font, int right, int y) {
        int cSrc = right - WIDTH, cAnim = cSrc + SRC_W + 8, cMine = cAnim + 50;
        g.text(font, "Source", cSrc, y, Ui.FAINT, false);
        g.text(font, "Anim.", cAnim, y, Ui.FAINT, false);
        g.text(font, Lang.t("Mon prix"), cMine, y, Ui.ACCENT, false);
        Ui.right(g, font, Lang.t("Prix utilisé"), right - 10, y, Ui.FAINT);
    }

    /** Prépare la ligne suivante. @return true si on est en train de taper son prix ; à appeler avant {@link #draw} */
    boolean next(String item) {
        bind(used, item);
        return boxes[used].isFocused();
    }

    /** @param right bord droit de la liste */
    void draw(GuiGraphicsExtractor g, Ui ui, Font font, String item, RateConfig.Activity owner, int right, int ry) {
        EditBox box = boxes[used++];
        int cSrc = right - WIDTH, cAnim = cSrc + SRC_W + 8, cMine = cAnim + 50;
        Prices.Source src = RateMod.prices.sourceFor(item);
        // animation pour cet objet : clic = forcer l'inverse de l'état actuel (re-clic = retour à l'automatique)
        boolean anim = RareDrops.wouldAnimate(item, owner, RateMod.prices);
        Boolean forced = RateMod.config.itemAnimation.get(item);
        ui.toggle(cAnim, ry + 3, 26, "", anim, () -> {
            if (forced != null) RateMod.config.itemAnimation.remove(item);
            else RateMod.config.itemAnimation.put(item, !anim);
        });
        if (forced != null) g.text(font, "§8✎", cAnim + 30, ry + 6, Ui.FAINT, false);
        ui.button(cSrc, ry + 2, SRC_W, 15, Ui.ellipsis(font, src.label, SRC_W - 8), src != Prices.Source.AUTO, () -> {
            RateConfig.ItemPrice setting = RateMod.config.itemPrice(item);
            Prices.Source next = src.next();
            if (next == Prices.Source.MANUAL && setting.manual <= 0) next = next.next(); // « Manuel » s'active en tapant un prix
            setting.source = next.name();
            unfocus();
        });

        // mon prix : à taper directement ; vide = automatique
        boolean sel = box.isFocused(), bad = !box.getValue().isBlank() && Prices.parseTyped(box.getValue()) <= 0;
        Ui.field(g, cMine, ry + 2, 72, 15, sel);
        if (bad) Ui.outline(g, cMine, ry + 2, 72, 15, 0xFFFF5555);
        box.setX(cMine + 5);
        box.setY(ry + 6);
        box.setWidth(64);
        box.visible = true;
        if (box.getValue().isEmpty() && !sel) g.text(font, "auto", cMine + 5, ry + 6, Ui.FAINT, false);

        Prices.Quote q = RateMod.prices.quote(item);
        String price = q.source() == Prices.Source.NONE ? Lang.t("§8ignoré")
                : q.known() ? "§a" + Stats.fmt(q.price()) + " §8" + q.source().tag : Lang.t("§cinconnu");
        Ui.right(g, font, price, right - 10, ry + 6, Ui.TEXT);
    }

    /** À appeler après la dernière ligne : les champs qui ne servent pas disparaissent. */
    void end() {
        for (int i = used; i < MAX_ROWS; i++) {
            if (boxes[i].isFocused()) blur(boxes[i]);
            boxes[i].visible = false;
            bound[i] = null;
        }
    }
}

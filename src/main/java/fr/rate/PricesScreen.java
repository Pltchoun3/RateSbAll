package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Prices;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * /rate prices : tous les loots de l'activité, avec la source du prix au choix
 * (Auto, Bazaar, AH, NPC, Manuel, Ignoré), et un champ « Mon prix » sur chaque ligne. L'onglet « Tous » réunit tous les drops.
 */
public class PricesScreen extends BaseScreen {
    private static final int ROW_H = 20;
    private static String current = "diana";

    private int scroll = 0;
    /** Onglet « Tous » : les drops de toutes les activités et des minions. */
    private static final String ALL = "*";
    private static final int MAX_ROWS = 40;
    /** Un champ « Mon prix » par ligne visible, et l'objet auquel il est attaché en ce moment. */
    private final EditBox[] boxes = new EditBox[MAX_ROWS];
    private final String[] bound = new String[MAX_ROWS];
    private boolean binding;
    private long clearConfirm;
    private EditBox searchBox;
    private static String search = "";
    private int listX, listY, listW, listH;

    public PricesScreen(Screen parent) {
        this(parent, current);
    }

    public PricesScreen(Screen parent, String activityId) {
        super(Lang.t("Rate — prix"), parent);
        if (activityId != null && (ALL.equals(activityId) || RateMod.config.activity(activityId) != null)) current = activityId;
    }

    @Override
    protected String heading() {
        return Lang.t("§7· prix des objets");
    }

    private static RateConfig.Activity activity() {
        RateConfig.Activity a = RateMod.config.activity(current);
        return a != null ? a : RateMod.config.activities.get(0);
    }

    private void pick(String id) {
        current = id;
        scroll = 0;
        unfocusRow();
    }

    /** Activité qui donne cet objet (pour l'animation), dans l'onglet « Tous ». */
    private static RateConfig.Activity owner(String item) {
        if (!ALL.equals(current)) return activity();
        for (RateConfig.Activity a : RateMod.config.activities) if (a.knownLoot.contains(item)) return a;
        return activity();
    }

    private static List<String> items() {
        TreeSet<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (ALL.equals(current)) {
            for (RateConfig.Activity a : RateMod.config.activities) collect(a, set);
            for (var l : RateMod.minions.ledgers()) for (var d : l.days) set.addAll(d.items.keySet());
            set.addAll(List.of("Chili Pepper", "Crude Gabagool", "Very Crude Gabagool"));
        } else {
            collect(activity(), set);
        }
        return new ArrayList<>(set);
    }

    private static void collect(RateConfig.Activity a, TreeSet<String> set) {
        set.addAll(a.knownLoot);
        for (Session s : RateMod.history.of(a.id)) set.addAll(s.drops.keySet());
        for (Session s : RateMod.tracker.openSessions()) if (s.activity.equals(a.id)) set.addAll(s.drops.keySet());
    }

    @Override
    protected void init() {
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
            addRenderableWidget(b);
        }

        searchBox = new EditBox(font, 0, 0, 150, 10, Component.literal(Lang.t("Recherche")));
        searchBox.setBordered(false);
        searchBox.setMaxLength(40);
        searchBox.setValue(search);
        searchBox.setResponder(text -> {
            search = text;
            scroll = 0;
        });
        addRenderableWidget(searchBox);
    }

    /** Prix tapé : utilisé tout de suite. Champ vidé : retour au prix automatique. Texte illisible : rien ne change. */
    private static void setPrice(String item, String text) {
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

    private static boolean mine(String item) {
        RateConfig.ItemPrice p = RateMod.config.itemPrices.get(item);
        return p != null && p.manual > 0 && Prices.Source.parse(p.source) == Prices.Source.MANUAL;
    }

    private void blur(EditBox b) {
        setFocused(null);
        b.setFocused(false);
    }

    private void unfocusRow() {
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

    /** Accepte "1500000", "1.5m", "250k", "1,2b" ; 0 si illisible. */
    static double parsePrice(String text) {
        return Math.max(0, Prices.parseTyped(text));
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        // groupe (Diana / Slayer / Fishing), puis boss ou lieu de pêche + état du scan de l'AH
        RateConfig.Activity cur = activity();
        boolean all = ALL.equals(current);
        String[] groups = {null, "slayer", "fishing"};
        int gsel = all ? 3 : cur.group == null ? 0 : "slayer".equals(cur.group) ? 1 : 2;
        ui.segmented(x, y, 210, new String[]{"Diana", "Slayer", "Fishing", Lang.t("Tous")}, gsel, i -> {
            if (i == 3) pick(ALL);
            else if (i == 0) pick("diana");
            else {
                List<RateConfig.Activity> grp = HubScreen.group(groups[i]);
                if (!grp.isEmpty()) pick(grp.get(0).id);
            }
        });
        int tx = x;
        int rowY = y + 20;
        if (!all && cur.group != null) {
            List<RateConfig.Activity> grp = HubScreen.group(cur.group);
            int space = x + w - tx;
            for (RateConfig.Activity o : grp) {
                int tw = Math.min(font.width(o.name) + 12, space / Math.max(1, grp.size()) - 1);
                ui.tab(tx, rowY, tw, o.name, o.id.equals(cur.id), () -> pick(o.id));
                tx += tw + 1;
            }
        }
        long scan = RateMod.prices.ahScanTime();
        String ah = RateMod.prices.ahScanning() ? Lang.t("§eScan de l'AH en cours…")
                : scan > 0 ? Lang.t("§aAH scanné à ") + Stats.date(scan).substring(6) : Lang.t("§8AH pas encore scanné");
        Ui.right(g, font, ah, x + w, y + 4, Ui.MUTED);

        // barre de recherche (à droite du choix Diana / Slayer / Fishing)
        int sx = x + 218, sw = Math.max(80, Math.min(220, x + w - font.width(ah) - 12 - sx));
        Ui.field(g, sx, y, sw, 16, searchBox.isFocused());
        searchBox.setX(sx + 16);
        searchBox.setY(y + 4);
        searchBox.setWidth(sw - 20);
        g.text(font, "⌕", sx + 5, y + 4, Ui.FAINT, false);
        if (search.isEmpty() && !searchBox.isFocused()) g.text(font, Lang.t("Rechercher un objet…"), sx + 16, y + 4, Ui.FAINT, false);

        List<String> items = items();
        if (!search.isBlank()) {
            String q = search.trim().toLowerCase(java.util.Locale.ROOT);
            items.removeIf(i -> !i.toLowerCase(java.util.Locale.ROOT).contains(q));
        }
        listX = x;
        int top = !all && cur.group != null ? 42 : 22;
        listY = y + top;
        listW = w;
        listH = h - top - 26;
        Ui.card(g, listX, listY, listW, listH);

        // en-têtes
        int srcW = 112, cName = listX + 26, cSrc = listX + listW - 322, cAnim = cSrc + srcW + 8, cMine = cAnim + 50, cPrice = listX + listW - 10;
        g.text(font, "Anim.", cAnim, listY + 5, Ui.FAINT, false);
        g.text(font, Lang.t("Objet"), cName, listY + 5, Ui.FAINT, false);
        g.text(font, "Source", cSrc, listY + 5, Ui.FAINT, false);
        g.text(font, Lang.t("Mon prix"), cMine, listY + 5, Ui.ACCENT, false);
        Ui.right(g, font, Lang.t("Prix utilisé"), cPrice, listY + 5, Ui.FAINT);
        g.fill(listX + 6, listY + 15, listX + listW - 6, listY + 16, Ui.BORDER);

        if (items.isEmpty()) g.text(font, Lang.t("Aucun objet ne correspond à « ") + search.trim() + " »", listX + 26, listY + 24, Ui.FAINT, false);
        int visible = Math.min(MAX_ROWS, Math.max(1, (listH - 20) / ROW_H));
        scroll = Math.max(0, Math.min(scroll, Math.max(0, items.size() - visible)));
        int ry = listY + 18, used = 0;
        for (int i = scroll; i < items.size() && i < scroll + visible; i++) {
            String item = items.get(i);
            int row = used++;
            bind(row, item);
            EditBox box = boxes[row];
            boolean sel = box.isFocused();
            boolean over = ui.hover(listX + 2, ry, listW - 4, ROW_H);
            if (sel) Ui.round(g, listX + 3, ry, listW - 6, ROW_H - 1, Ui.ACCENT_BG);
            else if (over) Ui.round(g, listX + 3, ry, listW - 6, ROW_H - 1, Ui.CARD_HOVER);
            ItemIcons.draw(g, item, 0x808080, listX + 6, ry + 1);
            g.text(font, Ui.ellipsis(font, item, cSrc - cName - 8), cName, ry + 6, sel ? Ui.ACCENT : Ui.TEXT, false);

            Prices.Source src = RateMod.prices.sourceFor(item);
            // animation pour cet objet : clic = forcer l'inverse de l'état actuel (re-clic = retour à l'automatique)
            boolean anim = fr.rate.core.RareDrops.wouldAnimate(item, owner(item), RateMod.prices);
            Boolean forced = RateMod.config.itemAnimation.get(item);
            ui.toggle(cAnim, ry + 3, 26, "", anim, () -> {
                if (forced != null) RateMod.config.itemAnimation.remove(item);
                else RateMod.config.itemAnimation.put(item, !anim);
            });
            if (forced != null) g.text(font, "§8✎", cAnim + 30, ry + 6, Ui.FAINT, false);
            ui.button(cSrc, ry + 2, srcW, 15, Ui.ellipsis(font, src.label, srcW - 8), src != Prices.Source.AUTO, () -> {
                RateConfig.ItemPrice setting = RateMod.config.itemPrice(item);
                Prices.Source next = src.next();
                if (next == Prices.Source.MANUAL && setting.manual <= 0) next = next.next(); // « Manuel » s'active en tapant un prix
                setting.source = next.name();
                unfocusRow();
            });

            // mon prix : à taper directement ; vide = automatique
            boolean bad = !box.getValue().isBlank() && Prices.parseTyped(box.getValue()) <= 0;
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
            Ui.right(g, font, price, cPrice, ry + 6, Ui.TEXT);
            ry += ROW_H;
        }
        for (int i = used; i < MAX_ROWS; i++) { // lignes non affichées
            if (boxes[i].isFocused()) blur(boxes[i]);
            boxes[i].visible = false;
            bound[i] = null;
        }
        // barre de défilement
        if (items.size() > visible) {
            int trackH = listH - 22;
            int thumbH = Math.max(12, trackH * visible / items.size());
            int thumbY = listY + 18 + (trackH - thumbH) * scroll / Math.max(1, items.size() - visible);
            Ui.round(g, listX + listW - 5, thumbY, 3, thumbH, Ui.BORDER_HOVER);
        }

        // bas : aide, et retour aux prix automatiques
        int by = y + h - 16;
        List<String> typed = new ArrayList<>();
        for (String i : items) if (mine(i)) typed.add(i);
        int right = 0;
        if (!typed.isEmpty()) {
            boolean confirm = System.currentTimeMillis() < clearConfirm;
            String label = confirm ? Lang.t("§cConfirmer ?") : Lang.t("Effacer mes prix (") + typed.size() + ")";
            right = font.width(label) + 14;
            ui.button(x + w - right, by, right, 16, label, false, () -> {
                if (System.currentTimeMillis() < clearConfirm) {
                    for (String i : typed) setPrice(i, "");
                    unfocusRow();
                    clearConfirm = 0;
                } else {
                    clearConfirm = System.currentTimeMillis() + 3000;
                }
            });
        }
        g.text(font, Ui.ellipsis(font, Lang.t("« Mon prix » : tape 250k, 1.5m ou 2b (par objet). Vide = prix automatique."), w - right - 8),
                x, by + 4, Ui.FAINT, false);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            scroll += scrollY > 0 ? -3 : 3;
            if (scroll < 0) scroll = 0;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}

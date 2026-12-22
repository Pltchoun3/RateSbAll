package fr.rate;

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
 * (Auto, Bazaar, AH, NPC, Manuel, Ignoré). Liste défilante ; prix manuel dans le champ du bas.
 */
public class PricesScreen extends BaseScreen {
    private static final int ROW_H = 20;
    private static String current = "diana";

    private int scroll = 0;
    private String selected;
    private EditBox manualBox;
    private EditBox searchBox;
    private static String search = "";
    private int listX, listY, listW, listH;

    public PricesScreen(Screen parent) {
        this(parent, current);
    }

    public PricesScreen(Screen parent, String activityId) {
        super("Rate — prix", parent);
        if (activityId != null && RateMod.config.activity(activityId) != null) current = activityId;
    }

    @Override
    protected String heading() {
        return "§7· prix des objets";
    }

    private static RateConfig.Activity activity() {
        RateConfig.Activity a = RateMod.config.activity(current);
        return a != null ? a : RateMod.config.activities.get(0);
    }

    private void pick(String id) {
        current = id;
        scroll = 0;
        selected = null;
    }

    private static List<String> items() {
        RateConfig.Activity a = activity();
        TreeSet<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        set.addAll(a.knownLoot);
        for (Session s : RateMod.history.of(a.id)) set.addAll(s.drops.keySet());
        for (Session s : RateMod.tracker.openSessions()) if (s.activity.equals(a.id)) set.addAll(s.drops.keySet());
        return new ArrayList<>(set);
    }

    @Override
    protected void init() {
        int margin = Math.max(6, Math.min(24, width / 30));
        int bx = margin + 10 + 150, by = height - margin - 8 - 16;
        manualBox = new EditBox(font, bx + 4, by + 4, 90, 10, Component.literal("Prix"));
        manualBox.setBordered(false);
        manualBox.setMaxLength(16);
        manualBox.setResponder(text -> {
            if (selected == null) return;
            RateConfig.ItemPrice p = RateMod.config.itemPrice(selected);
            p.manual = parsePrice(text);
        });
        manualBox.visible = false;
        addRenderableWidget(manualBox);

        searchBox = new EditBox(font, 0, 0, 150, 10, Component.literal("Recherche"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(40);
        searchBox.setValue(search);
        searchBox.setResponder(text -> {
            search = text;
            scroll = 0;
        });
        addRenderableWidget(searchBox);
    }

    private void select(String item) {
        selected = item;
        RateConfig.ItemPrice p = RateMod.config.itemPrice(item);
        manualBox.setValue(p.manual > 0 ? String.valueOf((long) p.manual) : "");
    }

    /** Accepte "1500000", "1.5m", "250k", "1,2b". */
    static double parsePrice(String text) {
        String t = text.trim().toLowerCase().replace(',', '.').replace(" ", "");
        if (t.isEmpty()) return 0;
        double mult = 1;
        char last = t.charAt(t.length() - 1);
        if (last == 'k') mult = 1e3;
        else if (last == 'm') mult = 1e6;
        else if (last == 'b') mult = 1e9;
        if (mult > 1) t = t.substring(0, t.length() - 1);
        try {
            return Double.parseDouble(t) * mult;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        // groupe (Diana / Slayer / Fishing), puis boss ou lieu de pêche + état du scan de l'AH
        RateConfig.Activity cur = activity();
        String[] groups = {null, "slayer", "fishing"};
        int gsel = cur.group == null ? 0 : "slayer".equals(cur.group) ? 1 : 2;
        ui.segmented(x, y, 210, new String[]{"Diana", "Slayer", "Fishing"}, gsel, i -> {
            if (i == 0) pick("diana");
            else {
                List<RateConfig.Activity> grp = HubScreen.group(groups[i]);
                if (!grp.isEmpty()) pick(grp.get(0).id);
            }
        });
        int tx = x;
        int rowY = y + 20;
        if (cur.group != null) {
            List<RateConfig.Activity> grp = HubScreen.group(cur.group);
            int space = x + w - tx;
            for (RateConfig.Activity o : grp) {
                int tw = Math.min(font.width(o.name) + 12, space / Math.max(1, grp.size()) - 1);
                ui.tab(tx, rowY, tw, o.name, o.id.equals(cur.id), () -> pick(o.id));
                tx += tw + 1;
            }
        }
        long scan = RateMod.prices.ahScanTime();
        String ah = RateMod.prices.ahScanning() ? "§eScan de l'AH en cours…"
                : scan > 0 ? "§aAH scanné à " + Stats.date(scan).substring(6) : "§8AH pas encore scanné";
        Ui.right(g, font, ah, x + w, y + 4, Ui.MUTED);

        // barre de recherche (à droite du choix Diana / Slayer / Fishing)
        int sx = x + 218, sw = Math.max(80, Math.min(220, x + w - font.width(ah) - 12 - sx));
        Ui.field(g, sx, y, sw, 16, searchBox.isFocused());
        searchBox.setX(sx + 16);
        searchBox.setY(y + 4);
        searchBox.setWidth(sw - 20);
        g.text(font, "⌕", sx + 5, y + 4, Ui.FAINT, false);
        if (search.isEmpty() && !searchBox.isFocused()) g.text(font, "Rechercher un objet…", sx + 16, y + 4, Ui.FAINT, false);

        List<String> items = items();
        if (!search.isBlank()) {
            String q = search.trim().toLowerCase(java.util.Locale.ROOT);
            items.removeIf(i -> !i.toLowerCase(java.util.Locale.ROOT).contains(q));
        }
        listX = x;
        int top = cur.group != null ? 42 : 22;
        listY = y + top;
        listW = w;
        listH = h - top - 26;
        Ui.card(g, listX, listY, listW, listH);

        // en-têtes
        int cName = listX + 26, cSrc = listX + listW - 290, cAnim = cSrc + 148, cPrice = listX + listW - 10;
        g.text(font, "Anim.", cAnim, listY + 5, Ui.FAINT, false);
        g.text(font, "Objet", cName, listY + 5, Ui.FAINT, false);
        g.text(font, "Source", cSrc, listY + 5, Ui.FAINT, false);
        Ui.right(g, font, "Prix unitaire", cPrice, listY + 5, Ui.FAINT);
        g.fill(listX + 6, listY + 15, listX + listW - 6, listY + 16, Ui.BORDER);

        if (items.isEmpty()) g.text(font, "Aucun objet ne correspond à « " + search.trim() + " »", listX + 26, listY + 24, Ui.FAINT, false);
        int visible = Math.max(1, (listH - 20) / ROW_H);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, items.size() - visible)));
        int ry = listY + 18;
        for (int i = scroll; i < items.size() && i < scroll + visible; i++) {
            String item = items.get(i);
            boolean sel = item.equals(selected);
            boolean over = ui.hover(listX + 2, ry, listW - 4, ROW_H);
            if (sel) Ui.round(g, listX + 3, ry, listW - 6, ROW_H - 1, Ui.ACCENT_BG);
            else if (over) Ui.round(g, listX + 3, ry, listW - 6, ROW_H - 1, Ui.CARD_HOVER);
            ui.area(listX + 2, ry, cSrc - listX - 8, ROW_H, () -> select(item));

            ItemIcons.draw(g, item, 0x808080, listX + 6, ry + 1);
            g.text(font, Ui.ellipsis(font, item, cSrc - cName - 8), cName, ry + 6, sel ? Ui.ACCENT : Ui.TEXT, false);

            RateConfig.ItemPrice setting = RateMod.config.itemPrice(item);
            Prices.Source src = Prices.Source.parse(setting.source);
            // animation pour cet objet : clic = forcer l'inverse de l'état actuel (re-clic = retour à l'automatique)
            boolean anim = fr.rate.core.RareDrops.wouldAnimate(item, activity(), RateMod.prices);
            Boolean forced = RateMod.config.itemAnimation.get(item);
            ui.toggle(cAnim, ry + 3, 26, "", anim, () -> {
                if (forced != null) RateMod.config.itemAnimation.remove(item);
                else RateMod.config.itemAnimation.put(item, !anim);
            });
            if (forced != null) g.text(font, "§8✎", cAnim + 30, ry + 6, Ui.FAINT, false);
            ui.button(cSrc, ry + 2, 140, 15, src.label, src != Prices.Source.AUTO, () -> {
                setting.source = Prices.Source.parse(setting.source).next().name();
                select(item);
            });

            Prices.Quote q = RateMod.prices.quote(item);
            String price = q.source() == Prices.Source.NONE ? "§8ignoré"
                    : q.known() ? "§a" + Stats.fmt(q.price()) + " §8" + q.source().tag : "§cinconnu";
            Ui.right(g, font, price, cPrice, ry + 6, Ui.TEXT);
            ry += ROW_H;
        }
        // barre de défilement
        if (items.size() > visible) {
            int trackH = listH - 22;
            int thumbH = Math.max(12, trackH * visible / items.size());
            int thumbY = listY + 18 + (trackH - thumbH) * scroll / Math.max(1, items.size() - visible);
            Ui.round(g, listX + listW - 5, thumbY, 3, thumbH, Ui.BORDER_HOVER);
        }

        // bas : prix manuel de l'objet sélectionné
        int by = y + h - 16;
        boolean manual = selected != null
                && Prices.Source.parse(RateMod.config.itemPrice(selected).source) == Prices.Source.MANUAL;
        manualBox.visible = manual;
        if (manual) {
            g.text(font, Ui.ellipsis(font, selected, 140) + " :", x, by + 4, Ui.TEXT, false);
            Ui.field(g, x + 150, by, 98, 16, manualBox.isFocused());
            g.text(font, "§8250k · 1.5m · 2b", x + 256, by + 4, Ui.FAINT, false);
        } else {
            g.text(font, "Auto = Bazaar, sinon AH (lowest BIN), sinon NPC. Choisis « Manuel » pour taper ton propre prix.",
                    x, by + 4, Ui.FAINT, false);
        }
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

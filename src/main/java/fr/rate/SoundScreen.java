package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Alerts;
import fr.rate.core.RateConfig;
import fr.rate.core.SoundBook;
import fr.rate.core.SoundNames;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Gestionnaire de sons.
 * Onglet « Alertes de Rate » : un son pour chaque événement (sea creature par rareté, double hook, loot share…).
 * Onglet « Sons du jeu » : tous les sons entendus en jeu, où ils ont été entendus, et pour chacun :
 * normal, coupé ou remplacé (son Minecraft ou fichier importé), volume et hauteur.
 */
public class SoundScreen extends BaseScreen {
    private static int tab = 0; // 0 = pêche, 1 = alertes, 2 = tous les sons
    private static String selAlert = "fishing.sc.LEGENDARY";
    private static String selSound;
    /** Source à laquelle se limite la règle éditée (ex. "Sea Walker"), null = partout. */
    private static String selScope;
    private static int chooserTab = 0;
    private static int leftScroll, chooserScroll;
    private static String search = "";
    /** Activité affichée dans l'onglet « Par activité ». */
    private static String activity = fr.rate.core.SoundPlace.FISHING;
    /** Famille affichée dans « Sons du jeu », null = toutes. */
    private static String family;
    private long clearConfirm;
    private EditBox searchBox;
    private int listX, listY, listW, listH, chX, chY, chW, chH;
    private List<String> files = Sounds.files();

    public SoundScreen(Screen parent) {
        super("Rate", parent);
    }

    /** Onglet « Pêche », limité aux sons de cette créature. */
    static SoundScreen of(Screen parent, String creature) {
        tab = 0;
        activity = fr.rate.core.SoundPlace.FISHING;
        search = creature;
        leftScroll = 0;
        selSound = null;
        return new SoundScreen(parent);
    }

    @Override
    protected String category() {
        return fr.rate.core.Rivals.SOUNDS;
    }

    @Override
    protected String heading() {
        return Lang.t("§7· sons");
    }

    private static RateConfig cfg() {
        return RateMod.config;
    }

    @Override
    protected void init() {
        searchBox = new EditBox(font, 0, 0, 150, 10, Component.literal(Lang.t("Recherche")));
        searchBox.setBordered(false);
        searchBox.setMaxLength(60);
        searchBox.setValue(search);
        searchBox.setResponder(t -> {
            search = t;
            leftScroll = 0;
        });
        addRenderableWidget(searchBox);
    }

    @Override
    public void onClose() {
        if (Sounds.book != null) Sounds.book.saveIfDirty();
        super.onClose();
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        chH = 0;
        ui.button(x, y, 52, 16, Lang.t("◀ Retour"), false, this::onClose);
        ui.segmented(x + 58, y, 330, new String[]{Lang.t("Par activité"), Lang.t("Alertes de Rate"), Lang.t("Sons du jeu")}, tab, i -> {
            tab = i;
            leftScroll = 0;
        });
        ui.toggle(x + 396, y + 1, 150, Lang.t("Noter les sons"), cfg().soundCapture, () -> cfg().soundCapture = !cfg().soundCapture);
        int heard = Sounds.book == null ? 0 : Sounds.book.size();
        if (w > 610 || Sounds.lastError != null) Ui.right(g, font, "§8" + heard + Lang.t(" sons") + (Sounds.lastError != null ? Lang.t(" §c· erreur : ") + Ui.ellipsis(font, Sounds.lastError, 180) : ""),
                x + w, y + 4, Ui.MUTED);

        int top = y + 22, bodyH = h - 22;
        int lw = (w - 6) * 52 / 100;
        searchBox.visible = true;
        if (tab == 0) drawFishing(g, x, top, lw, bodyH);
        else if (tab == 1) drawAlerts(g, x, top, lw, bodyH, mouseX, mouseY);
        else drawGameSounds(g, x, top, lw, bodyH, mouseX, mouseY);
        int rx = x + lw + 6, rw = w - lw - 6;
        if (tab == 1) editAlert(g, rx, top, rw, bodyH);
        else editSound(g, rx, top, rw, bodyH);
    }

    /** Barre de recherche (partagée par les trois onglets). */
    private void searchBar(GuiGraphicsExtractor g, int x, int y, int w, String placeholder) {
        Ui.field(g, x, y, w, 16, searchBox.isFocused());
        searchBox.setX(x + 16);
        searchBox.setY(y + 4);
        searchBox.setWidth(w - 22);
        g.text(font, "⌕", x + 5, y + 4, Ui.FAINT, false);
        if (search.isEmpty() && !searchBox.isFocused()) g.text(font, Ui.ellipsis(font, placeholder, w - 22), x + 16, y + 4, Ui.FAINT, false);
    }

    private static boolean matches(String q, String... texts) {
        for (String t : texts) if (t != null && t.toLowerCase(Locale.ROOT).contains(q)) return true;
        return false;
    }

    /**
     * Garde les lignes qui correspondent à la recherche : un son correspond par son nom ou son id,
     * ou si sa source (créature, ta canne) ou sa section correspond ; un titre reste s'il a des lignes gardées.
     */
    private static List<Row> filter(List<Row> rows, String q) {
        if (q.isEmpty()) return rows;
        int n = rows.size();
        boolean[] keep = new boolean[n];
        int section = -1, header = -1, action = -1;
        boolean sectionMatch = false, headerMatch = false, actionMatch = false;
        for (int i = 0; i < n; i++) {
            Row r = rows.get(i);
            switch (r.kind()) {
                case 0 -> {
                    section = i;
                    header = -1;
                    action = -1;
                    sectionMatch = matches(q, r.text());
                    headerMatch = false;
                    actionMatch = false;
                }
                case 2, 4 -> {
                    header = i;
                    action = -1;
                    headerMatch = matches(q, r.text());
                    actionMatch = false;
                    if (headerMatch || sectionMatch) keep[i] = true;
                }
                case 5 -> {
                    action = i;
                    actionMatch = matches(q, r.text());
                    if (actionMatch || headerMatch || sectionMatch) {
                        keep[i] = true;
                        if (header >= 0) keep[header] = true;
                    }
                }
                case 1 -> {
                    if (sectionMatch || headerMatch || actionMatch || matches(q, r.text(), r.id(), r.scope())) {
                        keep[i] = true;
                        if (header >= 0) keep[header] = true;
                        if (action >= 0) keep[action] = true;
                    }
                }
                default -> { } // notes : masquées pendant une recherche
            }
            if (keep[i] && section >= 0) keep[section] = true;
        }
        List<Row> out = new ArrayList<>();
        for (int i = 0; i < n; i++) if (keep[i]) out.add(rows.get(i));
        return out;
    }

    // ------------------------------------------------------------------ pêche

    /** Ligne de la liste « Pêche » : titre, son (avec libellé) ou note grise. */
    private record Row(int kind, String text, String id, String sub, String scope) {
        Row(int kind, String text, String id, String sub) {
            this(kind, text, id, sub, null);
        }
    }

    private List<Row> fishingRows() {
        List<Row> rows = new ArrayList<>();
        java.util.Set<String> listed = new java.util.HashSet<>();
        // ta canne et toi : les actions, avec leurs sons en dessous (réglés seulement pour cette source)
        for (String src : new String[]{Sounds.ROD, Sounds.YOU}) {
            List<String> sounds = Sounds.book == null ? List.of() : Sounds.book.soundsOf(src);
            if (sounds.isEmpty()) continue;
            rows.add(new Row(4, src, null, null, src));
            addByAction(rows, src, sounds, false, null);
        }
        rows.add(new Row(0, Lang.t("Sons globaux (coupés partout)"), null, null));
        for (fr.rate.core.FishingSounds.Known k : fr.rate.core.FishingSounds.BASICS) {
            long n = Sounds.book == null || Sounds.book.get(k.id()) == null ? 0 : Sounds.book.get(k.id()).count;
            rows.add(new Row(1, k.label(), k.id(), n > 0 ? "×" + n : Lang.t("pas entendu")));
            listed.add(k.id());
        }
        List<fr.rate.core.FishingData.Location> spots = new ArrayList<>(fr.rate.core.FishingData.get().locations);
        spots.sort(java.util.Comparator.comparing(l -> !fished(l.id))); // les lieux où tu as pêché d'abord
        for (fr.rate.core.FishingData.Location l : spots) {
            List<Row> block = new ArrayList<>(), silent = new ArrayList<>();
            for (fr.rate.core.FishingData.Creature c : l.creatures) {
                List<String> sounds = Sounds.book == null ? List.of() : Sounds.book.soundsOf(c.name);
                List<Row> to = sounds.isEmpty() ? silent : block; // ceux que tu as entendus en premier
                to.add(new Row(2, c.name, sounds.isEmpty() ? "?" : null, c.rarity, c.name));
                addByAction(to, c.name, withPossible(c.name, sounds), true, null);
                listed.addAll(sounds);
            }
            rows.add(new Row(0, "Sea creatures · " + Lang.t(l.name), null, fished(l.id) || !block.isEmpty() ? null : "closed"));
            rows.addAll(block);
            rows.addAll(silent);
        }
        if (Sounds.book != null) {
            List<String> others = new ArrayList<>();
            for (String id : Sounds.book.heardIn("Fishing")) if (!listed.contains(id)) others.add(id);
            if (!others.isEmpty()) {
                rows.add(new Row(0, Lang.t("Autres sons entendus en pêchant"), null, null));
                for (String id : others) rows.add(new Row(1, SoundNames.label(id), id, "×" + Sounds.book.get(id).count));
            }
        }
        return rows;
    }

    private static long heardFrom(String id, String source) {
        SoundBook.Seen s = Sounds.book == null ? null : Sounds.book.get(id);
        return s == null || s.sources == null ? 0 : s.sources.getOrDefault(source, 0L);
    }

    private static boolean fished(String place) {
        RateConfig.Activity a = cfg().activity(place);
        return a != null && RateScreen.hasData(a);
    }

    private static final Map<String, List<String>> POSSIBLE = new java.util.HashMap<>();

    /** Sons entendus, puis ceux que ce mob peut faire et que tu n'as pas encore entendus. */
    private static List<String> withPossible(String mob, List<String> heard) {
        List<String> out = new ArrayList<>(heard);
        List<String> all = POSSIBLE.computeIfAbsent(mob + "|" + cfg().mobTypes.get(mob), k -> fr.rate.core.MobSounds.of(cfg(), mob, Sounds.registry()));
        for (String id : all) if (!out.contains(id)) out.add(id);
        return out;
    }

    /** Lieux d'une activité, puis qui fait les sons (toi, un mob, les blocs…), puis l'action. */
    private List<Row> activityRows() {
        List<Row> rows = new ArrayList<>();
        if (Sounds.book == null) return rows;
        for (String place : Sounds.book.places(activity)) {
            String zone = fr.rate.core.SoundPlace.zoneOf(place);
            rows.add(new Row(0, zone.isEmpty() ? Lang.t(activity) : zone, null, null));
            rows.add(new Row(6, Lang.t("Tous les sons de ce lieu"), null, null, fr.rate.core.SoundPlace.scope(place, null)));
            for (Map.Entry<String, Map<String, Long>> e : Sounds.book.inPlace(place).entrySet()) {
                String scope = fr.rate.core.SoundPlace.scope(place, e.getKey());
                int cut = 0;
                for (String id : e.getValue().keySet()) if (silent(id, scope)) cut++;
                rows.add(new Row(4, fr.rate.core.SoundPlace.sourceName(e.getKey()), null, cut == 0 ? null : cut + "/" + e.getValue().size(), scope));
                boolean mob = !e.getKey().startsWith(fr.rate.core.SoundPlace.FAMILY) && !e.getKey().equals(Sounds.YOU) && !e.getKey().equals(Sounds.ROD);
                addByAction(rows, scope, mob ? withPossible(e.getKey(), new ArrayList<>(e.getValue().keySet())) : new ArrayList<>(e.getValue().keySet()), mob, e.getValue());
            }
        }
        return rows;
    }

    /** Des sons coupés « partout » manquent aussi dans cette activité : le dire, et pouvoir les rallumer ici. @return hauteur prise */
    private int everywhereBar(GuiGraphicsExtractor g, int x, int y, int w) {
        if (activity.equals(fr.rate.core.SoundPlace.FISHING) || Sounds.book == null) return 0;
        boolean free = cfg().soundFree.contains(activity);
        java.util.Set<String> cut = new java.util.HashSet<>();
        for (String place : Sounds.book.places(activity)) for (Map<String, Long> m : Sounds.book.inPlace(place).values()) for (String id : m.keySet()) {
            RateConfig.SoundRule r = cfg().soundRules.get(id);
            if (r != null && "MUTE".equals(r.mode)) cut.add(id);
        }
        if (cut.isEmpty()) return 0;
        String b = free ? Lang.t("Recouper") : Lang.t("Rallumer ici");
        int bw = font.width(b) + 14;
        String t = cut.size() + (free ? Lang.t(" sons coupés partout, mais rallumés ici") : Lang.t(" sons sont muets : tu les as coupés partout"));
        g.text(font, Ui.ellipsis(font, t, w - bw - 8), x + 2, y + 4, free ? Ui.FAINT : Ui.ACCENT, false);
        ui.button(x + w - bw, y, bw, 15, b, !free, () -> {
            if (!cfg().soundFree.remove(activity)) cfg().soundFree.add(activity);
        });
        return 18;
    }

    /** Les activités où au moins un son a été entendu, sur une ou deux lignes. @return hauteur prise */
    private int chips(GuiGraphicsExtractor g, int x, int y, int w) {
        int cx = x, cy = y;
        for (String a : fr.rate.core.SoundPlace.ORDER) {
            if (!a.equals(fr.rate.core.SoundPlace.FISHING) && !a.equals(activity) && (Sounds.book == null || Sounds.book.places(a).isEmpty())) continue;
            String t = Lang.t(a);
            int cw = font.width(t) + 10;
            if (cx + cw > x + w) {
                cx = x;
                cy += 16;
            }
            ui.button(cx, cy, cw, 14, t, a.equals(activity), () -> {
                activity = a;
                leftScroll = 0;
                selSound = null;
            });
            cx += cw + 3;
        }
        return cy + 16 - y;
    }

    /** Ajoute les sons d'une source regroupés par action : une ligne d'action (kind 5), puis ses sons. */
    private static void addByAction(List<Row> rows, String source, List<String> sounds, boolean creature, Map<String, Long> counts) {
        java.util.Map<String, List<String>> byAction = new java.util.LinkedHashMap<>();
        for (String a : fr.rate.core.SoundActions.ORDER) byAction.put(a, new ArrayList<>());
        for (String id : sounds) byAction.get(fr.rate.core.SoundActions.actionOf(id, creature)).add(id);
        for (java.util.Map.Entry<String, List<String>> e : byAction.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            String action = creature && e.getKey().equals("Dégâts") ? Lang.t("Blessée") : e.getKey();
            rows.add(new Row(5, action, String.join("\n", e.getValue()), null, source));
            for (String id : e.getValue()) {
                long n = counts != null ? counts.getOrDefault(id, 0L) : heardFrom(id, source);
                rows.add(new Row(1, SoundNames.label(id), id, n > 0 ? "×" + n : Lang.t("pas entendu"), source));
            }
        }
    }

    private void drawFishing(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        String q = search.trim().toLowerCase(Locale.ROOT);
        List<Row> all = activity.equals(fr.rate.core.SoundPlace.FISHING) ? fishingRows() : activityRows();
        List<Row> filtered = filter(all, q);
        // pendant une recherche, tout est déplié pour voir les résultats
        List<Row> rows = q.isEmpty() ? collapse(filtered) : filtered;
        int barW = w - 12 - 152;
        searchBar(g, x + 6, y + 6, barW, Lang.t("Chercher : mob, lieu, son…"));
        if (!q.isEmpty()) { // actions groupées sur les résultats
            ui.button(x + w - 152, y + 6, 72, 16, Lang.t("Tout couper"), false, () -> bulk(filtered, true));
            ui.button(x + w - 77, y + 6, 71, 16, Lang.t("Tout activer"), false, () -> bulk(filtered, false));
        } else {
            ui.button(x + w - 152, y + 6, 72, 16, Lang.t("Tout déplier"), false, () -> setAllOpen(all, true));
            ui.button(x + w - 77, y + 6, 71, 16, Lang.t("Tout replier"), false, () -> setAllOpen(all, false));
        }
        int chipH = chips(g, x + 6, y + 26, w - 12);
        chipH += everywhereBar(g, x + 6, y + 26 + chipH, w - 12);
        if (q.isEmpty()) {
            if (rows.isEmpty()) g.text(font, Ui.ellipsis(font, Lang.t("Les sons s'ajoutent tout seuls quand tu les entends."), w - 16), x + 8, y + 30 + chipH, Ui.FAINT, false);
        } else if (rows.isEmpty()) {
            g.text(font, Lang.t("Aucun son ne correspond à « ") + search.trim() + " »", x + 8, y + 30 + chipH, Ui.FAINT, false);
        }
        listX = x;
        listY = y + 27 + chipH;
        listW = w;
        listH = h - 31 - chipH;
        int rowH = 14;
        int visible = Math.max(1, listH / rowH);
        leftScroll = Math.max(0, Math.min(leftScroll, Math.max(0, rows.size() - visible)));
        int ry = listY;
        for (int i = leftScroll; i < rows.size() && ry + rowH <= listY + listH; i++) {
            Row r = rows.get(i);
            switch (r.kind()) {
                case 0 -> {
                    boolean open = !q.isEmpty() || isOpen(r);
                    g.text(font, (open ? "▾ " : "▸ ") + "§l" + r.text(), x + 6, ry + 4, Ui.ACCENT, false);
                    if (q.isEmpty()) ui.area(x + 3, ry, w - 6, rowH, () -> toggleOpen(r));
                }
                case 2, 4 -> {
                    sourceHeader(g, x, ry, w, r, r.kind() == 4 ? 0xFFFFFFFF : rarityColor(r.sub()), !q.isEmpty() || isOpen(r));
                    if (q.isEmpty()) ui.area(x + 3, ry, w - 160, rowH, () -> toggleOpen(r));
                }
                case 5 -> {
                    actionHeader(g, x, ry, w, r, !q.isEmpty() || isOpen(r));
                    if (q.isEmpty()) ui.area(x + 3, ry, w - 100, rowH, () -> toggleOpen(r));
                }
                case 6 -> placeToggle(g, x, ry, w, r);
                case 3 -> g.text(font, Ui.ellipsis(font, r.text(), w - 24), x + 14, ry + 3, Ui.FAINT, false);
                default -> soundRow(g, x, ry, w, rowH, r.id(), r.text(), r.sub(), r.scope());
            }
            ry += rowH;
        }
        scrollbar(g, x + w - 4, listY, listH, leftScroll, visible, rows.size());
    }

    // ---- menus repliables : sections ouvertes par défaut, sources et actions fermées par défaut

    private static String foldKey(Row r) {
        return switch (r.kind()) {
            case 0 -> "s:" + r.text();
            case 2, 4 -> "h:" + r.scope();
            case 5 -> "a:" + r.scope() + "|" + r.text();
            default -> null;
        };
    }

    private static boolean defaultOpen(Row r) {
        return r.kind() == 0 && !"closed".equals(r.sub());
    }

    private static boolean isOpen(Row r) {
        String k = foldKey(r);
        return k == null || (defaultOpen(r) != cfg().soundUiToggled.contains(k));
    }

    private static void toggleOpen(Row r) {
        String k = foldKey(r);
        if (k != null && !cfg().soundUiToggled.remove(k)) cfg().soundUiToggled.add(k);
    }

    private static void setAllOpen(List<Row> rows, boolean open) {
        for (Row r : rows) {
            String k = foldKey(r);
            if (k == null) continue;
            if (open == defaultOpen(r)) cfg().soundUiToggled.remove(k);
            else cfg().soundUiToggled.add(k);
        }
    }

    /** Cache le contenu des menus repliés (section > source > action > sons). */
    private static List<Row> collapse(List<Row> rows) {
        List<Row> out = new ArrayList<>();
        boolean sectionClosed = false, headerClosed = false, actionClosed = false;
        for (Row r : rows) {
            switch (r.kind()) {
                case 0 -> {
                    out.add(r);
                    sectionClosed = !isOpen(r);
                    headerClosed = false;
                    actionClosed = false;
                }
                case 2, 4 -> {
                    if (!sectionClosed) out.add(r);
                    headerClosed = !isOpen(r);
                    actionClosed = false;
                }
                case 5 -> {
                    if (!sectionClosed && !headerClosed) out.add(r);
                    actionClosed = !isOpen(r);
                }
                case 1 -> {
                    if (!sectionClosed && !(r.scope() != null && (headerClosed || actionClosed))) out.add(r);
                }
                default -> {
                    if (!sectionClosed && !headerClosed) out.add(r);
                }
            }
        }
        return out;
    }

    /** Coupe (ou réactive) tous les sons affichés, chacun pour sa source (créature, ta canne…). */
    private void bulk(List<Row> rows, boolean mute) {
        // les sons « globaux » (coupés partout) ne sont touchés que s'il n'y a rien d'autre dans les résultats
        boolean anyScoped = rows.stream().anyMatch(r -> r.kind() == 1 && r.scope() != null);
        int n = 0;
        for (Row r : rows) {
            if (r.kind() != 1 || (anyScoped && r.scope() == null)) continue;
            editRule(r.id(), r.scope()).mode = mute ? "MUTE" : "NORMAL";
            n++;
        }
        toast(n + Lang.t(" son(s) ") + (mute ? Lang.t("coupé(s)") : Lang.t("réactivé(s)")));
    }

    /** Titre d'une source (créature, ta canne) avec l'interrupteur « tous ses sons ». */
    private void sourceHeader(GuiGraphicsExtractor g, int x, int ry, int w, Row r, int color, boolean open) {
        String source = r.scope();
        boolean off = Boolean.TRUE.equals(cfg().mutedSources.get(source));
        if (ui.hover(x + 3, ry, w - 160, 14)) Ui.round(g, x + 3, ry, w - 6, 13, Ui.CARD_HOVER);
        g.text(font, (open ? "▾ " : "▸ ") + Lang.t(r.text()), x + 10, ry + 3, off ? Ui.MUTED : color, false);
        String all = off ? Lang.t("§ctous ses sons coupés") : "?".equals(r.id()) ? Lang.t("§8pas encore entendu") : r.kind() == 4 && r.sub() != null ? "§6" + r.sub() + Lang.t(" coupés") : Lang.t("§8tous ses sons");
        g.text(font, all, x + w - 40 - font.width(all), ry + 3, Ui.FAINT, false);
        ui.toggle(x + w - 34, ry, 26, "", !off, () -> {
            if (off) cfg().mutedSources.remove(source);
            else cfg().mutedSources.put(source, true);
        });
    }

    /** Interrupteur de tout un lieu. */
    private void placeToggle(GuiGraphicsExtractor g, int x, int ry, int w, Row r) {
        boolean off = Boolean.TRUE.equals(cfg().mutedSources.get(r.scope()));
        g.text(font, r.text(), x + 14, ry + 3, off ? Ui.BAD : Ui.FAINT, false);
        ui.toggle(x + w - 34, ry, 26, "", !off, () -> {
            if (off) cfg().mutedSources.remove(r.scope());
            else cfg().mutedSources.put(r.scope(), true);
        });
    }

    /** Ligne d'action (« Attaques », « Lancer de la canne »…) avec un interrupteur pour tous ses sons. */
    private void actionHeader(GuiGraphicsExtractor g, int x, int ry, int w, Row r, boolean open) {
        String[] ids = r.id().split("\n");
        boolean allMuted = true;
        for (String id : ids) {
            if (!silent(id, r.scope())) allMuted = false;
        }
        if (ui.hover(x + 3, ry, w - 100, 14)) Ui.round(g, x + 3, ry, w - 6, 13, Ui.CARD_HOVER);
        g.text(font, (open ? "▾ " : "▸ ") + Lang.t(r.text()), x + 22, ry + 3, allMuted ? Ui.MUTED : 0xFFC8D0E0, false);
        String count = "§8" + ids.length + Lang.t(" son") + (ids.length > 1 ? "s" : "");
        g.text(font, count, x + w - 40 - font.width(count), ry + 3, Ui.FAINT, false);
        final boolean muteAll = !allMuted;
        ui.toggle(x + w - 34, ry, 26, "", !allMuted, () -> {
            for (String id : ids) editRule(id, r.scope()).mode = muteAll ? "MUTE" : "NORMAL";
        });
    }

    private static RateConfig.SoundRule ruleOf(String id, String scope) {
        return scope == null ? cfg().soundRules.get(id) : cfg().sourceRules.get(scope + "|" + id);
    }

    /** Muet pour de vrai : coupé ici, ou coupé partout et pas rallumé ici. */
    private static boolean silent(String id, String scope) {
        RateConfig.SoundRule r = ruleOf(id, scope);
        if (r != null) return "MUTE".equals(r.mode);
        String place = fr.rate.core.SoundPlace.placeOf(scope);
        return place != null && cfg().mutedEverywhere(id, place);
    }

    private static RateConfig.SoundRule editRule(String id, String scope) {
        return scope == null ? cfg().soundRules.computeIfAbsent(id, k -> new RateConfig.SoundRule())
                : cfg().sourceRules.computeIfAbsent(scope + "|" + id, k -> new RateConfig.SoundRule());
    }

    /** Ligne d'un son : pastille d'état, libellé, détail, interrupteur actif / coupé (pour cette source si scope). */
    private void soundRow(GuiGraphicsExtractor g, int x, int ry, int w, int rowH, String id, String label, String sub, String scope) {
        RateConfig.SoundRule r = ruleOf(id, scope);
        boolean muted = silent(id, scope);
        boolean sel = id.equals(selSound) && java.util.Objects.equals(scope, selScope);
        if (sel) Ui.round(g, x + 3, ry, w - 6, rowH - 1, Ui.ACCENT_BG);
        else if (ui.hover(x + 3, ry, w - 40, rowH)) Ui.round(g, x + 3, ry, w - 6, rowH - 1, Ui.CARD_HOVER);
        ui.area(x + 3, ry, w - 40, rowH, () -> {
            selSound = id;
            selScope = scope;
            chooserScroll = 0;
        });
        int dot = muted ? Ui.BAD : r == null || r.isDefault() ? 0xFF5A6275 : "REPLACE".equals(r.mode) ? Ui.ACCENT : Ui.CYAN;
        int ind = scope != null ? 12 : 0; // sons rangés sous une action : un cran plus à droite
        Ui.round(g, x + 18 + ind, ry + 4, 5, 5, dot);
        String detail = sub == null ? "" : "§8" + sub;
        int dw = font.width(detail);
        g.text(font, Ui.ellipsis(font, label, w - 80 - dw - ind), x + 28 + ind, ry + 3, muted ? Ui.MUTED : sel ? Ui.ACCENT : Ui.TEXT, false);
        g.text(font, detail, x + w - 40 - dw, ry + 3, Ui.FAINT, false);
        ui.toggle(x + w - 34, ry, 26, "", !muted, () -> {
            editRule(id, scope).mode = muted ? "NORMAL" : "MUTE";
        });
    }

    private static int rarityColor(String rarity) {
        return switch (rarity == null ? "" : rarity) {
            case "UNCOMMON" -> 0xFF55FF55;
            case "RARE" -> 0xFF7F8CFF;
            case "EPIC" -> 0xFFAA00AA;
            case "LEGENDARY" -> 0xFFFFAA00;
            case "MYTHIC" -> 0xFFFF55FF;
            default -> 0xFFFFFFFF;
        };
    }

    // ------------------------------------------------------------------ alertes

    private void drawAlerts(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        Ui.card(g, x, y, w, h);
        String q = search.trim().toLowerCase(Locale.ROOT);
        searchBar(g, x + 6, y + 6, w - 12, Lang.t("Chercher une alerte (double hook, mythique, boss…)"));
        listX = x;
        listY = y + 26;
        listW = w;
        listH = h - 30;
        int rowH = 15;
        List<Object> rows = new ArrayList<>(); // String = titre de groupe, Def = alerte
        String grp = null;
        for (Alerts.Def d : Alerts.ALL) {
            RateConfig.Alert al = Alerts.of(cfg(), d.key());
            if (!q.isEmpty() && !matches(q, d.label(), Lang.t(d.label()), d.group(), d.key(), al.sound)) continue;
            if (!d.group().equals(grp)) rows.add(grp = d.group());
            rows.add(d);
        }
        int visible = Math.max(1, listH / rowH);
        leftScroll = Math.max(0, Math.min(leftScroll, Math.max(0, rows.size() - visible)));
        int ry = listY;
        for (int i = leftScroll; i < rows.size() && ry + rowH <= listY + listH; i++) {
            Object o = rows.get(i);
            if (o instanceof String title) {
                g.text(font, "§l" + title, x + 8, ry + 4, Ui.ACCENT, false);
            } else {
                Alerts.Def d = (Alerts.Def) o;
                RateConfig.Alert a = Alerts.of(cfg(), d.key());
                boolean sel = d.key().equals(selAlert);
                if (sel) Ui.round(g, x + 3, ry, w - 6, rowH - 1, Ui.ACCENT_BG);
                else if (ui.hover(x + 3, ry, w - 6, rowH)) Ui.round(g, x + 3, ry, w - 6, rowH - 1, Ui.CARD_HOVER);
                ui.area(x + 3, ry, w - 40, rowH, () -> {
                    selAlert = d.key();
                    chooserScroll = 0;
                });
                g.text(font, Ui.ellipsis(font, d.label(), w / 2 - 20), x + 14, ry + 4, a.enabled ? Ui.TEXT : Ui.MUTED, false);
                String snd = Ui.ellipsis(font, Sounds.label(a.sound), w / 2 - 40);
                g.text(font, snd, x + w / 2, ry + 4, a.enabled ? Ui.FAINT : 0xFF3A4152, false);
                ui.toggle(x + w - 34, ry, 26, "", a.enabled, () -> a.enabled = !a.enabled);
            }
            ry += rowH;
        }
        scrollbar(g, x + w - 4, listY, listH, leftScroll, visible, rows.size());
    }

    private void editAlert(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        Alerts.Def d = Alerts.def(selAlert);
        if (d == null) return;
        RateConfig.Alert a = Alerts.of(cfg(), d.key());
        g.text(font, "§l" + Lang.t(d.label()), x + 8, y + 6, Ui.TEXT, false);
        g.text(font, Lang.t(d.group()), x + 12 + font.width("§l" + Lang.t(d.label())), y + 6, Ui.FAINT, false);
        int ry = y + 20;
        ui.toggle(x + 8, ry, w - 16, Lang.t("Alerte activée"), a.enabled, () -> a.enabled = !a.enabled);
        ry += 18;
        ry = volumePitch(g, x, ry, w, () -> a.volume, v -> a.volume = v, () -> a.pitch, p -> a.pitch = p);
        ui.button(x + 8, ry, 90, 15, Lang.t("▶ Tester"), false, () -> Sounds.play(a.sound, a.volume, a.pitch));
        g.text(font, Lang.t("§7Son : §f") + Ui.ellipsis(font, Sounds.label(a.sound), w - 150), x + 104, ry + 4, Ui.TEXT, false);
        ry += 20;
        chooser(g, x, ry, w, y + h - ry, a.sound, s -> a.sound = s);
    }

    // ------------------------------------------------------------------ sons du jeu

    private void drawGameSounds(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        Ui.card(g, x, y, w, h);
        // recherche
        searchBar(g, x + 6, y + 6, w - 12, Lang.t("Rechercher un son ou un lieu…"));

        // à quoi sert cet onglet, et le tri par famille
        g.text(font, Ui.ellipsis(font, Lang.t("§8Tous les sons entendus en jeu : coupe ou remplace ceux qui te gênent, partout."), w - 16), x + 8, y + 26, Ui.FAINT, false);
        String[] fams = {null, SoundNames.MOB, SoundNames.YOU, SoundNames.BLOCK, SoundNames.OTHER};
        String[] famNames = {Lang.t("Tous"), "Mobs", Lang.t("Toi"), Lang.t("Blocs"), Lang.t("Autres")};
        boolean sure = System.currentTimeMillis() < clearConfirm;
        String wipe = sure ? Lang.t("§cConfirmer ?") : Lang.t("Vider la liste");
        int ww = font.width(wipe) + 12;
        ui.segmented(x + 6, y + 38, w - 16 - ww, famNames, java.util.Arrays.asList(fams).indexOf(family), i -> {
            family = fams[i];
            leftScroll = 0;
        });
        ui.button(x + w - 6 - ww, y + 38, ww, 16, wipe, false, () -> { // les réglages (coupé, remplacé) sont gardés
            if (System.currentTimeMillis() < clearConfirm && Sounds.book != null) {
                Sounds.book.clear();
                selSound = null;
                clearConfirm = 0;
            } else {
                clearConfirm = System.currentTimeMillis() + 3000;
            }
        });

        // derniers sons entendus
        int ry = y + 60;
        g.text(font, Lang.t("Derniers sons :"), x + 8, ry, Ui.FAINT, false);
        int cx = x + 12 + font.width(Lang.t("Derniers sons :"));
        if (Sounds.book != null) {
            for (SoundBook.Recent r : Sounds.book.recent(6)) {
                String lab = Ui.ellipsis(font, SoundNames.label(r.id()), 130);
                int cw = font.width(lab) + 8;
                if (cx + cw > x + w - 6) break;
                ui.button(cx, ry - 3, cw, 13, lab, r.id().equals(selSound), () -> {
                    selSound = r.id();
                    selScope = null;
                    chooserScroll = 0;
                });
                cx += cw + 3;
            }
        }
        ry += 14;
        g.fill(x + 6, ry, x + w - 6, ry + 1, Ui.BORDER);
        ry += 3;

        List<String> ids = Sounds.book == null ? List.of() : Sounds.book.ids();
        String q = search.trim().toLowerCase(Locale.ROOT);
        List<String> shown = new ArrayList<>();
        for (String id : ids) {
            if (family != null && !family.equals(SoundNames.family(id))) continue;
            if (q.isEmpty() || id.toLowerCase(Locale.ROOT).contains(q) || SoundNames.label(id).toLowerCase(Locale.ROOT).contains(q) || place(id).toLowerCase(Locale.ROOT).contains(q)) shown.add(id);
        }
        listX = x;
        listY = ry;
        listW = w;
        listH = y + h - 4 - ry;
        int rowH = 14;
        if (shown.isEmpty()) {
            g.text(font, ids.isEmpty() ? Lang.t("Joue un peu : chaque son entendu apparaîtra ici.") : Lang.t("Aucun son ne correspond."), x + 8, ry + 6, Ui.FAINT, false);
            return;
        }
        int visible = Math.max(1, listH / rowH);
        leftScroll = Math.max(0, Math.min(leftScroll, Math.max(0, shown.size() - visible)));
        for (int i = leftScroll; i < shown.size() && ry + rowH <= listY + listH; i++) {
            String id = shown.get(i);
            SoundBook.Seen s = Sounds.book.get(id);
            RateConfig.SoundRule r = cfg().soundRules.get(id);
            boolean sel = id.equals(selSound);
            if (sel) Ui.round(g, x + 3, ry, w - 6, rowH - 1, Ui.ACCENT_BG);
            else if (ui.hover(x + 3, ry, w - 6, rowH)) Ui.round(g, x + 3, ry, w - 6, rowH - 1, Ui.CARD_HOVER);
            ui.area(x + 3, ry, w - 56, rowH, () -> {
                selSound = id;
                selScope = null;
                chooserScroll = 0;
            });
            int dot = r == null || r.isDefault() ? 0xFF5A6275 : "MUTE".equals(r.mode) ? Ui.BAD : "REPLACE".equals(r.mode) ? Ui.ACCENT : Ui.CYAN;
            Ui.round(g, x + 8, ry + 4, 5, 5, dot);
            String count = "×" + (s == null ? 0 : s.count);
            String pl = Ui.ellipsis(font, place(id), w / 3);
            int right = font.width(count) + font.width(pl) + 14;
            boolean muted = r != null && "MUTE".equals(r.mode);
            g.text(font, Ui.ellipsis(font, SoundNames.label(id), w - 72 - right), x + 18, ry + 3, sel ? Ui.ACCENT : muted ? Ui.MUTED : Ui.TEXT, false);
            Ui.right(g, font, "§8" + pl + " §7" + count, x + w - 56, ry + 3, Ui.MUTED);
            ui.link(x + w - 49, ry + 3, "▶", Ui.MUTED, () -> Sounds.play(id, 100, 100)); // l'écouter pour savoir ce que c'est
            ui.toggle(x + w - 34, ry, 26, "", !muted, () -> {
                RateConfig.SoundRule rule = editRule(id, null);
                rule.mode = "MUTE".equals(rule.mode) ? "NORMAL" : "MUTE";
            });
            ry += rowH;
        }
        scrollbar(g, x + w - 4, listY, listH, leftScroll, visible, shown.size());
    }

    private static String place(String id) {
        return Sounds.book == null ? "" : Lang.t(Sounds.book.mainPlace(id));
    }

    private void editSound(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        if (selSound == null || Sounds.book == null) {
            g.text(font, Lang.t("Choisis un son à gauche."), x + 8, y + 8, Ui.FAINT, false);
            g.text(font, Lang.t("§8Astuce : fais l'action en jeu, puis prends-le"), x + 8, y + 22, Ui.FAINT, false);
            g.text(font, Lang.t("§8dans « Derniers sons »."), x + 8, y + 32, Ui.FAINT, false);
            g.text(font, Lang.t("§8● normal  §c● coupé  §6● remplacé  §b● volume/hauteur"), x + 8, y + 50, Ui.FAINT, false);
            return;
        }
        SoundBook.Seen s = Sounds.book.get(selSound);
        if (s == null) s = new SoundBook.Seen();
        if (tab == 2) selScope = null; // l'onglet « Sons du jeu » règle les sons partout
        final String scope = selScope;
        // la règle n'est enregistrée que si tu changes quelque chose : juste regarder un son ne le rallume pas
        RateConfig.SoundRule kept = ruleOf(selSound, scope), r = kept != null ? kept : new RateConfig.SoundRule();
        if (kept == null && silent(selSound, scope)) r.mode = "MUTE";
        final String id = selSound;
        Runnable keep = () -> {
            if (scope == null) cfg().soundRules.put(id, r);
            else cfg().sourceRules.put(scope + "|" + id, r);
        };
        String known = fr.rate.core.FishingSounds.labelOf(selSound);
        String title = "§l" + (known != null ? Lang.t(known) : SoundNames.label(selSound)) + (scope != null ? Lang.t(" §r§6· seulement ") + fr.rate.core.SoundPlace.scopeName(scope) : Lang.t(" §r§8· partout"));
        g.text(font, Ui.ellipsis(font, title, w - 16), x + 8, y + 6, Ui.TEXT, false);
        String info = s.count == 0 ? "§8" + Sounds.label(selSound) + Lang.t(" · pas encore entendu")
                : "§8" + Sounds.label(selSound) + " · " + (s.category == null ? "?" : s.category) + Lang.t(" · entendu ") + s.count
                + Lang.t(" fois · dernier ") + fr.rate.core.Stats.date(s.last).substring(6);
        g.text(font, Ui.ellipsis(font, info, w - 16), x + 8, y + 17, Ui.FAINT, false);
        int ry = y + 30;
        if (s.sources != null && !s.sources.isEmpty()) {
            List<Map.Entry<String, Long>> src = new ArrayList<>(s.sources.entrySet());
            src.sort((p, o) -> Long.compare(o.getValue(), p.getValue()));
            StringBuilder sb = new StringBuilder(Lang.t("§7Fait par : "));
            for (int i = 0; i < Math.min(4, src.size()); i++) sb.append(i > 0 ? "§7, " : "").append("§f").append(src.get(i).getKey()).append(" §8×").append(src.get(i).getValue());
            g.text(font, Ui.ellipsis(font, sb.toString(), w - 16), x + 8, ry, Ui.TEXT, false);
            ry += 12;
        }
        g.text(font, Lang.t("Où :"), x + 8, ry, Ui.MUTED, false);
        int wx = x + 30;
        List<Map.Entry<String, Long>> places = new ArrayList<>(s.where.entrySet());
        places.sort((p, o) -> Long.compare(o.getValue(), p.getValue()));
        for (int i = 0; i < Math.min(3, places.size()); i++) {
            String t = Ui.ellipsis(font, places.get(i).getKey(), 110) + " §8×" + places.get(i).getValue();
            if (wx + font.width(t) > x + w - 6) break;
            g.text(font, t, wx, ry, Ui.TEXT, false);
            wx += font.width(t) + 10;
        }
        ry += 14;

        String[] modes = {"NORMAL", "MUTE", "REPLACE"};
        int msel = Math.max(0, java.util.Arrays.asList(modes).indexOf(r.mode));
        ui.segmented(x + 8, ry, Math.min(w - 16, 240), new String[]{"Normal", Lang.t("Couper"), Lang.t("Remplacer")}, msel, i -> {
            r.mode = modes[i];
            keep.run();
            if (i == 2 && r.sound == null) r.sound = Alerts.PRESETS.get(0);
        });
        ry += 22;
        if (!"MUTE".equals(r.mode)) {
            ry = volumePitch(g, x, ry, w, () -> r.volume, v -> {
                r.volume = v;
                keep.run();
            }, () -> r.pitch, p -> {
                r.pitch = p;
                keep.run();
            });
        }
        ui.button(x + 8, ry, 90, 15, "▶ Original", false, () -> Sounds.play(selSound, 100, 100));
        ui.button(x + 102, ry, 90, 15, Lang.t("▶ Résultat"), false, () -> {
            if ("MUTE".equals(r.mode)) return;
            Sounds.play("REPLACE".equals(r.mode) ? r.sound : selSound, r.volume, r.pitch);
        });
        ui.button(x + w - 70, ry, 62, 15, Lang.t("Réinitialiser"), false, () -> {
            if (scope == null) cfg().soundRules.remove(selSound);
            else cfg().sourceRules.remove(scope + "|" + selSound);
        });
        ry += 20;
        if ("REPLACE".equals(r.mode)) {
            g.text(font, Lang.t("§7Remplacé par : §f") + Ui.ellipsis(font, Sounds.label(r.sound), w - 110), x + 8, ry, Ui.TEXT, false);
            ry += 12;
            chooser(g, x, ry, w, y + h - ry, r.sound, snd -> r.sound = snd);
        } else if ("MUTE".equals(r.mode)) {
            g.text(font, kept == null ? Lang.t("§6Coupé partout. « Normal » le rallume ici.") : Lang.t("§cCe son ne sera plus joué."), x + 8, ry, Ui.BAD, false);
        } else if (r.volume != 100 || r.pitch != 100) {
            g.text(font, Lang.t("§8Le son réglé est joué sans position (comme un son d'interface)."), x + 8, ry, Ui.FAINT, false);
        }
    }

    // ------------------------------------------------------------------ éléments communs

    private int volumePitch(GuiGraphicsExtractor g, int x, int y, int w, java.util.function.IntSupplier vol, java.util.function.IntConsumer setVol,
                            java.util.function.IntSupplier pitch, java.util.function.IntConsumer setPitch) {
        g.text(font, "Volume", x + 8, y + 4, Ui.TEXT, false);
        String v = vol.getAsInt() + " %";
        ui.icon(x + w / 2 - 60, y, "−", () -> setVol.accept(Math.max(0, vol.getAsInt() - 10)));
        g.text(font, v, x + w / 2 - 30 - font.width(v) / 2, y + 4, Ui.TEXT, false);
        ui.icon(x + w / 2 - 16, y, "+", () -> setVol.accept(Math.min(200, vol.getAsInt() + 10)));
        int px = x + w / 2 + 6;
        g.text(font, Lang.t("Hauteur"), px, y + 4, Ui.TEXT, false);
        String p = pitch.getAsInt() + " %";
        ui.icon(x + w - 76, y, "−", () -> setPitch.accept(Math.max(50, pitch.getAsInt() - 10)));
        g.text(font, p, x + w - 46 - font.width(p) / 2, y + 4, Ui.TEXT, false);
        ui.icon(x + w - 24, y, "+", () -> setPitch.accept(Math.min(200, pitch.getAsInt() + 10)));
        return y + 22;
    }

    /** Liste des sons à choisir : sons Minecraft, fichiers importés, sons déjà entendus en jeu. */
    private void chooser(GuiGraphicsExtractor g, int x, int y, int w, int h, String current, java.util.function.Consumer<String> pick) {
        if (h < 40) return;
        ui.segmented(x + 8, y, w - 16, new String[]{"Minecraft", Lang.t("Mes fichiers"), Lang.t("Entendus")}, chooserTab, i -> {
            chooserTab = i;
            chooserScroll = 0;
        });
        int ly = y + 20;
        List<String> options = switch (chooserTab) {
            case 1 -> files;
            case 2 -> Sounds.book == null ? List.of() : Sounds.book.ids();
            default -> Alerts.PRESETS;
        };
        if (chooserTab == 1) {
            ui.button(x + 8, ly, 110, 14, Lang.t("Ouvrir le dossier"), false, () -> {
                if (!Sounds.openFolder()) toast(Lang.t("Dossier : config/rate/sounds"));
            });
            ui.button(x + 122, ly, 70, 14, Lang.t("Recharger"), false, () -> {
                files = Sounds.files();
                FilePlayer.clearCache();
                toast(files.size() + Lang.t(" fichier(s) trouvé(s)"));
            });
            ly += 18;
            if (options.isEmpty()) {
                g.text(font, Lang.t("§8Mets des fichiers .ogg ou .wav dans"), x + 8, ly + 2, Ui.FAINT, false);
                g.text(font, Lang.t("§8config/rate/sounds puis « Recharger »."), x + 8, ly + 12, Ui.FAINT, false);
                return;
            }
        }
        chX = x;
        chY = ly;
        chW = w;
        chH = y + h - 6 - ly;
        int rowH = 13;
        int visible = Math.max(1, chH / rowH);
        chooserScroll = Math.max(0, Math.min(chooserScroll, Math.max(0, options.size() - visible)));
        int ry = ly;
        for (int i = chooserScroll; i < options.size() && ry + rowH <= chY + chH; i++) {
            String o = options.get(i);
            boolean sel = o.equals(current);
            if (sel) Ui.round(g, x + 6, ry, w - 12, rowH - 1, Ui.ACCENT_BG);
            else if (ui.hover(x + 6, ry, w - 30, rowH)) Ui.round(g, x + 6, ry, w - 12, rowH - 1, Ui.CARD_HOVER);
            ui.area(x + 6, ry, w - 32, rowH, () -> pick.accept(o));
            g.text(font, Ui.ellipsis(font, Sounds.label(o), w - 44), x + 10, ry + 2, sel ? Ui.ACCENT : Ui.TEXT, false);
            ui.link(x + w - 20, ry + 2, "▶", Ui.MUTED, () -> Sounds.play(o, 100, 100));
            ry += rowH;
        }
        scrollbar(g, x + w - 4, chY, chH, chooserScroll, visible, options.size());
    }

    private static void scrollbar(GuiGraphicsExtractor g, int x, int y, int h, int scroll, int visible, int total) {
        if (total <= visible) return;
        int thumb = Math.max(10, h * visible / total);
        int ty = y + (h - thumb) * scroll / Math.max(1, total - visible);
        Ui.round(g, x, ty, 3, thumb, Ui.BORDER_HOVER);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = scrollY > 0 ? -3 : 3;
        if (mouseX >= chX && mouseX < chX + chW && mouseY >= chY && mouseY < chY + chH) {
            chooserScroll = Math.max(0, chooserScroll + step);
            return true;
        }
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            leftScroll = Math.max(0, leftScroll + step);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}

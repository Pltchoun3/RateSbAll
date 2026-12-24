package fr.rate;

import fr.rate.core.AllFishing;
import fr.rate.core.FishingData;
import fr.rate.core.Lang;
import fr.rate.core.MobLoot;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Spooky;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * « Mobs & loots » : toutes les sea creatures d'un lieu, de la plus rare à la plus commune. Un clic sur une créature
 * ouvre ses drops (prix et animation réglables sur place) ; sur sa ligne : visible ou non, message du chat, sons.
 * Deuxième onglet : les trésors et le reste de ce qu'on pêche.
 */
public class MobLootScreen extends BaseScreen {
    private static final int ROW = 22;
    /** Largeur des boutons au bout d'une ligne de créature. */
    private static final int VIEW_W = 122, MSG_W = 78, SOUND_W = 66;
    private static int tab = 0; // 0 = sea creatures, 1 = trésors
    private static final Set<String> OPEN = new HashSet<>();

    private String place;
    private int scroll, listX, listY, listW, listH;
    private final PriceFields fields = new PriceFields(this);

    public MobLootScreen(Screen parent, String activityId) {
        super("Rate", parent);
        place = activityId;
    }

    @Override
    protected String heading() {
        return "§7· Fishing · mobs & loots";
    }

    @Override
    protected void init() {
        fields.init(font, this::addRenderableWidget);
    }

    private static RateConfig cfg() {
        return RateMod.config;
    }

    /** Une ligne de la liste : une créature, un objet ou un titre. */
    private record Row(FishingData.Creature mob, MobLoot.Drop drop, String title, long base, boolean shared, String also) {
        Row(FishingData.Creature mob, MobLoot.Drop drop, String title, long base, boolean shared) {
            this(mob, drop, title, base, shared, "");
        }
    }

    private RateConfig.Activity activity() {
        RateConfig.Activity a = cfg().activity(place);
        return a != null && "fishing".equals(a.group) ? a : HubScreen.group("fishing").get(0);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        RateConfig.Activity a = activity();
        ui.button(x, y, 52, 16, Lang.t("◀ Retour"), false, this::onClose);
        ui.segmented(x + 58, y, 220, new String[]{"Sea creatures", Lang.t("Trésors")}, tab, i -> {
            tab = i;
            scroll = 0;
            fields.unfocus();
        });
        Ui.right(g, font, Ui.ellipsis(font, tab == 0 ? Lang.t("clic sur un mob : ses drops") : Lang.t("ce que tu pêches sans tuer de mob"), w - 290), x + w, y + 4, Ui.FAINT);

        // lieux
        List<RateConfig.Activity> spots = new ArrayList<>();
        for (String id : new String[]{AllFishing.ID, null, Spooky.ID}) {
            if (id == null) spots.addAll(HubScreen.group("fishing"));
            else if (cfg().activity(id) != null) spots.add(cfg().activity(id));
        }
        int total = 0, tx = x;
        for (RateConfig.Activity o : spots) total += font.width(o.name) + 6;
        int pad = Math.max(0, Math.min(16, (w - total) / spots.size()));
        for (RateConfig.Activity o : spots) {
            int tw = Math.min(font.width(o.name) + 5 + pad, x + w - tx);
            ui.tab(tx, y + 20, tw, o.name, o.id.equals(a.id), () -> {
                place = o.id;
                scroll = 0;
                fields.unfocus();
            });
            tx += tw + 1;
        }

        boolean spooky = Spooky.ID.equals(a.id);
        List<String> ids = new ArrayList<>();
        for (FishingData.Location l : FishingData.get().locations) if (a.virtual || l.id.equals(a.id)) ids.add(l.id);
        List<FishingData.Creature> mobs = MobLoot.creatures(ids, spooky);
        Session t = Stats.total(HubScreen.sessionsOf(List.of(a)), a.id);
        List<Row> rows = tab == 0 ? mobRows(mobs, t) : treasureRows(mobs, spooky ? List.of() : ids, t, a);

        listX = x;
        listY = y + 42;
        listW = w;
        listH = h - 42 - (tab == 0 ? 22 : 14);
        Ui.card(g, listX, listY, listW, listH);
        int right = x + w - 6;
        g.text(font, tab == 0 ? Lang.t("Créature · pêchée · % de tes SC") : Lang.t("Objet"), x + 10, listY + 5, Ui.FAINT, false);
        if (rows.stream().anyMatch(r -> r.drop() != null)) PriceFields.header(g, font, right, listY + 5);
        g.fill(x + 6, listY + 15, x + w - 6, listY + 16, Ui.BORDER);

        int visible = Math.min(PriceFields.MAX_ROWS, Math.max(1, (listH - 20) / ROW));
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));
        int ry = listY + 18;
        fields.begin();
        for (int i = scroll; i < rows.size() && i < scroll + visible; i++) {
            Row r = rows.get(i);
            if (r.mob() != null && r.drop() == null) mobRow(g, r.mob(), t, x, ry, right);
            else if (r.drop() != null) dropRow(g, r, t, a, x, ry, right);
            else g.text(font, r.title(), x + 10, ry + 8, Ui.ACCENT, false);
            ry += ROW;
        }
        fields.end();
        if (rows.size() > visible) {
            int track = listH - 22, thumb = Math.max(12, track * visible / rows.size());
            Ui.round(g, x + w - 5, listY + 18 + (track - thumb) * scroll / Math.max(1, rows.size() - visible), 3, thumb, Ui.BORDER_HOVER);
        }

        int by = y + h - 16;
        if (tab == 0) bulk(g, mobs, x, by, w);
        else g.text(font, Ui.ellipsis(font, Lang.t("« Mon prix » : tape 250k, 1.5m ou 2b (par objet). Vide = prix automatique."), w), x, y + h - 9, Ui.FAINT, false);
    }

    private static List<Row> mobRows(List<FishingData.Creature> mobs, Session t) {
        List<Row> rows = new ArrayList<>();
        for (FishingData.Creature c : mobs) {
            rows.add(new Row(c, null, null, 0, false));
            if (!OPEN.contains(c.name)) continue;
            List<MobLoot.Drop> loot = MobLoot.of(c.name);
            if (loot.isEmpty()) rows.add(new Row(null, null, Lang.t("§8     loot de ce mob pas encore connu"), 0, false));
            for (MobLoot.Drop d : loot) {
                List<FishingData.Creature> givers = MobLoot.givers(mobs, d.item());
                long base = 0;
                for (FishingData.Creature o : givers) base += t.get("mob:" + o.name);
                rows.add(new Row(c, d, null, base, givers.size() > 1));
            }
        }
        return rows;
    }

    private static List<Row> treasureRows(List<FishingData.Creature> mobs, List<String> places, Session t, RateConfig.Activity a) {
        List<Row> rows = new ArrayList<>();
        String[] names = {"§6§lOutstanding catch", "§5§lGreat catch", "§a§lGood catch", Lang.t("§f§lPrises normales"), Lang.t("§8§lDéchets")};
        Set<String> listed = new HashSet<>(); // un objet présent dans plusieurs groupes : une seule ligne, dans le plus rare
        for (int i = 0; i < names.length; i++) {
            String pool = MobLoot.POOLS.get(i);
            List<String> items = MobLoot.treasure(places, pool);
            items.removeIf(listed::contains);
            if (items.isEmpty()) continue;
            listed.addAll(items);
            long n = t.get("treasure:" + pool);
            rows.add(new Row(null, null, names[i] + (n > 0 ? " §r§8×" + n : ""), 0, false));
            for (String it : items) {
                List<String> also = new ArrayList<>();
                for (int j = i + 1; j < names.length; j++) {
                    if (MobLoot.treasure(places, MobLoot.POOLS.get(j)).contains(it)) also.add(new String[]{"", "great", "good", Lang.t("prise normale"), Lang.t("déchet")}[j]);
                }
                rows.add(new Row(null, new MobLoot.Drop(it, 1, -1), null, 0, !MobLoot.givers(mobs, it).isEmpty(), also.isEmpty() ? "" : Lang.t(" §8· aussi : ") + String.join(", ", also)));
            }
        }
        Set<String> got = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String i : t.drops.keySet()) if (a.isLoot(i)) got.add(i);
        List<String> others = MobLoot.others(got, mobs, places);
        if (!others.isEmpty()) {
            rows.add(new Row(null, null, Lang.t("§b§lAutres objets reçus ici"), 0, false));
            for (String it : others) rows.add(new Row(null, new MobLoot.Drop(it, 1, -1), null, 0, false));
        }
        return rows;
    }

    private static int color(String rarity) {
        return switch (rarity == null ? "" : rarity) {
            case "UNCOMMON" -> 0xFF55FF55;
            case "RARE" -> 0xFF6B8CFF;
            case "EPIC" -> 0xFFC45CFF;
            case "LEGENDARY" -> 0xFFFFAA00;
            case "MYTHIC" -> 0xFFFF7BFF;
            default -> 0xFFFFFFFF;
        };
    }

    /** Ce que « caché » veut dire en ce moment, d'après les réglages de « Mobs et lootshare ». */
    private static String hiddenLabel() {
        boolean always = "ALWAYS".equals(cfg().hideMobsWhen);
        return cfg().keepOwnMobs ? always ? Lang.t("Seulement les miens") : Lang.t("En party : les miens") : always ? Lang.t("Toujours caché") : Lang.t("Caché en party");
    }

    private static void hide(String mob, boolean hide) {
        if (!hide) {
            cfg().hiddenMobs.remove(mob);
            return;
        }
        cfg().hiddenMobs.add(mob);
        if ("NEVER".equals(cfg().hideMobsWhen)) cfg().hideMobsWhen = "PARTY"; // sinon le bouton n'aurait aucun effet
    }

    private void mobRow(GuiGraphicsExtractor g, FishingData.Creature c, Session t, int x, int ry, int right) {
        boolean open = OPEN.contains(c.name);
        int bx = right - VIEW_W - MSG_W - SOUND_W - 16 - 12, nameW = bx - x - 8;
        Ui.round(g, x + 3, ry, right - x - 4, ROW - 2, ui.hover(x + 3, ry, nameW, ROW - 2) ? Ui.CARD_HOVER : 0xFF1B212D);
        g.fill(x + 4, ry + 1, x + 7, ry + ROW - 3, color(c.rarity));
        long n = t.get("mob:" + c.name);
        String count = n == 0 ? "§8—" : "§f" + n + " §8" + Stats.pct(n, t.get("spawned"));
        int cw = font.width(count);
        g.text(font, (open ? "▾ " : "▸ ") + Ui.ellipsis(font, c.name, nameW - cw - 34), x + 12, ry + 6, color(c.rarity), false);
        g.text(font, count, bx - 8 - cw, ry + 6, Ui.TEXT, false);
        ui.area(x + 3, ry, nameW, ROW - 2, () -> {
            if (!OPEN.remove(c.name)) OPEN.add(c.name);
            fields.unfocus();
        });

        boolean hid = cfg().hiddenMobs.contains(c.name) && !"NEVER".equals(cfg().hideMobsWhen), msg = !cfg().hiddenCatches.contains(c.name);
        boolean sound = !Boolean.TRUE.equals(cfg().mutedSources.get(c.name));
        ui.button(bx, ry + 2, VIEW_W, 16, hid ? hiddenLabel() : Lang.t("Tous visibles"), hid, () -> hide(c.name, !hid));
        ui.button(bx + VIEW_W + 4, ry + 2, MSG_W, 16, "Message " + (msg ? Lang.t("§aoui") : Lang.t("§cnon")), false, () -> {
            if (!cfg().hiddenCatches.remove(c.name)) cfg().hiddenCatches.add(c.name);
        });
        ui.button(bx + VIEW_W + MSG_W + 8, ry + 2, SOUND_W, 16, Lang.t("Sons ") + (sound ? Lang.t("§aoui") : Lang.t("§cnon")), false, () -> muteAll(List.of(c), sound));
        ui.button(bx + VIEW_W + MSG_W + SOUND_W + 12, ry + 2, 16, 16, "♪", false, () -> minecraft.gui.setScreen(SoundScreen.of(this, c.name)));
    }

    private void dropRow(GuiGraphicsExtractor g, Row r, Session t, RateConfig.Activity a, int x, int ry, int right) {
        String item = r.drop().item();
        boolean sel = fields.next(item);
        int in = r.mob() != null ? 14 : 4, end = right - PriceFields.WIDTH - 6;
        if (sel) Ui.round(g, x + 3, ry, right - x - 4, ROW - 1, Ui.ACCENT_BG);
        else if (ui.hover(x + 3, ry, right - x - 4, ROW)) Ui.round(g, x + 3, ry, right - x - 4, ROW - 1, Ui.CARD_HOVER);
        ItemIcons.draw(g, item, 0x808080, x + 4 + in, ry + 2);
        int nx = x + 24 + in;
        String qty = r.drop().amount() > 1 ? " §8×" + r.drop().amount() : "";
        g.text(font, Ui.ellipsis(font, item, end - nx - font.width(qty)) + qty, nx, ry + 2, sel ? Ui.ACCENT : Ui.TEXT, false);

        long got = t.drops.getOrDefault(item, 0L);
        String line;
        if (r.mob() == null) { // trésor : on ne sait pas séparer ce qui vient des mobs
            line = got == 0 ? Lang.t("§8jamais eu") : "§7" + got + Lang.t(" eus") + (r.shared() ? Lang.t(" §8· mobs compris") : "");
            line += r.also();
        } else {
            double c = r.drop().chance();
            String base = c < 0 ? "" : Lang.t("§8base ") + Stats.pct(c);
            // plusieurs objets par mob, ou lootshare : « ×4.5 par mob » se lit mieux que « 450% »
            String mine = got == 0 ? Lang.t("§8jamais eu") : "§7" + got + " §8· §f" + (r.base() <= 0 ? "—" : got > r.base()
                    ? String.format(Locale.ROOT, "×%.1f", got / (double) r.base()) + Lang.t("/mob") : Stats.pct(got, r.base()));
            line = mine + (base.isEmpty() ? "" : " §8· " + base) + (r.shared() ? Lang.t(" §8(plusieurs mobs)") : "");
        }
        g.text(font, Ui.ellipsis(font, line, end - nx), nx, ry + 12, Ui.MUTED, false);
        fields.draw(g, ui, font, item, a, right, ry);
    }

    /** Réglages de toute la liste d'un coup. */
    private void bulk(GuiGraphicsExtractor g, List<FishingData.Creature> mobs, int x, int y, int w) {
        boolean anyHid = mobs.stream().anyMatch(c -> cfg().hiddenMobs.contains(c.name)), anyMsg = mobs.stream().anyMatch(c -> !cfg().hiddenCatches.contains(c.name));
        boolean anySound = mobs.stream().anyMatch(c -> !Boolean.TRUE.equals(cfg().mutedSources.get(c.name)));
        g.text(font, Lang.t("Tout le lieu :"), x, y + 4, Ui.MUTED, false);
        int bx = x + font.width(Lang.t("Tout le lieu :")) + 8;
        bx = action(bx, y, anyHid ? Lang.t("Tous visibles") : hiddenLabel(), () -> { for (FishingData.Creature c : mobs) hide(c.name, !anyHid); });
        bx = action(bx, y, anyMsg ? Lang.t("Couper les messages") : Lang.t("Remettre les messages"), () -> {
            for (FishingData.Creature c : mobs) {
                if (anyMsg) cfg().hiddenCatches.add(c.name);
                else cfg().hiddenCatches.remove(c.name);
            }
        });
        bx = action(bx, y, anySound ? Lang.t("Couper les sons") : Lang.t("Remettre les sons"), () -> muteAll(mobs, anySound));
        String more = Lang.t("Contour lootshare…");
        int mw = font.width(more) + 14;
        if (bx + mw <= x + w) ui.button(x + w - mw, y, mw, 16, more, false, () -> minecraft.gui.setScreen(new FishingMobsScreen(this)));
    }

    private static void muteAll(List<FishingData.Creature> mobs, boolean mute) {
        for (FishingData.Creature c : mobs) {
            if (mute) cfg().mutedSources.put(c.name, true);
            else cfg().mutedSources.remove(c.name);
        }
    }

    private int action(int x, int y, String label, Runnable r) {
        int w = font.width(label) + 14;
        ui.button(x, y, w, 16, label, false, r);
        return x + w + 4;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            scroll = Math.max(0, scroll + (scrollY > 0 ? -3 : 3));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}

package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Party;
import fr.rate.core.PartyNet;
import fr.rate.core.RateConfig;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** /rpf : les parties affichées, par activité, et la tienne. */
public final class PartyFinderScreen extends BaseScreen {
    private static final int LEFT = 96, ROW = 28;
    private static boolean own;

    private int scroll, level;
    private long stat;
    private String statCat;
    private EditBox noteBox, levelBox, statBox;

    public PartyFinderScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String heading() {
        return "§7· party finder";
    }

    private static RateConfig cfg() {
        return RateMod.config;
    }

    @Override
    protected void init() {
        noteBox = box(60, cfg().partyNote);
        noteBox.setResponder(t -> cfg().partyNote = t);
        levelBox = box(4, cfg().partyLevel > 0 ? String.valueOf(cfg().partyLevel) : "");
        levelBox.setResponder(t -> cfg().partyLevel = (int) number(t));
        statBox = box(6, cfg().partyStat > 0 ? String.valueOf(cfg().partyStat) : "");
        statBox.setResponder(t -> cfg().partyStat = number(t));
        level = Rpf.level(minecraft);
        PartyNet net = Rpf.open(30_000);
        if (net != null) net.list(true);
    }

    private EditBox box(int max, String value) {
        EditBox b = new EditBox(font, 0, 0, 60, 10, Component.literal("party"));
        b.setBordered(false);
        b.setMaxLength(max);
        b.setValue(value);
        addRenderableWidget(b);
        return b;
    }

    private static long number(String t) {
        String d = t.replaceAll("[^0-9]", "");
        return d.isEmpty() ? 0 : Long.parseLong(d);
    }

    @Override
    public void onClose() {
        if (Rpf.net != null) Rpf.net.list(false);
        super.onClose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll + (scrollY > 0 ? -1 : 1));
        return true;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        PartyNet net = Rpf.open(30_000);
        Rpf.Cat cat = Rpf.cat(cfg().partyCat);
        if (!cat.id().equals(statCat)) {
            statCat = cat.id();
            stat = Rpf.stat(statCat);
        }
        if (Rpf.notice != null) {
            if (System.currentTimeMillis() - Rpf.noticeAt < 4000) toast(Rpf.notice);
            Rpf.notice = null;
        }

        // ---- haut : fermer, onglets, état du serveur
        ui.button(x, y, 52, 16, parent == null ? Lang.t("Fermer") : "◀ Menu", false, this::onClose);
        int asked = net == null ? 0 : net.requests.size();
        ui.segmented(x + LEFT + 8, y, 200, new String[]{"Parties", Lang.t("Ma party") + (asked > 0 ? " §c(" + asked + ")" : "")}, own ? 1 : 0, i -> own = i == 1);
        PartyNet.State s = net == null ? PartyNet.State.OFF : net.state;
        Ui.right(g, font, switch (s) {
            case ON -> Lang.t("§a● connecté");
            case NONE -> Lang.t("§c● pas encore de serveur");
            case FAILED -> Lang.t("§c● serveur injoignable, nouvel essai…");
            case OFF -> net == null ? Lang.t("§8● connecte-toi à Hypixel") : Lang.t("§e● connexion…");
            default -> Lang.t("§e● connexion…");
        }, x + w, y + 4, Ui.MUTED);

        // ---- gauche : activités
        List<PartyNet.Party> all = net == null ? List.of() : net.parties;
        int top = y + 22, ch = h - 22;
        Ui.card(g, x, top, LEFT, ch);
        int ly = top + 5;
        for (Rpf.Cat c : Rpf.CATS) {
            boolean on = c == cat, over = ui.hover(x + 4, ly, LEFT - 8, 20);
            if (on || over) Ui.round(g, x + 4, ly, LEFT - 8, 20, on ? Ui.ACCENT_BG : Ui.CARD_HOVER);
            ItemIcons.draw(g, c.icon(), c.color(), x + 7, ly + 2);
            long n = all.stream().filter(p -> p.cat().equals(c.id())).count();
            g.text(font, c.label(), x + 27, ly + 6, on ? Ui.TEXT : Ui.MUTED, false);
            if (n > 0) Ui.right(g, font, String.valueOf(n), x + LEFT - 9, ly + 6, Ui.ACCENT);
            ui.area(x + 4, ly, LEFT - 8, 20, () -> {
                cfg().partyCat = c.id();
                scroll = 0;
            });
            ly += 22;
        }

        int rx = x + LEFT + 8, rw = w - LEFT - 8;
        noteBox.visible = levelBox.visible = statBox.visible = own;
        if (own) mine(g, net, cat, rx, top, rw, ch);
        else list(g, net, s, cat, all, rx, top, rw, ch);
    }

    // ------------------------------------------------------------------ liste

    private void list(GuiGraphicsExtractor g, PartyNet net, PartyNet.State state, Rpf.Cat cat, List<PartyNet.Party> all, int x, int y, int w, int h) {
        Ui.card(g, x, y, w, h);
        String you = (level > 0 ? "lvl " + level : "") + (stat > 0 ? (level > 0 ? " · " : "") + Stats.fmt(stat) + " " + cat.stat() : "");
        g.text(font, "§l" + cat.label(), x + 8, y + 6, 0xFF000000 | cat.color(), false);
        if (!you.isEmpty()) Ui.right(g, font, Lang.t("§8toi : ") + "§7" + you, x + w - 8, y + 6, Ui.MUTED);
        g.fill(x + 6, y + 18, x + w - 6, y + 19, Ui.BORDER);
        List<PartyNet.Party> shown = new ArrayList<>(all.stream().filter(p -> p.cat().equals(cat.id())).toList());
        if (shown.isEmpty()) {
            boolean none = state == PartyNet.State.NONE;
            g.text(font, none ? Lang.t("Le serveur de Rate n'est pas encore en ligne.") : Lang.t("Aucune party pour l'instant."), x + 10, y + 28, Ui.MUTED, false);
            if (!none) ui.button(x + 10, y + 42, 110, 16, Lang.t("Créer la mienne"), true, () -> own = true);
            return;
        }
        int rows = Math.max(1, (h - 24) / ROW);
        scroll = Math.max(0, Math.min(scroll, shown.size() - rows));
        String me = fr.rate.core.Tracker.self.get();
        for (int i = 0; i < rows && i + scroll < shown.size(); i++) {
            PartyNet.Party p = shown.get(i + scroll);
            int ry = y + 22 + i * ROW;
            if (ui.hover(x + 4, ry, w - 8, ROW - 2)) Ui.round(g, x + 4, ry, w - 8, ROW - 2, Ui.CARD_HOVER);
            boolean yours = me != null && me.equals(p.leader()), low = p.level() > 0 && level < p.level() || p.stat() > 0 && stat < p.stat();
            String place = p.place().isEmpty() || p.place().equals("Any") ? "" : " §8· §f" + p.place();
            g.text(font, Ui.ellipsis(font, "§b" + p.leader() + (p.verified() ? "" : " §8?") + place, w - 190), x + 10, ry + 4, Ui.TEXT, false);
            StringBuilder need = new StringBuilder();
            if (p.level() > 0) need.append(level < p.level() ? "§c" : "§a").append("lvl ").append(p.level()).append("+ ");
            if (p.stat() > 0) need.append(stat < p.stat() ? "§c" : "§a").append(Stats.fmt(p.stat())).append("+ ").append(cat.stat()).append(' ');
            g.text(font, Ui.ellipsis(font, need + (need.isEmpty() ? "" : "§8· ") + "§7" + (p.note().isEmpty() ? Lang.t("sans message") : p.note()), w - 130), x + 10, ry + 15, Ui.MUTED, false);
            Ui.right(g, font, (p.full() ? "§c" : "§f") + p.members() + "§8/" + p.max() + "  §8" + age(p.since()), x + w - 78, ry + 9, Ui.TEXT);
            String label = yours ? Lang.t("à toi") : p.full() ? Lang.t("pleine") : low ? Lang.t("trop bas") : Lang.t("Demander");
            boolean can = !yours && !p.full() && !low;
            ui.button(x + w - 72, ry + 5, 64, 16, can ? label : "§8" + label, can, () -> {
                if (can) net.request(p, level, stat, stat > 0 ? Stats.fmt(stat) + " " + cat.stat() : "");
            });
        }
    }

    private static String age(long since) {
        long min = Math.max(0, (System.currentTimeMillis() - since) / 60_000);
        return min < 60 ? min + "m" : min / 60 + "h";
    }

    // ------------------------------------------------------------------ ta party

    private void mine(GuiGraphicsExtractor g, PartyNet net, Rpf.Cat cat, int x, int y, int w, int h) {
        int fh = 112;
        Ui.card(g, x, y, w, fh);
        String place = cfg().partyPlace.getOrDefault(cat.id(), "Any");
        int lx = x + 8, fx = x + 84, ly = y + 7;
        g.text(font, cat.label(), lx, ly + 4, 0xFF000000 | cat.color(), false);
        ui.button(fx, ly, 130, 16, place.equals("Any") ? Lang.t("Partout") : place, false, () -> {
            List<String> l = cat.places();
            cfg().partyPlace.put(cat.id(), l.get((l.indexOf(place) + 1) % l.size()));
        });
        int sx = fx + 140;
        g.text(font, Lang.t("Joueurs"), sx, ly + 4, Ui.MUTED, false);
        int bx = sx + font.width(Lang.t("Joueurs")) + 8;
        ui.button(bx, ly, 16, 16, "-", false, () -> cfg().partyMax = Math.max(2, cfg().partyMax - 1));
        String max = Party.size() + "/" + cfg().partyMax;
        g.text(font, max, bx + 20, ly + 4, Ui.TEXT, false);
        ui.button(bx + 24 + font.width(max), ly, 16, 16, "+", false, () -> cfg().partyMax = Math.min(30, cfg().partyMax + 1));

        ly += 22;
        g.text(font, Lang.t("Message"), lx, ly + 4, Ui.MUTED, false);
        field(g, noteBox, fx, ly, w - 92);
        ly += 22;
        g.text(font, Lang.t("Niveau min"), lx, ly + 4, Ui.MUTED, false);
        field(g, levelBox, fx, ly, 50);
        statBox.visible = !cat.stat().isEmpty();
        if (statBox.visible) {
            g.text(font, "Min " + cat.stat(), fx + 64, ly + 4, Ui.MUTED, false);
            field(g, statBox, fx + 72 + font.width("Min " + cat.stat()), ly, 50);
        }
        ly += 24;
        boolean listed = net != null && net.mine != null, ready = net != null && net.state == PartyNet.State.ON;
        ui.button(lx, ly, 130, 18, listed ? Lang.t("Mettre à jour") : Lang.t("Afficher ma party"), ready, () -> {
            if (!ready) {
                toast(Lang.t("Pas encore connecté au serveur de Rate"));
                return;
            }
            net.create(cat.id(), place, cfg().partyNote, Math.max(cfg().partyMax, Party.size()), Party.size(), cfg().partyLevel, cat.stat().isEmpty() ? 0 : cfg().partyStat);
            RateMod.saveConfig();
        });
        if (listed) {
            ui.button(lx + 136, ly, 80, 18, Lang.t("§cRetirer"), false, Rpf::remove);
            g.text(font, Lang.t("§a● affichée") + " §8" + Rpf.cat(PartyNet.string(net.mine, "cat")).label(), lx + 224, ly + 5, Ui.TEXT, false);
        } else {
            g.text(font, Ui.ellipsis(font, Lang.t("Reste affichée tant que tu es sur Hypixel."), w - 160), lx + 138, ly + 5, Ui.FAINT, false);
        }

        // ---- demandes
        int ry = y + fh + 6, rh = h - fh - 6;
        Ui.card(g, x, ry, w, rh);
        List<PartyNet.Request> asks = net == null ? List.of() : net.requests;
        g.text(font, Lang.t("Demandes") + (asks.isEmpty() ? "" : " §8(" + asks.size() + ")"), x + 8, ry + 6, Ui.ACCENT, false);
        if (asks.isEmpty()) g.text(font, listed ? Lang.t("Personne pour l'instant. Tu seras prévenu dans le chat.") : Lang.t("Affiche ta party pour recevoir des demandes."), x + 8, ry + 20, Ui.FAINT, false);
        int ay = ry + 19;
        for (PartyNet.Request r : asks) {
            if (ay > ry + rh - 18) break;
            g.text(font, Ui.ellipsis(font, "§b" + r.name() + (r.verified() ? "" : " §8(" + Lang.t("non vérifié") + ")") + (r.level() > 0 ? " §8· §7lvl §f" + r.level() : "") + (r.info().isEmpty() ? "" : " §8· §f" + r.info()), w - 150),
                    x + 8, ay + 4, Ui.TEXT, false);
            ui.button(x + w - 134, ay, 62, 16, Lang.t("Inviter"), true, () -> Rpf.answer(r.name(), true));
            ui.button(x + w - 68, ay, 60, 16, Lang.t("Refuser"), false, () -> Rpf.answer(r.name(), false));
            ay += 19;
        }
    }

    private void field(GuiGraphicsExtractor g, EditBox b, int x, int y, int w) {
        Ui.field(g, x, y, w, 16, b.isFocused());
        b.setX(x + 5);
        b.setY(y + 4);
        b.setWidth(w - 10);
    }
}

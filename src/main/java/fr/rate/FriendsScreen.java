package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.Friends;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /fr : tes amis Hypixel rangés en dossiers. La liste se lit page par page : un clic = une commande /friend list,
 * jamais d'envoi automatique.
 */
public class FriendsScreen extends BaseScreen {
    private static final int LEFT = 150, ROW = 17;
    private static final int[] COLORS = {0xFFFFB020, 0xFF5CD7FF, 0xFF55FF55, 0xFFFF7BFF, 0xFFFF6B6B, 0xFFB78CFF, 0xFFFFE066, 0xFF7FFFD4};
    private static final int ALL = 0, ONLINE = 1, NONE = 2, FOLDER = 3;

    private static int view = ALL;
    private static Friends.Folder folder;
    private static String search = "";

    private boolean manage;
    private String selected;
    private int scroll, folderScroll;
    private long deleteConfirm;
    private EditBox searchBox, nameBox;

    public FriendsScreen(Screen parent) {
        super("Rate", parent);
    }

    @Override
    protected String heading() {
        return Lang.t("§7· amis");
    }

    @Override
    protected void init() {
        searchBox = new EditBox(font, 0, 0, 120, 10, Component.literal(Lang.t("Recherche")));
        searchBox.setBordered(false);
        searchBox.setMaxLength(16);
        searchBox.setValue(search);
        searchBox.setResponder(t -> {
            search = t;
            scroll = 0;
        });
        addRenderableWidget(searchBox);
        nameBox = new EditBox(font, 0, 0, 80, 10, Component.literal(Lang.t("Nom du dossier")));
        nameBox.setBordered(false);
        nameBox.setMaxLength(20);
        addRenderableWidget(nameBox);
    }

    private static Friends book() {
        return RateMod.friends;
    }

    private static int color(Friends.Folder f) {
        int i = book().folders().indexOf(f);
        return COLORS[Math.max(0, i) % COLORS.length];
    }

    private void show(int v, Friends.Folder f) {
        view = v;
        folder = f;
        manage = false;
        scroll = 0;
        deleteConfirm = 0;
    }

    private void create() {
        Friends.Folder f = book().create(nameBox.getValue());
        if (f == null) {
            toast(nameBox.getValue().isBlank() ? Lang.t("Écris d'abord le nom du dossier") : Lang.t("Ce dossier existe déjà"));
            return;
        }
        nameBox.setValue("");
        show(FOLDER, f);
        manage = true; // on choisit tout de suite qui y mettre
    }

    private List<Friends.Friend> list(List<Friends.Friend> all) {
        List<Friends.Friend> out = new ArrayList<>();
        String q = search.trim().toLowerCase(Locale.ROOT);
        for (Friends.Friend f : all) {
            if (!q.isEmpty() && !f.name.toLowerCase(Locale.ROOT).contains(q)) continue;
            boolean in = switch (view) {
                case ONLINE -> f.online;
                case NONE -> book().foldersOf(f.name).isEmpty();
                case FOLDER -> manage || book().has(folder, f.name);
                default -> true;
            };
            if (in) out.add(f);
        }
        return out;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        long now = System.currentTimeMillis();
        List<Friends.Folder> folders = book().folders();
        if (view == FOLDER && !folders.contains(folder)) show(ALL, null);
        List<Friends.Friend> all = book().all();

        // ---- haut : recherche, lecture de la liste
        ui.button(x, y, 52, 16, Lang.t("Fermer"), false, this::onClose);
        Ui.field(g, x + 58, y, LEFT - 8, 16, searchBox.isFocused());
        searchBox.setX(x + 63);
        searchBox.setY(y + 4);
        searchBox.setWidth(LEFT - 18);
        if (search.isEmpty() && !searchBox.isFocused()) g.text(font, Lang.t("Rechercher…"), x + 63, y + 4, Ui.FAINT, false);
        int next = book().nextPage(now);
        boolean started = book().pages > 0 && !book().enough() && next > 1;
        String read = started ? Lang.t("Lire la page ") + next + " / " + book().pages : all.isEmpty() ? Lang.t("Lire ma liste d'amis") : Lang.t("Relire la liste");
        int rw = font.width(read) + 14;
        ui.button(x + w - rw, y, rw, 16, read, started || all.isEmpty(), () -> RateMod.sendCommand("friend list " + next));
        String state = started ? Lang.t("encore ") + (book().pages - next + 1) + Lang.t(" clic(s)") : book().updated() > 0 ? Lang.t("§asuivi en direct §8· lue ") + ago(now - book().updated()) : "";
        Ui.right(g, font, state, x + w - rw - 8, y + 4, started ? Ui.ACCENT : Ui.FAINT);

        // ---- gauche : dossiers
        int top = y + 22, ch = h - 22;
        Ui.card(g, x, top, LEFT, ch);
        int online = 0, none = 0;
        for (Friends.Friend f : all) {
            if (f.online) online++;
            if (book().foldersOf(f.name).isEmpty()) none++;
        }
        int fy = top + 5;
        side(g, x, fy, Lang.t("Tous"), all.size(), 0xFFFFFFFF, view == ALL, () -> show(ALL, null));
        side(g, x, fy + ROW, Lang.t("En ligne"), online, 0xFF55FF55, view == ONLINE, () -> show(ONLINE, null));
        side(g, x, fy + ROW * 2, Lang.t("Sans dossier"), none, 0xFF8890A0, view == NONE, () -> show(NONE, null));
        fy += ROW * 3 + 3;
        g.fill(x + 6, fy, x + LEFT - 6, fy + 1, Ui.BORDER);
        fy += 4;
        int newY = top + ch - 42, rows = Math.max(1, (newY - fy - 2) / ROW);
        folderScroll = Math.max(0, Math.min(folderScroll, folders.size() - rows));
        for (int i = 0; i < rows && i + folderScroll < folders.size(); i++) {
            Friends.Folder f = folders.get(i + folderScroll);
            side(g, x, fy + i * ROW, f.name, f.members.size(), color(f), view == FOLDER && f == folder, () -> show(FOLDER, f));
        }
        if (folders.isEmpty()) g.text(font, Lang.t("Aucun dossier"), x + 10, fy + 4, Ui.FAINT, false);
        g.fill(x + 6, newY - 1, x + LEFT - 6, newY, Ui.BORDER);
        Ui.field(g, x + 6, newY + 4, LEFT - 12, 15, nameBox.isFocused());
        nameBox.setX(x + 11);
        nameBox.setY(newY + 8);
        nameBox.setWidth(LEFT - 22);
        if (nameBox.getValue().isEmpty() && !nameBox.isFocused()) g.text(font, Lang.t("Nom du dossier"), x + 11, newY + 8, Ui.FAINT, false);
        boolean named = !nameBox.getValue().isBlank();
        ui.button(x + 6, newY + 22, LEFT - 12, 15, Lang.t("+ Créer le dossier"), named, this::create);

        // ---- droite : amis
        int rx = x + LEFT + 8, rwid = w - LEFT - 8;
        Ui.card(g, rx, top, rwid, ch);
        int ly = top + 6;
        if (view == FOLDER) {
            g.fill(rx + 8, ly + 1, rx + 11, ly + 11, color(folder));
            g.text(font, "§l" + Ui.ellipsis(font, folder.name, rwid - 250), rx + 16, ly + 3, Ui.TEXT, false);
            boolean sure = now < deleteConfirm;
            ui.button(rx + rwid - 66, ly, 60, 15, sure ? Lang.t("§cSûr ?") : Lang.t("Supprimer"), sure, () -> {
                if (System.currentTimeMillis() < deleteConfirm) {
                    book().delete(folder);
                    show(ALL, null);
                } else {
                    deleteConfirm = System.currentTimeMillis() + 3000;
                }
            });
            ui.button(rx + rwid - 132, ly, 62, 15, Lang.t("Renommer"), false, () -> {
                if (nameBox.getValue().isBlank()) toast(Lang.t("Écris le nouveau nom en bas à gauche, puis reclique"));
                else if (book().rename(folder, nameBox.getValue())) nameBox.setValue("");
                else toast(Lang.t("Ce nom est déjà pris"));
            });
            ui.button(rx + rwid - 232, ly, 96, 15, manage ? Lang.t("✔ Terminé") : Lang.t("Choisir les amis"), manage, () -> {
                manage = !manage;
                scroll = 0;
            });
        } else {
            g.text(font, view == ALL ? Lang.t("Tous tes amis") : view == ONLINE ? Lang.t("En ligne") : Lang.t("Pas encore rangés"), rx + 8, ly + 3, Ui.TEXT, false);
            Ui.right(g, font, Lang.t("clique sur un ami pour le ranger"), rx + rwid - 8, ly + 3, Ui.FAINT);
        }
        ly += 20;
        g.fill(rx + 6, ly - 2, rx + rwid - 6, ly - 1, Ui.BORDER);

        Friends.Friend sel = null;
        for (Friends.Friend f : all) if (f.name.equals(selected)) sel = f;
        int bottom = top + ch - (sel != null && !manage ? 42 : 4);
        List<Friends.Friend> list = list(all);
        int visible = Math.max(1, (bottom - ly) / ROW);
        scroll = Math.max(0, Math.min(scroll, list.size() - visible));
        for (int i = 0; i < visible && i + scroll < list.size(); i++) row(g, list.get(i + scroll), rx + 4, ly + i * ROW, rwid - 10, mouseX, mouseY);
        if (list.size() > visible) {
            int track = visible * ROW, th = Math.max(10, track * visible / list.size());
            int ty = ly + (track - th) * scroll / Math.max(1, list.size() - visible);
            g.fill(rx + rwid - 4, ty, rx + rwid - 2, ty + th, Ui.BORDER_HOVER);
        }
        if (list.isEmpty()) {
            String t = all.isEmpty() ? Lang.t("Ta liste est vide. Clique sur « Lire ma liste d'amis », une fois par page.")
                    : view == FOLDER && search.isBlank() ? Lang.t("Dossier vide. Clique sur « Choisir les amis ».") : Lang.t("Aucun ami ici.");
            g.text(font, Ui.ellipsis(font, t, rwid - 20), rx + 10, ly + 8, Ui.MUTED, false);
        }

        // ---- ami choisi : ses dossiers
        if (sel != null && !manage) {
            int by = top + ch - 40;
            g.fill(rx + 6, by, rx + rwid - 6, by + 1, Ui.BORDER);
            g.text(font, Lang.t("Dossiers de §f") + sel.name + (folders.isEmpty() ? Lang.t(" §8: crée d'abord un dossier à gauche") : ""), rx + 8, by + 6, Ui.MUTED, false);
            int cx = rx + 8;
            for (Friends.Folder f : folders) {
                String label = Ui.ellipsis(font, f.name, 90);
                int bw = font.width(label) + 14;
                if (cx + bw > rx + rwid - 8) break;
                String name = sel.name;
                ui.button(cx, by + 19, bw, 15, label, book().has(f, name), () -> book().toggle(f, name));
                cx += bw + 4;
            }
        }
    }

    private void side(GuiGraphicsExtractor g, int x, int y, String label, int n, int color, boolean on, Runnable open) {
        if (on || ui.hover(x + 3, y, LEFT - 6, ROW - 1)) Ui.round(g, x + 3, y, LEFT - 6, ROW - 1, on ? Ui.ACCENT_BG : Ui.CARD_HOVER);
        g.fill(x + 7, y + 4, x + 10, y + ROW - 5, color);
        String count = String.valueOf(n);
        g.text(font, Ui.ellipsis(font, label, LEFT - 32 - font.width(count)), x + 15, y + 4, on ? Ui.ACCENT : Ui.TEXT, false);
        Ui.right(g, font, count, x + LEFT - 9, y + 4, Ui.MUTED);
        ui.area(x + 3, y, LEFT - 6, ROW - 1, open);
    }

    private void row(GuiGraphicsExtractor g, Friends.Friend f, int x, int y, int w, int mouseX, int mouseY) {
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW - 1, sel = f.name.equals(selected) && !manage;
        if (over || sel) Ui.round(g, x, y, w, ROW - 1, sel ? Ui.ACCENT_BG : Ui.CARD_HOVER);
        g.fill(x + 5, y + 6, x + 9, y + 10, f.gone ? 0xFFFF5555 : f.online ? 0xFF55FF55 : f.known ? 0xFF5A6274 : 0xFFB08A3A);
        g.text(font, f.name, x + 14, y + 4, f.online ? Ui.TEXT : Ui.MUTED, false);
        int right = x + w - 6;
        if (manage) {
            ui.toggle(right - 30, y + 2, 28, "", book().has(folder, f.name), () -> {});
            ui.area(x, y, w, ROW - 1, () -> book().toggle(folder, f.name));
        } else {
            ui.area(x, y, w, ROW - 1, () -> selected = f.name.equals(selected) ? null : f.name);
            if (over && f.online) { // un clic = une commande
                ui.button(right - 42, y + 1, 42, 14, Lang.t("Visiter"), false, () -> RateMod.sendCommand("visit " + f.name));
                right -= 48;
            }
            // toujours là, même « hors ligne » : le statut peut dater de la dernière lecture de la liste
            ui.button(x + 114, y + 1, 42, 14, f.online ? Lang.t("Inviter") : Lang.t("§8Inviter"), false, () -> {
                RateMod.sendCommand("party invite " + f.name);
                toast(f.name + Lang.t(" invité dans ta party"));
            });
        }
        // dossiers de l'ami (points de couleur), puis où il joue
        List<Friends.Folder> in = book().foldersOf(f.name);
        int dx = x + (manage ? 118 : 164);
        for (int i = 0; i < Math.min(6, in.size()); i++) g.fill(dx + i * 7, y + 5, dx + i * 7 + 5, y + 10, color(in.get(i)));
        String st = f.gone ? Lang.t("§cplus dans ta liste") : f.online ? f.status.isEmpty() ? Lang.t("en ligne") : f.status : f.known ? Lang.t("hors ligne") : Lang.t("pas encore vu");
        int sx = dx + 46, sw = (manage ? right - 36 : right) - sx;
        if (sw > 30) g.text(font, Ui.ellipsis(font, st, sw), sx, y + 4, f.online ? 0xFF8FD6A0 : Ui.FAINT, false);
    }

    private static String ago(long ms) {
        long m = ms / 60_000;
        return m < 1 ? Lang.t("à l'instant") : m < 60 ? Lang.t("il y a ") + m + Lang.t(" min") : m < 48 * 60 ? Lang.t("il y a ") + m / 60 + (Lang.french ? " h" : " h ago") : Lang.t("il y a ") + m / 1440 + (Lang.french ? Lang.t(" j") : " d ago");
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (mx < px + 10 + LEFT) folderScroll -= (int) Math.signum(sy);
        else scroll -= (int) Math.signum(sy) * 3;
        return true;
    }

    @Override
    public void onClose() {
        book().saveIfDirty();
        super.onClose();
    }
}

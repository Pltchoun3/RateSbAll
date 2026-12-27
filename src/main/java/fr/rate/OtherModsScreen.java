package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.OtherMods;
import fr.rate.core.Rivals;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ce que tes autres mods font en double avec Rate, par catégorie : un interrupteur par mod. */
public final class OtherModsScreen extends BaseScreen {
    /** Réglages lus dans les fichiers des mods. Ils ne changent pas pendant la partie : une lecture par ouverture suffit. */
    private static Map<String, Boolean> values;

    private String cat;
    private int scroll;

    public OtherModsScreen(Screen parent, String category) {
        super("Rate", parent);
        cat = category;
        values = null;
    }

    private static Map<String, Boolean> values() {
        if (values == null) values = RateMod.dir == null ? Map.of() : Rivals.read(RateMod.dir.getParent(), OtherModsScreen::installed);
        return values;
    }

    private static boolean installed(String id) {
        FabricLoader l = FabricLoader.getInstance();
        return l == null || l.getModContainer(id).isPresent();
    }

    private static Set<String> off() {
        return RateMod.config.modOff;
    }

    /** Un mod installé fait-il quelque chose en double dans cette catégorie ? */
    public static boolean any(String category) {
        return !Rivals.of(category, values(), off()).isEmpty();
    }

    /** Nombre de doublons encore allumés. */
    public static int active(String category) {
        int n = 0;
        for (Map<Rivals.In, Rivals.State> row : Rivals.of(category, values(), off()).values()) for (Rivals.State s : row.values()) if (s == Rivals.State.ON) n++;
        return n;
    }

    @Override
    protected String heading() {
        return Lang.t("§7· doublons des autres mods");
    }

    private static String label(String c) {
        return switch (c) {
            case Rivals.DIANA -> "Diana";
            case Rivals.SLAYER -> "Slayer";
            case Rivals.FISHING -> "Fishing";
            case Rivals.MINING -> "Mining";
            case Rivals.MINIONS -> "Minions";
            case Rivals.DYES -> "Dyes";
            default -> Lang.t("Sons");
        };
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        ui.button(x, y, 52, 16, Lang.t("◀ Retour"), false, this::onClose);
        List<String> cats = new ArrayList<>();
        for (String c : Rivals.CATEGORIES) if (c.equals(cat) || any(c)) cats.add(c);
        ui.segmented(x + 58, y, w - 58, cats.stream().map(OtherModsScreen::label).toArray(String[]::new), cats.indexOf(cat), i -> {
            cat = cats.get(i);
            scroll = 0;
        });

        Map<Rivals.Dup, Map<Rivals.In, Rivals.State>> rows = Rivals.of(cat, values(), off());
        int by = y + 22;
        String cutAll = Lang.t("Tout désactiver"), back = Lang.t("Tout remettre");
        int cw = font.width(cutAll) + 14, bw = font.width(back) + 14;
        ui.button(x + w - bw, by, bw, 16, back, false, () -> rows.values().forEach(r -> r.keySet().forEach(i -> Rivals.restore(i, off()))));
        ui.button(x + w - bw - 4 - cw, by, cw, 16, cutAll, active(cat) > 0, () -> rows.values().forEach(r -> r.keySet().forEach(i -> Rivals.cut(i, values(), off()))));
        g.text(font, Ui.ellipsis(font, Lang.t("§6Les changements s'appliquent au prochain lancement du jeu."), w - bw - cw - 14), x, by + 4, Ui.TEXT, false);

        int top = by + 22, ch = h - 44, left = Math.min(210, w * 2 / 5), cols = Math.max(1, (w - left - 16) / 116), tw = (w - left - 16) / cols;
        Ui.card(g, x, top, w, ch);
        if (rows.isEmpty()) {
            g.text(font, Lang.t("Aucun doublon chez tes mods."), x + 8, top + 8, Ui.FAINT, false);
            return;
        }
        List<Rivals.Dup> dups = new ArrayList<>(rows.keySet());
        scroll = Math.max(0, Math.min(scroll, dups.size() - 1));
        // ne pas défiler plus loin que nécessaire
        int need = 0, max = dups.size();
        while (max > 0 && need + height(rows.get(dups.get(max - 1)).size(), cols) <= ch - 8) need += height(rows.get(dups.get(--max)).size(), cols);
        scroll = Math.min(scroll, max);
        int ry = top + 4;
        for (int i = scroll; i < dups.size(); i++) {
            Rivals.Dup d = dups.get(i);
            Map<Rivals.In, Rivals.State> row = rows.get(d);
            int rh = height(row.size(), cols);
            if (ry + rh > top + ch - 2) break;
            if (i > scroll) g.fill(x + 6, ry - 1, x + w - 6, ry, Ui.BORDER);
            g.text(font, Ui.ellipsis(font, Lang.t(d.label()), left - 12), x + 8, ry + 4, Ui.TEXT, false);
            g.text(font, Ui.ellipsis(font, "§8Rate : " + Lang.t(d.rate()), left - 12), x + 8, ry + 14, Ui.FAINT, false);
            int n = 0;
            for (Map.Entry<Rivals.In, Rivals.State> e : row.entrySet()) {
                Rivals.In in = e.getKey();
                Rivals.State s = e.getValue();
                String name = OtherMods.name(in.mod());
                int tx = x + left + (n % cols) * tw, ty = ry + (row.size() <= cols ? 7 : 4) + (n / cols) * 17;
                ui.toggle(tx, ty, tw - 10, s == Rivals.State.CUT ? "§c" + name : name, s == Rivals.State.ON, () -> {
                    if (s == Rivals.State.ON) Rivals.cut(in, values(), off());
                    else if (s == Rivals.State.CUT) Rivals.restore(in, off());
                    else toast(Lang.t("Déjà éteint dans les réglages de ") + name);
                });
                n++;
            }
            ry += rh;
        }
        if (max > 0) {
            int bar = Math.max(12, ch * (dups.size() - max) / dups.size());
            g.fill(x + w - 4, top + 3 + (ch - 6 - bar) * scroll / max, x + w - 2, top + 3 + (ch - 6 - bar) * scroll / max + bar, Ui.BORDER_HOVER);
        }
    }

    private static int height(int mods, int cols) {
        return Math.max(27, 8 + ((mods + cols - 1) / cols) * 17);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll -= (int) Math.signum(dy);
        return true;
    }
}

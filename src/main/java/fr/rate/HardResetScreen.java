package fr.rate;

import fr.rate.core.Lang;
import fr.rate.core.RateConfig;
import fr.rate.core.Reset;
import fr.rate.core.Stats;
import fr.rate.ui.BaseScreen;
import fr.rate.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Confirmation d'un effacement : tout (hard reset), une section, un boss ou un lieu, un jour, une session.
 * Montre ce qui part et ce qui reste ; après coup, un bouton permet d'annuler.
 */
public class HardResetScreen extends BaseScreen {
    /** Un choix possible (ex. « Seulement Sven » / « Tous les slayers » pour un jour). */
    public record Choice(String label, Reset.Scope scope) {}

    private static final String[] MONTHS = {"janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août",
            "septembre", "octobre", "novembre", "décembre"};

    private final List<Choice> choices;
    private int choice;
    /** 0 = confirmation, 1 = effacé, 2 = annulé. */
    private int state;
    private int erased;

    /** Hard reset complet. */
    public HardResetScreen(Screen parent) {
        this(parent, List.of(new Choice(Lang.t("Tout"), Reset.Scope.all())));
    }

    public HardResetScreen(Screen parent, List<Choice> choices) {
        super("Rate", parent);
        this.choices = choices;
    }

    // ------------------------------------------------------------------ portées toutes prêtes

    static Set<String> ids(List<RateConfig.Activity> acts) {
        Set<String> out = new LinkedHashSet<>();
        for (RateConfig.Activity a : acts) out.add(a.id);
        return out;
    }

    static String groupName(String group) {
        return "fishing".equals(group) ? Lang.t("toute la pêche") : "mining".equals(group) ? Lang.t("tout le minage") : Lang.t("tous les slayers");
    }

    static String dayLabel(LocalDate d) {
        return d.getDayOfMonth() + " " + Lang.t(MONTHS[d.getMonthValue() - 1]);
    }

    /** Toute une section : Slayer (6 boss) ou Pêche (12 lieux). */
    static HardResetScreen group(Screen parent, String group) {
        String name = "fishing".equals(group) ? Lang.t("Pêche") : "mining".equals(group) ? Lang.t("Minage") : "Slayer";
        return new HardResetScreen(parent, List.of(new Choice(name,
                new Reset.Scope(name + " (" + groupName(group) + ")", ids(HubScreen.group(group)), null, 0))));
    }

    /** Une activité (Diana, un boss, un lieu), tous les jours. */
    static HardResetScreen activity(Screen parent, RateConfig.Activity a) {
        return new HardResetScreen(parent, List.of(new Choice(a.name, new Reset.Scope(a.name, Set.of(a.id), null, 0))));
    }

    /** Un jour du calendrier : cette activité seulement, ou toute la section ce jour-là. */
    static HardResetScreen day(Screen parent, RateConfig.Activity a, LocalDate day) {
        List<Choice> c = new ArrayList<>();
        c.add(new Choice(Lang.t("Seulement ") + a.name, new Reset.Scope(a.name + " · " + dayLabel(day), Set.of(a.id), day, 0)));
        if (a.group != null) {
            String gn = groupName(a.group);
            c.add(new Choice(Character.toUpperCase(gn.charAt(0)) + gn.substring(1),
                    new Reset.Scope(gn + " · " + dayLabel(day), ids(HubScreen.group(a.group)), day, 0)));
        }
        return new HardResetScreen(parent, c);
    }

    /** Une session du graphique. */
    static HardResetScreen session(Screen parent, RateConfig.Activity a, long start) {
        return new HardResetScreen(parent, List.of(new Choice(a.name,
                new Reset.Scope(a.name + Lang.t(" · session du ") + Stats.date(start).replace(" ", Lang.t(" à ")), Set.of(a.id), null, start))));
    }

    // ------------------------------------------------------------------ écran

    private Reset.Scope scope() {
        return choices.get(Math.min(choice, choices.size() - 1)).scope();
    }

    @Override
    protected String heading() {
        return scope().full() ? "§c· hard reset" : Lang.t("§c· effacer");
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        Reset.Scope sc = scope();
        List<String> lines = new ArrayList<>();
        Reset.Preview p = null;
        if (state == 0) {
            p = Reset.preview(sc, RateMod.history, RateMod.tracker, RateMod.config, java.time.ZoneId.systemDefault());
            if (sc.full()) {
                lines.add(Lang.t("§fSera effacé : §7toutes les sessions (Diana, slayers, pêche, minage),"));
                lines.add(Lang.t("§7les sessions en cours, le loot, les graphiques, le calendrier"));
                lines.add(Lang.t("§7et le suivi des dyes (kills depuis le dernier drop, dyes obtenus)."));
                lines.add("");
                lines.add(Lang.t("§fSera gardé : §7tes réglages, les prix, les HUD, les sons,"));
                lines.add(Lang.t("§7les animations et l'état de tes RNG Meters."));
            } else if (p.empty()) {
                lines.add(Lang.t("§7Rien à effacer ici."));
            } else {
                lines.add(Lang.t("§fSera effacé :"));
                lines.add("§7" + summary(p) + ",");
                lines.add(Lang.t("§7avec leur loot et leur profit. Les graphiques par session,"));
                lines.add(Lang.t("§7par maire et le calendrier sont recalculés sans elles."));
                lines.add("");
                lines.add(Lang.t("§fSera gardé : §7tout le reste, et le suivi des dyes"));
                lines.add(Lang.t("§7(ces kills ont bien eu lieu, ils comptent toujours)."));
            }
            lines.add("");
            lines.add(Lang.t("§8Copie de l'historique faite avant. Réimporter les logs"));
            lines.add(Lang.t("§8ne fera pas revenir ce qui est effacé."));
        }

        int cw = Math.min(400, w), ch = state != 0 ? 130 : 72 + lines.size() * 11 + (choices.size() > 1 ? 22 : 0);
        int cx = x + (w - cw) / 2, cy = y + Math.max(0, (h - ch) / 2 - 10);
        Ui.round(g, cx, cy, cw, ch, Ui.CARD);
        Ui.outline(g, cx, cy, cw, ch, state == 1 ? Ui.GOOD : state == 2 ? Ui.ACCENT : Ui.BAD);

        if (state == 1) {
            g.centeredText(font, Lang.t("§a§lEffacé"), cx + cw / 2, cy + 20, Ui.TEXT);
            g.centeredText(font, erased + Lang.t(" session(s) supprimée(s) · ") + sc.title(), cx + cw / 2, cy + 40, Ui.MUTED);
            g.centeredText(font, Lang.t("Copie gardée dans config/rate/sessions-sauvegarde-….json"), cx + cw / 2, cy + 54, Ui.FAINT);
            int bw = cw / 2 - 20, by = cy + ch - 34;
            ui.button(cx + 14, by, bw, 18, Lang.t("Annuler la suppression"), false, () -> {
                RateMod.undoReset();
                state = 2;
            });
            ui.button(cx + cw / 2 + 6, by, bw, 18, Lang.t("Retour"), true, this::onClose);
            return;
        }
        if (state == 2) {
            g.centeredText(font, Lang.t("§6§lRestauré"), cx + cw / 2, cy + 30, Ui.TEXT);
            g.centeredText(font, Lang.t("Les sessions effacées sont revenues."), cx + cw / 2, cy + 50, Ui.MUTED);
            ui.button(cx + cw / 2 - 50, cy + ch - 34, 100, 18, Lang.t("Retour"), true, this::onClose);
            return;
        }

        String title = sc.full() ? Lang.t("Tout effacer ?") : Lang.t("Effacer ") + sc.title() + " ?";
        g.centeredText(font, "§c§l" + Ui.ellipsis(font, title, cw - 20), cx + cw / 2, cy + 14, Ui.TEXT);
        int ly = cy + 32;
        if (choices.size() > 1) {
            String[] labels = new String[choices.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = choices.get(i).label();
            ui.segmented(cx + 14, ly - 2, cw - 28, labels, choice, i -> choice = i);
            ly += 22;
        }
        for (String l : lines) {
            g.text(font, l, cx + 14, ly, Ui.TEXT, false);
            ly += 11;
        }
        int by = cy + ch - 30;
        ui.button(cx + 14, by, cw / 2 - 20, 18, (Lang.french ? Lang.t("Retour") : "Cancel"), true, this::onClose);
        if (p.empty() && !sc.full()) {
            ui.button(cx + cw / 2 + 6, by, cw / 2 - 20, 18, Lang.t("§8Rien à effacer"), false, () -> {});
        } else {
            ui.button(cx + cw / 2 + 6, by, cw / 2 - 20, 18, sc.full() ? Lang.t("§cOui, tout effacer") : Lang.t("§cOui, effacer"), false, () -> {
                erased = RateMod.reset(scope());
                state = 1;
            });
        }
    }

    /** « 3 sessions (dont celle en cours) · 2h10 · 48 boss · 61 drops ». */
    private static String summary(Reset.Preview p) {
        int n = p.sessions() + p.live();
        StringBuilder sb = new StringBuilder(n + " session" + (n > 1 ? "s" : ""));
        if (p.live() > 0) sb.append(p.sessions() == 0 ? Lang.t(" (en cours)") : Lang.t(" (dont celle en cours)"));
        sb.append(" · ").append(Stats.duration(p.activeMs()));
        if (p.mainKey() != null && p.mainCount() >= 0) {
            sb.append(" · ").append(p.mainCount()).append(" ").append(Stats.pretty(p.mainKey()).toLowerCase(Locale.ROOT));
        }
        if (p.drops() > 0) sb.append(" · ").append(p.drops()).append(" drops");
        return sb.toString();
    }
}

package fr.rate;

import fr.rate.core.Lang;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.net.URI;

/** Gros message dans le chat à l'arrivée sur Hypixel quand une version plus récente de Rate est sortie. */
final class UpdateNotice {
    /** Secondes d'attente après l'arrivée : le message passe sous l'accueil du serveur. */
    private static final int WAIT = 4;
    /** Changer de lobby coupe la connexion un instant : il faut être parti plus longtemps pour revoir le message. */
    private static final int GONE = 15;
    private static int here, away;
    private static boolean shown;

    private UpdateNotice() {}

    /** Appelé une fois par seconde. */
    static void tick(Minecraft mc, boolean onHypixel) {
        if (mc.player == null || !onHypixel) {
            if (++away >= GONE) {
                shown = false;
                here = 0;
            }
            return;
        }
        away = 0;
        if (here++ == 0) Updates.recheck(System.currentTimeMillis());
        if (shown || here <= WAIT || !Updates.outdated()) return;
        shown = true;
        show(mc, Updates.installed(), Updates.latest);
    }

    static void show(Minecraft mc, String installed, String latest) {
        if (mc.player == null) return;
        String bar = "§c§m" + "-".repeat(46);
        String game = FabricLoader.getInstance().getModContainer("minecraft").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
        line(mc, bar);
        line(mc, Lang.t("§c§l⚠ RATE N'EST PAS À JOUR ⚠"));
        line(mc, Lang.t("§7Ta version : ") + "§c§l" + installed + Lang.t("  §7Nouvelle version : ") + "§a§l" + latest);
        line(mc, "");
        line(mc, link(Lang.t("§a§l§n[ CLIQUE ICI POUR TÉLÉCHARGER ]"), Links.RELEASES, Lang.t("§7Ouvre la page GitHub de Rate")));
        line(mc, Lang.t("§7Prends le fichier ") + "§f" + "rate-" + latest + "-mc" + game + ".jar" + Lang.t("§7, ferme le jeu et mets-le dans ton dossier §fmods§7 à la place de l'ancien."));
        line(mc, link(Lang.t("§9Besoin d'aide ? §nDiscord de Rate"), Links.DISCORD, "§7" + Links.DISCORD));
        line(mc, bar);
        Sounds.play("minecraft:block.note_block.pling", 80, 120);
    }

    private static void line(Minecraft mc, String text) {
        line(mc, Component.literal(text));
    }

    private static void line(Minecraft mc, Component text) {
        mc.player.sendSystemMessage(text);
    }

    private static MutableComponent link(String text, String url, String hover) {
        return Component.literal(text).withStyle(s -> s.withClickEvent(new ClickEvent.OpenUrl(URI.create(url)))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }
}

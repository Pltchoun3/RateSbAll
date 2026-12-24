package fr.rate;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import fr.rate.core.CommandFix;
import fr.rate.core.Lang;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/** Les commandes de Rate marchent même mal écrites. Celles du serveur et des autres mods ne sont jamais touchées. */
final class CommandHelp {
    private static volatile CommandFix fixes = new CommandFix();

    private CommandHelp() {}

    /** « /Rate », « /RATE », « /Fr » : inconnues du jeu, elles partiraient au serveur qui répondrait « Unknown command ». */
    static void init() {
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
            String root = fixes.root(command);
            if (root == null || command.equals(root) || command.startsWith(root + " ")) return true;
            run(command);
            return false;
        });
    }

    /** À appeler après l'enregistrement : chaque commande accepte aussi n'importe quel texte, qui est alors corrigé. */
    static void relax(List<CommandNode<FabricClientCommandSource>> roots) {
        CommandFix f = new CommandFix();
        for (CommandNode<FabricClientCommandSource> root : roots) relax(f, root, root.getName());
        fixes = f;
    }

    private static void relax(CommandFix f, CommandNode<FabricClientCommandSource> node, String path) {
        List<CommandNode<FabricClientCommandSource>> children = new ArrayList<>(node.getChildren());
        f.add(path, children.stream().map(CommandNode::getName).toList());
        for (CommandNode<FabricClientCommandSource> c : children) relax(f, c, path + " " + c.getName());
        node.addChild(RequiredArgumentBuilder.<FabricClientCommandSource, String>argument("...", StringArgumentType.greedyString()).executes(ctx -> {
            run(ctx.getInput());
            return 1;
        }).build());
    }

    private static void run(String typed) {
        CommandFix.Fix fix = fixes.fix(typed);
        if (fix == null) return;
        String shown = "§f/" + typed.trim() + "§7";
        switch (fix.kind()) {
            case CONFIRM -> say(shown + Lang.t(" n'existe pas. Pour lancer §e/") + fix.command() + Lang.t("§7, tape-la telle quelle."));
            case UNKNOWN -> {
                say(shown + Lang.t(" n'existe pas : j'ouvre §e/") + fix.command());
                launch(fix.command());
            }
            case GUESS -> {
                say(shown + " §8➜ §e/" + fix.command());
                launch(fix.command());
            }
            case SAME -> launch(fix.command());
        }
    }

    /** Au tick suivant : la commande corrigée est exacte, elle ne repasse donc jamais par ici. */
    private static void launch(String command) {
        RateMod.later(() -> RateMod.sendCommand(command));
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(RateMod.msg(text));
    }
}

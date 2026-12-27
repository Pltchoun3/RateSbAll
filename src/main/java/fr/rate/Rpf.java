package fr.rate;

import com.google.gson.JsonObject;
import fr.rate.core.Lang;
import fr.rate.core.Mining;
import fr.rate.core.Party;
import fr.rate.core.PartyNet;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * /rpf : trouver une party. Même principe que SBO et RFU : le leader affiche sa party, un joueur demande à venir, le leader l'invite.
 * Rate n'envoie jamais de commande tout seul : « /party invite » et « /party accept » partent seulement sur un clic.
 */
final class Rpf {
    private Rpf() {}

    /** @param stat ce que mesure le rythme demandé, @param places lieux ou types au choix */
    record Cat(String id, String name, String icon, int color, String stat, List<String> places) {
        String label() {
            return Lang.t(name);
        }
    }

    static final List<Cat> CATS = List.of(
            new Cat("diana", "Diana", "Ancestral Spade", 0xFFC45A, "mobs/h", List.of("Any", "Inquisitor", "King Minos", "Manticore")),
            new Cat("fishing", "Fishing", "Fishing Rod", 0x55A8FF, "SC/h", List.of("Any", "Hub", "Crimson Isle", "Crystal Hollows", "Backwater Bayou", "Jerry's Workshop",
                    "Lotus Atoll", "Spooky", "Trophy Fish")),
            new Cat("mineshaft", "Mineshaft", "Glacite Jewel", 0x7FC8FF, "corpses/h", List.of("Any", "Corpses", "Vanguard", "Gemstones")),
            new Cat("mining", "Minage", "Mithril", 0x7FD8A0, "commissions/h", List.of("Any", "Dwarven Mines", "Glacite Tunnels", "Crystal Hollows", "Nucleus")),
            new Cat("slayer", "Slayer", "Revenant Flesh", 0xE56B6B, "boss/h", List.of("Any", "Revenant", "Tarantula", "Sven", "Voidgloom", "Riftstalker", "Inferno")),
            new Cat("other", "Autre", "Ender Pearl", 0xB59CFF, "", List.of("Any")));

    static Cat cat(String id) {
        for (Cat c : CATS) if (c.id().equals(id)) return c;
        return CATS.get(1);
    }

    static PartyNet net;
    /** Ce que le serveur vient de répondre, pour l'écran. */
    static String notice;
    static long noticeAt;

    /** Le lien avec le serveur, créé au premier besoin. null hors d'Hypixel. */
    static PartyNet open(long ms) {
        Minecraft mc = Minecraft.getInstance();
        if (net == null) {
            if (mc.player == null) return null;
            Object user = MobWatch.read(mc, "getUser", true);
            Object name = MobWatch.read(user, "getName", true), id = MobWatch.read(user, "getProfileId", true);
            if (name == null) return null;
            net = new PartyNet(String.valueOf(name), String.valueOf(id), RateMod.config.partyServer, serverId -> join(user, serverId));
        }
        net.need(ms, System.currentTimeMillis());
        return net;
    }

    /** Dit à Mojang « je me connecte à ce serveur », comme Minecraft à chaque connexion. Le jeton ne va qu'à Mojang, par le code de Minecraft. */
    private static void join(Object user, String serverId) throws Exception {
        Object services = MobWatch.read(Minecraft.getInstance(), "services", true);
        Object session = MobWatch.read(services, "sessionService", true);
        if (session == null) session = MobWatch.read(Minecraft.getInstance(), "getMinecraftSessionService", true);
        if (session == null) throw new IllegalStateException("service de session introuvable");
        session.getClass().getMethod("joinServer", UUID.class, String.class, String.class)
                .invoke(session, MobWatch.read(user, "getProfileId", true), MobWatch.read(user, "getAccessToken", true), serverId);
    }

    static void close() {
        if (net != null) net.close();
        net = null;
    }

    private static int partySize = 1;

    static void tick(Minecraft mc, long now) {
        if (net == null) return;
        net.tick(now);
        if (net.mine != null && Party.size() != partySize) net.members(Math.max(1, Party.size()));
        partySize = Party.size();
        for (JsonObject o; (o = net.events.poll()) != null; ) event(mc, o, now);
    }

    private static void event(Minecraft mc, JsonObject o, long now) {
        if (mc.player == null) return;
        String leader = PartyNet.string(o, "leader");
        switch (PartyNet.string(o, "t")) {
            case "request" -> {
                String name = PartyNet.string(o, "name");
                if (!name(name)) return;
                Component line = RateMod.msg("§b" + name + (o.get("verified").getAsBoolean() ? "" : " §8(" + Lang.t("non vérifié") + ")") + "§7 " + Lang.t("veut rejoindre ta party") + detail(o)).copy()
                        .append(ShaftWatch.button(Lang.t(" §a[Inviter]"), "/rpf accept " + name, "/party invite " + name))
                        .append(ShaftWatch.button(Lang.t(" §c[Refuser]"), "/rpf refuse " + name, Lang.t("Refuser")));
                mc.player.sendSystemMessage(line);
            }
            case "answer" -> {
                if (!name(leader)) return;
                if (o.get("ok").getAsBoolean()) {
                    say(leader + Lang.t(" t'a accepté"));
                    mc.player.sendSystemMessage(RateMod.msg("§b" + leader + "§a" + Lang.t(" t'a accepté")).copy()
                            .append(ShaftWatch.button(Lang.t(" §a[Rejoindre]"), "/party accept " + leader, "/party accept " + leader)));
                } else {
                    say(leader + Lang.t(" a refusé"));
                    mc.player.sendSystemMessage(RateMod.msg("§b" + leader + "§7" + Lang.t(" a refusé")));
                }
            }
            case "sent" -> say(Lang.t("Demande envoyée à ") + leader);
            case "listed" -> say(Lang.t("Ta party est affichée"));
            case "error" -> say(switch (PartyNet.string(o, "code")) {
                case "gone" -> Lang.t("Cette party n'existe plus");
                case "full" -> Lang.t("Cette party est pleine");
                case "wait" -> Lang.t("Attends un peu avant de redemander");
                default -> Lang.t("Le serveur a refusé la demande");
            });
            case "corpse" -> ShaftWatch.shared(o, now);
            default -> { }
        }
    }

    private static String detail(JsonObject o) {
        StringBuilder sb = new StringBuilder();
        if (PartyNet.number(o, "level") > 0) sb.append(" §8· §7lvl §f").append(PartyNet.number(o, "level"));
        if (!PartyNet.string(o, "info").isEmpty()) sb.append(" §8· §f").append(PartyNet.string(o, "info"));
        return sb.toString();
    }

    /** Un vrai pseudo Minecraft : rien d'autre ne va dans une commande. */
    static boolean name(String s) {
        return s != null && s.matches("\\w{1,16}");
    }

    private static void say(String text) {
        notice = text;
        noticeAt = System.currentTimeMillis();
    }

    /** Clic du leader sur « Inviter » ou « Refuser ». */
    static void answer(String name, boolean ok) {
        if (net == null || !name(name)) return;
        for (PartyNet.Request r : net.requests) {
            if (!r.name().equalsIgnoreCase(name)) continue;
            net.answer(r, ok);
            if (ok) RateMod.sendCommand("party invite " + r.name());
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(RateMod.msg(Lang.t("Cette demande n'existe plus")));
    }

    static void remove() {
        if (net != null) net.remove();
        say(Lang.t("Ta party n'est plus affichée"));
    }

    static void room(String id, long now) {
        if (net == null && id == null) return;
        PartyNet n = id == null ? net : open(30_000);
        if (n != null) n.room(id);
    }

    static void corpse(String type, int x, int y, int z) {
        if (net != null && RateMod.config.corpseSync) net.corpse(type, x, y, z);
    }

    // ------------------------------------------------------------------ toi

    private static final Pattern OWN = Pattern.compile("^\\[(\\d{1,4})\\].*?\\b(\\w{1,16})\\b.*$");

    /** Ton niveau SkyBlock, lu dans le Tab ; 0 si inconnu. */
    static int level(Minecraft mc) {
        String me = fr.rate.core.Tracker.self.get();
        if (me != null) for (String l : EntityScan.tabLines(mc)) {
            Matcher m = OWN.matcher(l);
            if (m.matches() && l.matches(".*\\b" + Pattern.quote(me) + "\\b.*")) return Integer.parseInt(m.group(1));
        }
        return 0;
    }

    /** Ton rythme par heure dans cette catégorie, d'après tes sessions Rate ; 0 sans session. */
    static long stat(String cat) {
        String key = "spawned";
        List<RateConfig.Activity> acts = new ArrayList<>();
        switch (cat) {
            case "diana" -> {
                RateConfig.Activity d = RateMod.config.activity("diana");
                if (d == null) return 0;
                acts.add(d);
                key = d.rateBase;
            }
            case "fishing" -> acts.addAll(HubScreen.group("fishing"));
            case "mineshaft" -> {
                acts.add(RateMod.config.activity(Mining.CORPSE));
                key = "corpses";
            }
            case "mining" -> {
                for (RateConfig.Activity a : HubScreen.group("mining")) if (!Mining.CORPSE.equals(a.id)) acts.add(a);
                key = "commissions";
            }
            case "slayer" -> {
                acts.addAll(HubScreen.group("slayer"));
                key = acts.isEmpty() ? "bosses" : acts.get(0).rateBase;
            }
            default -> {
                return 0;
            }
        }
        Session t = Stats.total(HubScreen.sessionsOf(acts), cat);
        return t.activeMs < 5 * 60_000 ? 0 : Math.round(Stats.perHour(t, key));
    }
}

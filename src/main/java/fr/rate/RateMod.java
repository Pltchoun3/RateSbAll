package fr.rate;

import fr.rate.core.Lang;
import com.mojang.brigadier.CommandDispatcher;
import fr.rate.core.History;
import fr.rate.core.DyeCalc;
import fr.rate.core.DyeTracking;
import fr.rate.core.HtmlExporter;
import fr.rate.core.LogImporter;
import fr.rate.core.Mayors;
import fr.rate.core.Prices;
import fr.rate.core.RateConfig;
import fr.rate.core.Session;
import fr.rate.core.Stats;
import fr.rate.core.Tracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;
import java.util.List;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

public class RateMod implements ClientModInitializer {
    public static final String MOD_ID = "rate";

    public static Path dir;
    public static RateConfig config;
    public static History history;
    public static Prices prices;
    public static fr.rate.core.DayPrices dayPrices;
    public static Tracker tracker;
    public static Mayors mayors;
    /** Minions de l'île et fichiers de rates par type (config/rate/minions). */
    static fr.rate.core.Friends friends;
    public static fr.rate.core.MinionBook minions;

    /** Écran à ouvrir au prochain tick (le chat se ferme juste après une commande). */
    private static java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> pendingScreen;
    static fr.rate.core.DropEvent pendingAnimation;
    /** Test de la roulette, au prochain tick (le chat se ferme d'abord). */
    static Runnable pendingTest;
    private static int tickCounter;

    @Override
    public void onInitializeClient() {
        dir = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID);
        try {
            config = RateConfig.load(dir.resolve("rules.json"));
        } catch (Exception e) {
            System.err.println("[Rate] rules.json invalide, valeurs par défaut utilisées : " + e);
            config = RateConfig.defaults();
        }
        Stats.config = config;
        history = new History(dir.resolve("sessions.json"));
        try {
            history.load();
        } catch (Exception e) {
            System.err.println("[Rate] sessions.json illisible : " + e);
        }
        if (!config.baitV2) { // ancienne version : appât lu dans l'inventaire, souvent faux
            history.stripCounters("bait:");
            config.fishingCosts.defaultBait = null;
            config.baitV2 = true;
            saveConfig();
        }
        if (!config.languageV2) { // « Automatique » était le réglage de départ de la 1.7.0 : l'anglais le remplace
            if (Lang.AUTO.equals(config.language)) config.language = Lang.EN;
            config.languageV2 = true;
            saveConfig();
        }
        history.splitCorpses();
        if (!config.fishingLootReset) { // loot de pêche compté en double (chat + sacks) par les anciennes versions
            history.clearLoot(s -> {
                RateConfig.Activity a = config.activity(s.activity);
                return a != null && "fishing".equals(a.group);
            });
            config.fishingLootReset = true;
            saveConfig();
        }
        prices = new Prices(config);
        dayPrices = new fr.rate.core.DayPrices(dir.resolve("day_prices.json"));
        tracker = new Tracker(config, history, prices);
        Tracker.self = () -> {
            var me = net.minecraft.client.Minecraft.getInstance().player;
            return me != null && MobWatch.read(me, "getName", true) instanceof net.minecraft.network.chat.Component c ? c.getString() : null;
        };
        tracker.area = () -> EntityScan.tabArea(net.minecraft.client.Minecraft.getInstance());
        mayors = new Mayors(dir.resolve("mayors.json"));
        tracker.setMayors(mayors);
        tracker.setOnClose(RateMod::announce);
        tracker.setOnDrop(RateMod::onDrop);
        minions = new fr.rate.core.MinionBook(dir.resolve("minions"));
        minions.load();
        minions.fuelPrice = RateMod::fuelPrice;
        if (!config.minionChestsV2) { // l'hôtel des ventes ou les Loadouts avaient pu être enregistrés comme coffre
            minions.resetChests();
            // rates mesurés avant ce correctif faussés (compactage compté deux fois, minion remplacé…) : copie .bak puis on repart de zéro
            for (fr.rate.core.MinionBook.Ledger l : minions.ledgers()) if (!l.days.isEmpty()) minions.clear(l.type);
            config.minionChestsV2 = true;
            saveConfig();
        }
        if (!config.minionHopperFixed) { // piles vendues par l'entonnoir comptées comme des pertes : on repart de zéro (copie .bak)
            for (fr.rate.core.MinionBook.Ledger l : minions.ledgers()) if (!"INFERNO".equals(l.type) && !l.days.isEmpty()) minions.clear(l.type);
            config.minionHopperFixed = true;
            saveConfig();
        }
        // prix du marché des 15 carburants Inferno (le nom affiché est le même pour tous)
        for (int gr = 1; gr <= 3; gr++) {
            for (String sp : fr.rate.core.MinionFuel.SPECIALTIES) {
                config.itemIds.putIfAbsent(fr.rate.core.MinionFuel.infernoKey(gr, sp), fr.rate.core.MinionFuel.infernoId(gr, sp));
            }
        }
        config.itemIds.putIfAbsent(fr.rate.core.InfernoModel.EYEDROPS, fr.rate.core.InfernoModel.EYEDROPS_ID);
        friends = new fr.rate.core.Friends(dir.resolve("friends.json"));
        try {
            friends.load();
        } catch (Exception e) {
            System.err.println("[Rate] friends.json illisible : " + e);
        }
        fixSlayerTiers();
        Sounds.init();
        fr.rate.core.Tracker.dropLog = DropLog::write;
        tracker.setOnEvent(Sounds::alert);
        syncOwnedDyes();
        DyeCalc.overbloom = config.overbloom;
        readDyeAddons();

        // Chat : on lit les messages du serveur (jamais la barre d'action) dans une phase qui passe AVANT
        // les autres mods. Beaucoup de mods SkyBlock (SBO, SkyHanni, Skyblocker, Stfu...) peuvent masquer des
        // messages Diana/slayer : s'ils les annulent avant nous, Rate ne les verrait jamais.
        // On ne bloque rien nous-mêmes : le listener renvoie toujours true.
        Identifier early = Identifier.fromNamespaceAndPath(MOD_ID, "read_before_hiders");
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.register(early, (message, overlay) -> {
            if (!overlay) {
                MinionWatch.onChat(message.getString());
                SackReader.read(message, System.currentTimeMillis());
                String text = message.getString();
                MobWatch.onChat(text, System.currentTimeMillis());
                friends.onChat(text, System.currentTimeMillis());
                ShaftWatch.onChat(text, System.currentTimeMillis());
                MineHud.onChat(text, System.currentTimeMillis());
                SlayerHud.onChat(text, System.currentTimeMillis());
                FishHud.onChat(text, System.currentTimeMillis());
                InventoryWatch.PICKUPS.onChat(text, System.currentTimeMillis());
                String result = tracker.onMessage(text, System.currentTimeMillis());
                String dye = fr.rate.core.DyeChat.onMessage(text, config, System.currentTimeMillis());
                if (dye != null || result != null && result.startsWith("RNG Meter")) saveConfig();
                if (config.debug) debugMessage(text, result);
            }
            return true;
        });

        net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> onBreak(pos, state));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (pendingAnimation != null) {
                RareDropAnimation.trigger(pendingAnimation);
                pendingAnimation = null;
            }
            if (pendingTest != null) {
                Runnable r = pendingTest;
                pendingTest = null; // avant : une commande lancée ici peut elle-même en prévoir une autre
                r.run();
            }
            if (pendingScreen != null) {
                client.gui.setScreen(pendingScreen.get());
                pendingScreen = null;
            }
            Afk.tick(client);
            CastDetector.tick(client);
            MobWatch.tick(client);
            SlayerHud.tick(client);
            if (pendingSave) {
                pendingSave = false;
                saveConfig();
            }
            if (tickCounter % 10 == 5) ShaftWatch.tick(client);
            MinionWatch.tick(client);
            if (tickCounter % 4 == 0) fr.rate.core.Stats.FRESH.update(tracker.openSessions(), System.currentTimeMillis());
            if (tickCounter % 10 == 0) {
                InventoryWatch.tick(client);
                SackReader.tick(client);
                BestiaryReader.scan(client);
                ItemIcons.capture(client, iconNames());
            }
            if (client.gui.screen() == null && client.options.keyAttack.isDown() && client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) digging++;
            if (client.gui.screen() == null && client.options.keyAttack.isDown() && client.hitResult != null
                    && client.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.ENTITY) Sounds.did(fr.rate.core.SoundPlace.COMBAT);
            if (tickCounter % 10 == 3) Sounds.tick(client);
            if (++tickCounter % 20 == 0) { // une fois par seconde
                long now = System.currentTimeMillis();
                tracker.tick(now);
                if (tickCounter % 1200 == 0 && cropsDirty) { // une fois par minute, pas à chaque culture
                    cropsDirty = false;
                    saveConfig();
                }
                if (tickCounter == 200) DyeAnimation.preload();
                if (tickCounter % 400 == 0) friends.saveIfDirty();
                if (tickCounter % 60 == 0) friends.lobby(EntityScan.tabPlayers(client), now); // lecture seule, aucune commande
                ScoreboardReader.scan(client);
                mining(now, tracker.area.get());
                MineHud.tick(client);
                SlayerHud.board();
                CastDetector.updateBaitLine(client);
                Rpf.tick(client, now);
                MinionScan.scan(client, now);
                if (tickCounter % 1200 == 0) minions.saveIfDirty();
                Updates.check(now);
                applyLanguage();
                UpdateNotice.tick(client, onHypixel());
                prices.refreshIfNeeded(now);
                if (tickCounter % 1200 == 0) Sounds.book.saveIfDirty(); // une fois par minute
                mayors.refreshIfNeeded(now);
                fr.rate.core.Vincent.refresh(config, now, () -> Minecraft.getInstance().execute(RateMod::saveConfig));
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            tracker.closeAll();
            MobWatch.reset();
            SlayerHud.reset();
            ShaftWatch.reset();
            Rpf.close();
            friends.unknown();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            tracker.closeAll();
            if (cropsDirty) saveConfig();
            minions.saveIfDirty();
            Sounds.book.saveIfDirty();
            friends.saveIfDirty();
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "hud"), RateHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "dyes"), DyeHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "mine_info"), MineHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "fish_hp"), FishHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "slayer_help"), SlayerHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "titles"), Titles::extract);
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "waypoints"), Waypoints::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "minions"), MinionHud::extract);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "rare_drop"), RareDropAnimation::extract);

        CommandHelp.init();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> registerCommands(dispatcher));

        // Inventaires et menus : HUD des rates cliquable par-dessus l'écran.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?>)) return;
            MinionWatch.onScreenInit(client, screen);
            InventoryHud.reset();
            ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> {
                InventoryHud.render(g, mouseX, mouseY, s.width, s.height);
                MinionMenuHud.render(g, mouseX, mouseY, s.width, s.height);
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) ->
                    !MinionMenuHud.click(click.x(), click.y()) && !InventoryHud.click(click.x(), click.y()));
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> !InventoryHud.release());
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mouseX, mouseY, horizontal, vertical) ->
                    !InventoryHud.scroll(mouseX, mouseY, vertical));
        });
    }

    private static int digging;

    /** Une fois par seconde : lieu de minage, poudres du scoreboard, étage du donjon. */
    private static void mining(long now, String island) {
        tracker.setMiningPlace(fr.rate.core.Mining.place(ScoreboardReader.area, island), now);
        if (digging >= 10 && fr.rate.core.Mining.place(ScoreboardReader.area, island) != null) Sounds.did(fr.rate.core.SoundPlace.MINING);
        if (digging >= 10) tracker.onDigging(now); // au moins la moitié de la seconde à casser des blocs
        digging = 0;
        for (String l : ScoreboardReader.lastLines) {
            java.util.Map.Entry<String, Long> p = fr.rate.core.Mining.boardPowder(l);
            if (p != null) tracker.onPowder(p.getKey(), p.getValue(), now);
        }
        fr.rate.core.DyeChat.onBoard(ScoreboardReader.lastLines, now);
    }

    /** Appelé juste avant l'affichage d'une ligne du chat : true = ne pas l'afficher. */
    public static boolean hideInChat(net.minecraft.network.chat.Component message) {
        try {
            if (message != null && friends != null && friends.hideReply(message.getString(), System.currentTimeMillis())) return true;
            return message != null && fr.rate.core.CatchMessages.hidden(message.getString(), config);
        } catch (RuntimeException e) {
            return false; // jamais bloquer le chat
        }
    }

    /** /rate testroulette, ou /rate testroulette <boss>. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<FabricClientCommandSource> rouletteCommand() {
        com.mojang.brigadier.builder.LiteralArgumentBuilder<FabricClientCommandSource> c = literal("testroulette");
        c.executes(ctx -> {
            pendingTest = () -> RareDropAnimation.test(null);
            return 1;
        });
        for (RateConfig.Activity a : config.activities) {
            if (!"slayer".equals(a.group)) continue;
            String id = a.id;
            c.then(literal(id).executes(ctx -> {
                pendingTest = () -> RareDropAnimation.test(id);
                return 1;
            }));
        }
        return c;
    }

    /** /rate testdye, ou /rate testdye <dye> (ex. brick_red). */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<FabricClientCommandSource> dyeCommand() {
        com.mojang.brigadier.builder.LiteralArgumentBuilder<FabricClientCommandSource> c = literal("testdye");
        c.executes(ctx -> {
            pendingTest = () -> RareDropAnimation.testDye(null);
            return 1;
        });
        for (DyeCalc.Dye d : DyeCalc.dyes()) {
            c.then(literal(d.name().replace(" Dye", "").toLowerCase(java.util.Locale.ROOT).replace(' ', '_')).executes(ctx -> {
                pendingTest = () -> RareDropAnimation.testDye(d.name());
                return 1;
            }));
        }
        return c;
    }

    private static boolean onHypixel() {
        try {
            Minecraft mc = Minecraft.getInstance();
            Object server = mc.getClass().getMethod("getCurrentServer").invoke(mc);
            return server != null && String.valueOf(server.getClass().getField("ip").get(server)).toLowerCase(java.util.Locale.ROOT).contains("hypixel");
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** Langue choisie, sinon celle de Minecraft, sinon celle de l'ordinateur. */
    static void applyLanguage() {
        Minecraft mc = Minecraft.getInstance();
        Object code = mc == null || mc.options == null ? null : MobWatch.read(mc.options, "languageCode", false);
        fr.rate.core.Lang.apply(config.language, code == null ? null : code.toString());
        // noms de lieux propres à Rate : « Tout » / « All », « Eau » / « Water »
        for (RateConfig.Activity a : config.activities) {
            for (String fr : Lang.PLACES) {
                String en = Lang.english().getOrDefault(fr, fr);
                if (a.name != null && "fishing".equals(a.group) && (a.name.equals(fr) || a.name.equals(en))) a.name = Lang.t(fr);
            }
        }
    }

    /** Envoie une commande au serveur : uniquement en réponse à un clic du joueur. */
    /** Fait ça au tick suivant. */
    static void later(Runnable r) {
        pendingTest = r;
    }

    static void sendCommand(String command) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) connection.sendCommand(command);
    }

    private static void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        var fr = dispatcher.register(literal("fr").executes(ctx -> {
            // une commande tapée = une seule demande : la page 1 suffit pour savoir qui est en ligne
            if (onHypixel() && friends.ask(System.currentTimeMillis())) pendingTest = () -> sendCommand("friend list 1");
            pendingScreen = () -> new FriendsScreen(null);
            return 1;
        }));
        var rate = dispatcher.register(literal("rate")
                .executes(ctx -> {
                    pendingScreen = () -> new HubScreen(null);
                    return 1;
                })
                .then(literal("edit").executes(ctx -> {
                    pendingScreen = () -> new HudPickScreen(null);
                    return 1;
                }))
                .then(literal("import").executes(ctx -> {
                    ctx.getSource().sendFeedback(msg(Lang.t("Import des logs du jeu en cours…")));
                    startImport();
                    return 1;
                }))
                .then(literal("share").executes(ctx -> {
                    later(ShaftWatch::share);
                    return 1;
                }))
                .then(literal("sounds").executes(ctx -> {
                    pendingScreen = () -> new SoundScreen(null);
                    return 1;
                }))
                .then(literal("testshuriken").executes(ctx -> {
                    MobWatch.testUntil = System.currentTimeMillis() + 15_000;
                    return 1;
                }))
                .then(literal("testrare").executes(ctx -> {
                    Session fake = new Session();
                    fake.activity = "diana";
                    fake.counters.put("mobs", 11219L);
                    fake.drops.put("Chimera I", 25L);
                    pendingAnimation = new fr.rate.core.DropEvent("diana", "Chimera I", 1, 309, "RNGESUS INCARNATE! CRAZY RARE DROP!", fake);
                    return 1;
                }))
                .then(literal("testupdate").executes(ctx -> {
                    pendingTest = () -> UpdateNotice.show(Minecraft.getInstance(), "1.0.0", Updates.latest == null ? Updates.installed() : Updates.latest);
                    return 1;
                }))
                .then(rouletteCommand())
                .then(dyeCommand())
                .then(literal("icons").executes(ctx -> {
                    ctx.getSource().sendFeedback(msg(Lang.t("Liste des items Hypixel : §f") + prices.itemsStatus()));
                    for (DyeCalc.Dye d : DyeCalc.dyes()) {
                        ctx.getSource().sendFeedback(msg("§f" + d.name() + " §7: " + ItemIcons.source(d.name())));
                    }
                    return 1;
                }))
                .then(literal("minions").executes(ctx -> {
                    pendingScreen = () -> new MinionScreen(null);
                    return 1;
                }))
                .then(literal("dyes").executes(ctx -> {
                    pendingScreen = () -> new DyeScreen(null);
                    return 1;
                }))
                .then(literal("prices").executes(ctx -> {
                    pendingScreen = () -> new PricesScreen(null);
                    return 1;
                }))
                .then(literal("debug").executes(ctx -> {
                    config.debug = !config.debug;
                    saveConfig();
                    ctx.getSource().sendFeedback(msg("Debug " + (config.debug ? Lang.t("§aactivé §7: chaque message reconnu s'affiche en vert, ")
                            + Lang.t("les messages Diana/slayer ignorés en gris.") : Lang.t("§cdésactivé"))));
                    return 1;
                }))
                .then(literal("hud").executes(ctx -> {
                    config.hudEnabled = !config.hudEnabled;
                    saveConfig();
                    ctx.getSource().sendFeedback(msg("HUD " + (config.hudEnabled ? Lang.t("§aactivé") : Lang.t("§cdésactivé"))));
                    return 1;
                }))
                .then(literal("reset").executes(ctx -> {
                    int n = resetSessions();
                    ctx.getSource().sendFeedback(msg(n > 0 ? n + Lang.t(" session(s) en cours remise(s) à zéro (l'historique est gardé).")
                            : Lang.t("Aucune session en cours.")));
                    return 1;
                }))
                .then(literal("end").executes(ctx -> {
                    tracker.closeAll();
                    ctx.getSource().sendFeedback(msg(Lang.t("Sessions en cours terminées et enregistrées.")));
                    return 1;
                }))
                .then(literal("export").executes(ctx -> {
                    try {
                        Path out = HtmlExporter.export(dir.resolve("rate-report.html"), config, history.all());
                        ctx.getSource().sendFeedback(msg(Lang.t("Rapport créé : §f") + out.toAbsolutePath()));
                    } catch (Exception e) {
                        ctx.getSource().sendFeedback(msg(Lang.t("§cExport impossible : ") + e.getMessage()));
                    }
                    return 1;
                }))
                .then(literal("reload").executes(ctx -> {
                    try {
                        RateConfig c = RateConfig.load(dir.resolve("rules.json"));
                        config = c;
                        tracker.setConfig(c);
                        prices.setConfig(c);
                        ctx.getSource().sendFeedback(msg(Lang.t("§aRègles rechargées.")));
                    } catch (Exception e) {
                        ctx.getSource().sendFeedback(msg(Lang.t("§cErreur dans rules.json : ") + e.getMessage()));
                    }
                    return 1;
                })));
        dispatcher.register(literal("rpf")
                .executes(ctx -> {
                    pendingScreen = () -> new PartyFinderScreen(null);
                    return 1;
                })
                .then(literal("accept").then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(ctx -> {
                    String name = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name");
                    later(() -> Rpf.answer(name, true));
                    return 1;
                })))
                .then(literal("refuse").then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(ctx -> {
                    String name = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name");
                    later(() -> Rpf.answer(name, false));
                    return 1;
                })))
                .then(literal("remove").executes(ctx -> {
                    later(Rpf::remove);
                    return 1;
                })));
        CommandHelp.relax(java.util.List.of(fr, rate));
    }

    /** Enregistrer au prochain tick (demandé depuis le chat). */
    static volatile boolean pendingSave;

    public static void saveConfig() {
        try {
            config.save(dir.resolve("rules.json"));
        } catch (Exception e) {
            System.err.println("[Rate] Impossible d'enregistrer la config : " + e);
        }
    }

    static Component msg(String text) {
        return Component.literal("§6[Rate] §7" + text);
    }

    /**
     * /rate import : rejoue le chat des logs (logs/*.log.gz + latest.log) jusqu'à la session en cours,
     * et remplace les sessions déjà importées ou enregistrées en direct que les logs recouvrent. Tourne en arrière-plan.
     */
    public static void startImport() {
        long before = System.currentTimeMillis();
        for (Session s : tracker.openSessions()) before = Math.min(before, s.start);
        final long limit = before;
        Thread t = new Thread(() -> {
            String text;
            try {
                LogImporter.Result r = LogImporter.run(FabricLoader.getInstance().getGameDir().resolve("logs"),
                        config, prices, limit, java.time.ZoneId.systemDefault());
                // les jours / sessions effacés à la main ne reviennent pas
                List<Session> kept = fr.rate.core.Reset.filterImported(r.sessions(), config);
                mayors.tagImported(kept);
                history.replaceImported(kept);
                StringBuilder sb = new StringBuilder(Lang.t("§aImport terminé §7: ") + kept.size() + " sessions, "
                        + r.recognised() + Lang.t(" messages reconnus dans ") + r.files() + Lang.t(" fichiers de log."));
                for (RateConfig.Activity a : config.activities) {
                    List<Session> list = new java.util.ArrayList<>();
                    for (Session s : kept) if (s.activity.equals(a.id)) list.add(s);
                    if (list.isEmpty()) continue;
                    Session tot = Stats.total(list, a.id);
                    sb.append("\n§6").append(a.name).append(" §7: ").append(list.size()).append(" sessions, ")
                            .append(Stats.duration(tot.activeMs)).append(", ").append(tot.get(a.rateBase)).append(" ").append(a.rateBase);
                }
                text = sb.toString();
            } catch (Exception e) {
                text = Lang.t("§cImport impossible : ") + e.getMessage();
            }
            final String done = text;
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                saveConfig(); // l'import a aussi relu l'état des RNG Meters dans les logs
                if (mc.player != null) mc.player.sendSystemMessage(msg(done));
            });
        }, "Rate-import");
        t.setDaemon(true);
        t.start();
    }

    /** Une seule fois : relit dans les logs le vrai tier des boss déjà comptés. Rien d'autre ne change dans les sessions. */
    private static void fixSlayerTiers() {
        if (config.slayerTiersV2) return;
        if (history.all().stream().noneMatch(s -> s.get("bosses") > 0)) {
            config.slayerTiersV2 = true;
            return;
        }
        Thread t = new Thread(() -> {
            try {
                RateConfig copy = RateConfig.load(dir.resolve("rules.json")); // le rejeu ne touche pas aux vrais réglages
                LogImporter.Result r = LogImporter.run(FabricLoader.getInstance().getGameDir().resolve("logs"), copy, new Prices(copy),
                        System.currentTimeMillis(), java.time.ZoneId.systemDefault());
                int n = history.retier(r.sessions());
                System.out.println("[Rate] tiers de slayer corrigés dans " + n + " sessions");
                Minecraft.getInstance().execute(() -> {
                    config.slayerTiersV2 = true;
                    saveConfig();
                });
            } catch (Exception e) {
                System.err.println("[Rate] tiers de slayer non relus : " + e);
            }
        }, "Rate-tiers");
        t.setDaemon(true);
        t.start();
    }

    private static final java.util.regex.Pattern DEBUG_KEYWORDS = java.util.regex.Pattern.compile(
            "(?i)dug|burrow|griffin|DROP!|SLAYER|Magic Find|Mythological|Inquisitor|Minos");

    /** /rate debug : montre ce qui est compté, et les messages probablement utiles qui ne le sont pas. */
    private static void debugMessage(String raw, String result) {
        String clean = Tracker.clean(raw);
        if (result == null && !DEBUG_KEYWORDS.matcher(clean).find()) return;
        if (clean.startsWith("[Rate")) return;
        String line = result != null ? "§a✔ " + result : Lang.t("§7✘ ignoré : §f") + clean;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("§8[Rate debug] " + line));
        });
    }

    private static java.util.Set<String> iconNamesCache = java.util.Set.of();
    private static long iconNamesAt;

    /** Objets dont on veut l'icône : dyes, loots connus, objets déjà drop. Recalculé toutes les 30 s. */
    private static java.util.Set<String> iconNames() {
        long now = System.currentTimeMillis();
        if (now - iconNamesAt > 30_000) {
            java.util.Set<String> set = new java.util.HashSet<>();
            for (DyeCalc.Dye d : DyeCalc.dyes()) set.add(d.name());
            for (RateConfig.Activity a : config.activities) set.addAll(a.knownLoot);
            set.addAll(config.itemPrices.keySet());
            for (Session s : history.all()) set.addAll(s.drops.keySet());
            iconNamesCache = set;
            iconNamesAt = now;
        }
        return iconNamesCache;
    }

    /** Sessions (historique + en cours) d'une activité, ou de tout un groupe ("fishing"). */
    static List<Session> sessionsFor(String activityOrGroup) {
        List<Session> list = new java.util.ArrayList<>();
        for (RateConfig.Activity a : config.activities) {
            if (!a.id.equals(activityOrGroup) && (a.virtual || !activityOrGroup.equals(a.group))) continue;
            list.addAll(history.of(a.id));
            Session open = tracker.current(a.id);
            if (open != null) list.add(open);
        }
        return list;
    }

    /** Ouvre un écran au prochain tick (depuis un menu du jeu, un clic, une commande…). */
    static void openLater(java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> screen) {
        pendingScreen = screen;
    }

    /** Prix d'un carburant de minion : ton prix (achat ou craft) s'il est saisi, sinon le marché. */
    static double fuelPrice(String key) {
        if (key == null) return 0;
        double fuel = priceOf(key);
        // une dose par minion et par 24 h, comme le carburant Hypergolic : elle en fait partie
        return fuel > 0 && fr.rate.core.InfernoModel.usesEyedrops(key, config.minionEyedrops) ? fuel + priceOf(fr.rate.core.InfernoModel.EYEDROPS) : fuel;
    }

    /** Ton prix, sinon celui du marché ; 0 si aucun. */
    static double priceOf(String key) {
        double mine = manualFuelPrice(key);
        return mine > 0 ? mine : Math.max(0, prices.quote(key, Prices.Source.AUTO).price());
    }

    /** Ton prix saisi pour ce carburant, 0 sinon. */
    static double manualFuelPrice(String key) {
        RateConfig.ItemPrice p = key == null ? null : config.itemPrices.get(key);
        return p != null && "MANUAL".equals(p.source) && p.manual > 0 ? p.manual : 0;
    }

    static void setManualFuelPrice(String key, double v) {
        RateConfig.ItemPrice p = config.itemPrice(key);
        p.source = v > 0 ? "MANUAL" : "AUTO";
        p.manual = Math.max(0, v);
    }

    /** Dernier effacement, pour le bouton « Annuler » (tant que le jeu est ouvert). */
    static fr.rate.core.Reset.Undo lastReset;

    /**
     * Efface les stats visées (tout, une section, un boss/lieu, un jour ou une session).
     * Garde les réglages, les prix, les sons et l'état des RNG Meters. Une copie de l'historique est gardée.
     * @return nombre de sessions effacées
     */
    static int reset(fr.rate.core.Reset.Scope scope) {
        lastReset = fr.rate.core.Reset.apply(scope, history, tracker, config, java.time.ZoneId.systemDefault(), System.currentTimeMillis());
        RateHud.lootScroll = 0;
        RateHud.treasureScroll = 0;
        saveConfig();
        DropLog.write((scope.full() ? "HARD RESET" : "EFFACEMENT " + scope.title()) + " : " + lastReset.count() + " session(s)");
        return lastReset.count();
    }

    /** Annule le dernier effacement. */
    static void undoReset() {
        if (lastReset == null) return;
        fr.rate.core.Reset.undo(lastReset, history, tracker, config);
        DropLog.write("ANNULATION de l'effacement " + lastReset.scope().title());
        lastReset = null;
        saveConfig();
    }

    /** Hard reset : efface toutes les stats de tracking. @return nombre de sessions effacées */
    static int hardReset() {
        return reset(fr.rate.core.Reset.Scope.all());
    }

    /** Remet à zéro les sessions en cours (sans les enregistrer). @return nombre de sessions effacées */
    static int resetSessions() {
        int n = 0;
        for (Session s : new java.util.ArrayList<>(tracker.openSessions())) if (tracker.discard(s.activity)) n++;
        RateHud.lootScroll = 0;
        RateHud.treasureScroll = 0;
        return n;
    }

    /** Efface le loot de toutes les sessions de pêche (historique + en cours). */
    static int clearFishingLoot() {
        int n = history.clearLoot(s -> {
            RateConfig.Activity a = config.activity(s.activity);
            return a != null && "fishing".equals(a.group);
        });
        for (RateConfig.Activity a : config.activities) {
            if (!"fishing".equals(a.group) || a.virtual) continue;
            Session live = tracker.current(a.id);
            if (live != null) {
                fr.rate.core.History.clearLoot(live);
                n++;
            }
        }
        return n;
    }

    /** Kills actuels d'une activité (Bestiary + Rate), pour le suivi des dyes. */
    static java.util.Map<String, Long> killsFor(String activity) {
        List<Session> list = sessionsFor(activity);
        return DyeTracking.effectiveKills(DyeTracking.ofActivity(DyeTracking.rateTotals(list, config), activity), config);
    }

    /** Kills actuels (Bestiary + Rate) pour le suivi des dyes. */
    static java.util.Map<String, Long> killsNow() {
        List<Session> all = new java.util.ArrayList<>(history.all());
        all.addAll(tracker.openSessions());
        return DyeTracking.effectiveKills(DyeTracking.rateTotals(all, config), config);
    }

    /** Un drop vient d'être compté : suivi des dyes + animation si c'est un drop rare. */
    private static void onDrop(fr.rate.core.DropEvent e) {
        DyeCalc.Dye dye = DyeCalc.byName(e.item());
        if (dye != null) {
            DyeTracking.onDyeDropped(e.item(), config, killsFor(dye.activity()));
            saveConfig();
        }
        RateConfig.Activity a = config.activity(e.activity());
        if ((DyeAnimation.isDye(e.item()) ? config.dyeAnimation : config.rareAnimation) && fr.rate.core.RareDrops.isRare(e, a, prices)) {
            Minecraft.getInstance().execute(() -> RareDropAnimation.trigger(e));
        }
    }

    /** Au lancement : les dyes déjà présents dans l'historique (ex. importés) comptent comme obtenus. */
    private static void readDyeAddons() {
        if (config.dyeAddonsRead) return;
        java.nio.file.Path f = dir.resolveSibling("dyeaddons").resolve("data.json");
        if (!java.nio.file.Files.exists(f)) return;
        try (java.io.Reader r = java.nio.file.Files.newBufferedReader(f)) {
            DyeTracking.importOwned(com.google.gson.JsonParser.parseReader(r).getAsJsonObject(), config);
            config.dyeAddonsRead = true;
            saveConfig();
        } catch (java.io.IOException | RuntimeException e) {
            System.err.println("[Rate] dyeaddons/data.json illisible : " + e);
        }
    }

    private static net.minecraft.core.BlockPos lastCrop;
    private static boolean cropsDirty;

    /** Un bloc que tu viens de casser toi-même. */
    private static void onBreak(net.minecraft.core.BlockPos pos, Object state) {
        String block = String.valueOf(state);
        if (fr.rate.core.Crops.mature(block)) Sounds.did(fr.rate.core.SoundPlace.FARMING);
        else if (block.contains("_log") || block.contains("_wood") || block.contains("_stem")) Sounds.did(fr.rate.core.SoundPlace.FORAGING);
        if (!fr.rate.core.Crops.here(tracker.area.get()) || pos.equals(lastCrop) || !fr.rate.core.Crops.mature(String.valueOf(state))) return;
        lastCrop = pos.immutable();
        config.dyeCounts.merge(fr.rate.core.Crops.KEY, 1L, Long::sum);
        cropsDirty = true;
    }

    private static void syncOwnedDyes() {
        for (DyeCalc.Dye d : DyeCalc.dyes()) {
            long n = 0;
            for (Session s : history.all()) n += s.drops.getOrDefault(d.name(), 0L);
            if (n > config.dyeOwned.getOrDefault(d.name(), 0L)) config.dyeOwned.put(d.name(), n);
        }
    }

    /** Petit résumé dans le chat quand une session se termine. */
    private static void announce(Session s) {
        Minecraft mc = Minecraft.getInstance();
        RateConfig.Activity a = config.activity(s.activity);
        if (a == null) return;
        String text = a.name + Lang.t(" terminé : §f") + s.get(a.rateBase) + " " + a.rateBase
                + Lang.t(" §7en ") + Stats.duration(s.activeMs)
                + " (" + Stats.fmt(Stats.perHour(s, a.rateBase)) + "/h, profit " + Stats.fmt(Stats.profit(s, prices)) + ")";
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(msg(text));
        });
    }
}

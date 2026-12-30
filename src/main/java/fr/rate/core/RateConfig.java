package fr.rate.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Configuration du mod, stockée dans config/rate/rules.json.
 * Toutes les détections passent par des regex éditables : si Hypixel change
 * un message, il suffit de modifier le fichier puis de faire /rate reload.
 */
public class RateConfig {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Version des règles par défaut. Quand elle augmente, les règles de détection sont mises à jour
     *  automatiquement (les réglages du HUD et des prix sont conservés). */
    public static final int CURRENT_VERSION = 9;
    public int version = 0;

    public boolean hudEnabled = true;
    /** Animation à l'écran pour les drops rares (seuils par activité), avec ou sans son. */
    public boolean rareAnimation = true;
    public boolean rareSound = true;
    /** Slayers : une roulette défile avant de montrer le drop rare. */
    public boolean slayerRoulette = true;
    /** Sea creatures dont le message de capture est caché dans le chat (toujours comptées). */
    public java.util.Set<String> hiddenCatches = new java.util.LinkedHashSet<>();
    /**
     * Couper au lancement les animations de drop des autres mods. Absent = pas encore choisi : rien n'est coupé,
     * sauf si Rate le faisait déjà (anciennes versions) — voir {@link OtherMods#enabled}.
     */
    public Boolean muteOtherMods;
    /** Quand la coupure est activée : les mods dont on garde quand même les animations ({@link OtherMods}). */
    public java.util.Set<String> keepAnimations = new java.util.LinkedHashSet<>();
    /** Fonctions des autres mods que l'utilisateur a coupées parce que Rate les fait déjà : « mod:chemin du réglage » ({@link Rivals}). */
    public java.util.Set<String> modOff = new java.util.LinkedHashSet<>();
    /** Les mesures faussées par les piles vendues par l'entonnoir ont été remises à zéro. */
    public boolean minionHopperFixed;
    /** Animation des drops : centre de l'objet (en part de l'écran, 0 à 1) et taille. Se règle dans l'éditeur des HUD. */
    public float animX = 0.5f, animY = 0.36f, animScale = 1f;
    /** Barre d'options du HUD dans l'inventaire : place (-1 = automatique, sous le HUD) et taille. Se règle dans l'éditeur. */
    public int barX = -1, barY = -1;
    public float barScale = 1f;
    /** Animation des dyes : à part des autres drops, avec sa propre place, sa taille et sa durée. */
    public boolean dyeAnimation = true;
    public float dyeAnimX = 0.5f, dyeAnimY = 0.36f, dyeAnimScale = 1f;
    public int dyeAnimMs = 15_000;
    /** Contour des sea creatures selon le lootshare : OFF, ou la rareté minimale (COMMON = toutes). */
    public String shareOutline = "COMMON";
    /** Prévenir quand l'aura de la Blaze armor ne donne plus de lootshare. */
    public boolean shareLost = true;
    /** Pendant ton boss de slayer, ne pas dessiner les autres mobs ni les boss des autres. */
    public boolean slayerHide;
    /** Teinter en bleu ciel les mobs touchés par un Extremely Real Shuriken. */
    public boolean shurikenTint = true;
    /** Nombre de joueurs qui ont le lootshare, à côté du nom du mob : OFF, ou la rareté minimale. */
    public String shareCount = "EPIC";
    /** Sea creatures rendues invisibles, et quand : NEVER, PARTY (en party) ou ALWAYS. */
    public java.util.Set<String> hiddenMobs = new java.util.LinkedHashSet<>();
    public String hideMobsWhen = "PARTY";
    /** Ne jamais cacher les mobs que tu as pêchés toi-même. */
    public boolean keepOwnMobs = true;
    /** Durée du défilement de la roulette. */
    public int rouletteMs = 5000;
    public int hudX = 4;
    public int hudY = 40;
    /** Réglages modifiables en jeu avec /rate edit. */
    public float hudScale = 1.0f;
    /** en (par défaut), fr, ou AUTO (langue du jeu). */
    public String language = Lang.EN;
    /** L'anglais a remplacé « Automatique » comme langue de départ. */
    public boolean languageV2;
    public boolean hudBackground = true;

    /** Fond d'un type de HUD : diana, slayer, fishing, dyes ou minions. */
    public static class HudLook {
        /** null = pas encore choisi : l'ancien réglage commun. */
        public Boolean background;
        /** Opacité du fond en %, -1 = celle du style. */
        public int opacity = -1;
    }

    public Map<String, HudLook> hudLooks = new LinkedHashMap<>();

    public HudLook hudLook(String type) {
        return hudLooks.computeIfAbsent(type, k -> new HudLook());
    }

    public boolean hudBackground(String type) {
        HudLook l = hudLooks.get(type);
        return l == null || l.background == null ? hudBackground : l.background;
    }

    /** Opacité en %, ou {@code normal} si elle n'a pas été réglée. */
    public int hudOpacity(String type, int normal) {
        HudLook l = hudLooks.get(type);
        return l == null || l.opacity < 0 ? normal : Math.min(100, l.opacity);
    }
    /** Une des 3 parties du HUD (général, mobs, loot) : affichée ou non, position (-1 = automatique), taille. */
    public static class HudPart {
        public boolean enabled = true;
        public int x = -1;
        public int y = -1;
        public float scale = 1.0f;

        HudPart copy() {
            HudPart p = new HudPart();
            p.enabled = enabled;
            p.x = x;
            p.y = y;
            p.scale = scale;
            return p;
        }
    }

    public Map<String, HudPart> hudParts = new LinkedHashMap<>();
    /** Style du HUD : CARDS (fond arrondi), TEXT (texte seul), COMPACT (plus petit), LIST (façon SkyHanni / Feesh). */
    public String hudStyle = "CARDS";
    /** Lignes du HUD retirées avec la croix dans l'éditeur : « groupe/clé » (ex. "fishing/loot:Raw Cod"). */
    public java.util.Set<String> hudHidden = new java.util.LinkedHashSet<>();
    /** Place choisie à la main pour une ligne du HUD : la colonne et le rang dans cette colonne. */
    public static class HudPlace {
        public String part;
        public int index;
    }

    /** Lignes glissées ailleurs : « groupe/clé » (ex. "fishing/g:profit") → place. */
    public Map<String, HudPlace> hudPlaces = new LinkedHashMap<>();
    /** Compte dans le profit les Box of Whale Bait fabricables avec les drops de la session. */
    public boolean whaleBoxCraft = true;
    public static final List<String> HUD_PARTS = List.of("general", "mobs", "loot");

    /** Place et taille des HUD de chaque lieu (Hub, Glacite, Corpses…) ; les slayers partagent la même. */
    public Map<String, Map<String, HudPart>> hudZones = new LinkedHashMap<>();
    /** Dernier lieu de chaque groupe : un lieu jamais visité reprend sa mise en page. */
    public Map<String, String> hudLast = new LinkedHashMap<>();
    /** Lieu dont la mise en page est utilisée en ce moment (null = la mise en page de base). */
    public String hudZone;
    /** Parties enregistrées pour chaque lieu : les 3 colonnes et le HUD des dyes. */
    private static final List<String> ZONE_PARTS = List.of("general", "mobs", "loot", "dyes", "mine", "fishhp", "slayerhelp");

    public static String zoneOf(Activity a) {
        return "slayer".equals(a.group) ? "slayer" : a.id;
    }

    /** Passe à la mise en page de ce lieu ; la première fois, elle est copiée du dernier lieu du même genre. */
    public void useHudZone(Activity a) {
        String zone = zoneOf(a), group = a.group == null || a.group.isEmpty() ? a.id : a.group;
        if (zone.equals(hudZone) && hudZones.containsKey(zone)) return;
        ensureZone(a);
        hudZone = zone;
        hudLast.put(group, zone);
    }

    private void ensureZone(Activity a) {
        String group = a.group == null || a.group.isEmpty() ? a.id : a.group;
        if (!hudZones.containsKey(zoneOf(a))) hudZones.put(zoneOf(a), copyParts(hudZones.get(hudLast.get(group))));
    }

    /** Partie d'un lieu précis, sans changer le lieu affiché. */
    public HudPart hudPart(Activity a, String key) {
        ensureZone(a);
        return hudZones.get(zoneOf(a)).computeIfAbsent(key, k -> basePart(k).copy());
    }

    private Map<String, HudPart> copyParts(Map<String, HudPart> from) {
        Map<String, HudPart> out = new LinkedHashMap<>();
        for (String k : ZONE_PARTS) {
            HudPart p = from == null ? null : from.get(k);
            out.put(k, (p == null ? basePart(k) : p).copy());
        }
        return out;
    }

    /** Donne la mise en page du lieu montré à tous les lieux du même groupe. */
    public void copyHudToGroup(String group) {
        Map<String, HudPart> from = hudZones.get(hudZone);
        if (from == null) return;
        for (Activity a : activities) if (group.equals(a.group) && !zoneOf(a).equals(hudZone)) hudZones.put(zoneOf(a), copyParts(from));
    }

    /** Les 3 colonnes du lieu montré, comme au premier lancement. */
    public void resetHudZone(RateConfig d) {
        for (String k : HUD_PARTS) {
            if (hudZones.containsKey(hudZone)) hudZones.get(hudZone).put(k, d.basePart(k));
            else hudParts.remove(k);
        }
    }

    public HudPart hudPart(String key) {
        Map<String, HudPart> zone = hudZone == null ? null : hudZones.get(hudZone);
        return zone == null ? basePart(key) : zone.computeIfAbsent(key, k -> basePart(k).copy());
    }

    private HudPart basePart(String key) {
        HudPart p = hudParts.get(key);
        if (p == null) {
            p = new HudPart();
            if (key.equals("mobs")) p.enabled = hudShowRatios;
            if (key.equals("loot")) p.enabled = hudShowDrops;
            p.scale = hudScale;
            if (key.equals("general")) {
                p.x = hudX;
                p.y = hudY;
            }
            if (key.equals("fishhp")) { // x = -1 : au milieu de l'écran
                p.x = -1;
                p.y = 24;
                p.scale = 1;
            }
            if (key.equals("slayerhelp")) { // au milieu, sous les barres de boss
                p.x = -1;
                p.y = 40;
                p.scale = 1;
            }
            if (key.equals("mine")) {
                p.x = 4;
                p.y = 150;
                p.scale = 1;
            }
            if (key.equals("dyes")) {
                p.x = dyeHudX;
                p.y = dyeHudY;
                p.scale = dyeHudScale;
            }
            hudParts.put(key, p);
        }
        return p;
    }

    public boolean hudShowRatios = true;
    public boolean hudShowDrops = true;
    public boolean hudShowProfit = true;
    /** true = colonnes côte à côte (Général | Mobs | Loot), false = une seule liste. */
    public boolean hudColumns = true;
    /** Portée du HUD : SESSION (session en cours), EVENT (événement / mandat en cours) ou TOTAL. */
    public String hudScope = "SESSION";
    /** Nombre maximum d'objets par colonne de loot. */
    public int hudMaxItems = 6;
    /** Tri des loots : VALUE (plus cher), COUNT (plus drop), RARE (plus rare). */
    public String hudLootSort = "VALUE";
    /** Calculateur de dyes (/rate dyes) : -1 = MF moyenne lue dans tes drops. */
    public double dyeMf = -1;
    public int dyeLooting = 0;
    public boolean dyeClover = false, dyeBucket = false, dyeMiracle = false, dyePalette = false;

    /**
     * Vincent (Garden) : chaque année SkyBlock, 2 dyes ont un taux ×2 et 1 dye ×3.
     * Les boosts ne valent que pour l'année {@code vincentYear} ; modifiables dans /rate dyes.
     * Valeurs par défaut : année 531 (wiki Hypixel SkyBlock, page Vincent/Events).
     */
    public int vincentYear = 531;
    /** D'où viennent ces boosts : GAME (menu de Vincent), WIKI, MANUAL, ou vide. */
    public String vincentSource = "";
    public Map<String, Integer> vincentBoosts = new LinkedHashMap<>(Map.of(
            "Mythological Dye", 2, "Mango Dye", 2, "Cyclamen Dye", 3));

    /** Multiplicateur Vincent d'un dye pour l'année SkyBlock donnée (1 si l'info date d'une autre année). */
    public int vincentBoost(String dye, int currentYear) {
        if (currentYear != vincentYear) return 1;
        return Math.max(1, vincentBoosts.getOrDefault(dye, 1));
    }

    /** Essais comptés hors des trackers (dés, visiteurs, arbres…) et nombres entrés à la main, pour les dyes. */
    public Map<String, Long> dyeCounts = new LinkedHashMap<>();

    // ---- mineshafts : waypoints
    /** Tous les endroits possibles d'un corpse dans ce type de mineshaft. */
    public boolean corpseSpots = true;
    /** Corpses que tu as vus. */
    public boolean corpseFound = true;
    /** Positions envoyées par la party (chat). */
    public boolean partyWaypoints = true;
    /** Corpses partagés entre joueurs de Rate dans le même mineshaft, par le serveur de Rate. */
    public boolean corpseSync = true;
    // ---- pêche : alerte et barres de vie
    /** Alerte quand un membre de la party pêche une sea creature de cette rareté ou plus (OFF = jamais). */
    public String fishAlert = "LEGENDARY";
    /** La même alerte pour les tiennes. */
    public boolean fishAlertOwn = false;
    /** Barres de vie des sea creatures de cette rareté ou plus (OFF = jamais). */
    public String fishHp = "LEGENDARY";
    // ---- minage : infos, alertes et aides
    public boolean mineHudEnabled = true;
    /** Réglages éteints : « hud:pity », « alert:cold », « help:fetchur »… */
    public java.util.Set<String> mineOff = new java.util.LinkedHashSet<>(List.of("alert:ability"));
    /** Froid à partir duquel prévenir. */
    public int coldAlert = 50;
    // ---- slayers : aide pendant le combat
    public boolean slayerHelp = true;
    /** Réglages éteints : « hud:time », « inferno:pillar », « mark:boss »… */
    public java.util.Set<String> slayerOff = new java.util.LinkedHashSet<>();
    /** Meilleurs temps, en ms (« INFERNO 4 »). */
    public Map<String, Long> slayerBest = new LinkedHashMap<>();
    // ---- party finder (/rpf)
    /** Adresse du serveur, vide = celle du dépôt GitHub. */
    public String partyServer = "";
    public String partyCat = "fishing";
    public String partyNote = "";
    public int partyMax = 6;
    public int partyLevel;
    public long partyStat;
    public Map<String, String> partyPlace = new LinkedHashMap<>();

    // ---- HUD des dyes (façon dye addon)
    public boolean dyeHudEnabled = true;
    /** Le HUD montre les dyes de ce que tu fais ; sinon (ou si rien ne correspond) ta liste. */
    public boolean dyeHudAuto = true;
    public int dyeHudX = 4;
    public int dyeHudY = 160;
    public float dyeHudScale = 1.0f;
    public List<String> dyeHudList = new ArrayList<>(List.of("Mythological Dye", "Celeste Dye"));
    /** Tier de boss choisi par dye de slayer (index 0 = Tier I). */
    /** Tiers des anciennes sessions de slayer relus dans les logs (avant la 1.10.2, un tier V comptait comme IV). */
    public boolean slayerTiersV2;
    public Map<String, Integer> dyeTier = new LinkedHashMap<>();
    /** Dyes obtenus (comptés quand le drop passe dans le chat). */
    public Map<String, Long> dyeOwned = new LinkedHashMap<>();
    /** Kills au moment du dernier drop de chaque dye : la barre repart de là. */
    public Map<String, Map<String, Long>> dyeBaseline = new LinkedHashMap<>();
    /** Visiteurs du Garden : nombre de visites écrit par le jeu, et leur rareté. */
    public Map<String, Long> visitorVisits = new LinkedHashMap<>();
    public Map<String, String> visitorRarity = new LinkedHashMap<>();
    /** Dernier Overbloom lu dans le chat : il augmente les dyes des cultures et des pests. */
    public double overbloom = 0;
    /** Les dyes déjà obtenues ont été reprises du mod DyeAddons (une seule fois). */
    public boolean dyeAddonsRead = false;
    // ---- minions
    /** Panneau de calcul dans le menu d'un minion. */
    public boolean minionMenuHud = true;
    /** Panneau du menu de minion : false = l'essentiel seulement, true = avec tous les détails du calcul. */
    public boolean minionMenuDetails = false;
    /** Coffres de minion relus depuis zéro (des menus étaient pris pour des coffres). */
    public boolean minionChestsV2 = false;
    /** HUD des minions proches (sur ton île). */
    public boolean minionHudEnabled = true;
    public int minionHudX = 4;
    public int minionHudY = 230;
    public float minionHudScale = 1.0f;
    /** Distance (blocs) du HUD des minions proches. */
    public int minionHudRange = 20;
    /** Capsaicin Eyedrops sur tes Inferno Minions (+30 % de chance des objets rares). */
    public boolean minionEyedrops = false;
    /** Configuration du calculateur « Minion rentable ». */
    public MinionProfit.Setup minionSetup = new MinionProfit.Setup();

    /** Kills des sessions effacées (effacement partiel) : ils comptent toujours pour la progression des dyes. */
    public Map<String, Long> dyeKillOffset = new LinkedHashMap<>();
    /** Périodes effacées par l'utilisateur : l'import des logs ne les fait pas revenir. */
    public List<Reset.Erased> erased = new ArrayList<>();
    /** Kills lus dans le Bestiary (clé "mob:Nom"), et compteurs Rate au moment de la lecture. */
    public Map<String, Long> bestiaryKills = new LinkedHashMap<>();
    public Map<String, Long> bestiaryRateAtRead = new LinkedHashMap<>();
    public long bestiaryReadAt = 0;

    /** Modèles d'item vus en jeu (nom -> "namespace:chemin"), pour redessiner les vraies icônes. */
    public Map<String, String> itemModels = new LinkedHashMap<>();
    /** Textures de têtes vues en jeu (nom -> valeur base64), pour redessiner les têtes après un redémarrage. */
    public Map<String, String> itemSkins = new LinkedHashMap<>();

    public int dyeTierIndex(String dye, int sources) {
        return Math.max(0, Math.min(sources - 1, dyeTier.getOrDefault(dye, 3)));
    }

    public double dyeBonusPct() {
        return (dyeClover ? 4 : 0) + (dyeBucket ? 1 : 0) + (dyeMiracle ? 1 : 0) + (dyePalette ? 1 : 0);
    }

    /** Affiche dans le chat ce que le mod reconnaît (/rate debug). */
    /** RNG Meter de chaque slayer, mis à jour par le chat (pas besoin d'ouvrir le menu). */
    public Map<String, RngMeter.State> rngMeters = new LinkedHashMap<>();

    /** Calculateur de coûts des slayers (shurikens, quêtes). */
    public static class SlayerCosts {
        public double shurikensPerBoss = 1;
        /** -1 = automatique (2 Sun Gecko Essence). */
        public double shurikenPrice = -1;
        public boolean questCost = true;
        /** Perk « Slashed Pricing » d'Aatrox : quêtes à moitié prix. */
        public boolean aatrox = false;
    }

    public SlayerCosts slayerCosts = new SlayerCosts();

    /** Calculateur de coûts de la pêche : appâts consommés (un par lancer, moins la préservation). */
    public static class FishingCosts {
        public boolean enabled = true;
        /** Appât compté quand aucun n'a été vu sur le bouchon au lancer (null = aucun). */
        public String defaultBait = null;
        /** % de chance de ne pas consommer l'appât (Bait Preservation). */
        public double preservation = 0;
    }

    public FishingCosts fishingCosts = new FishingCosts();
    /** Les anciens compteurs d'appâts (lus dans l'inventaire, faux) ont été retirés de l'historique. */
    public boolean baitV2 = false;
    /** Le loot de pêche compté en double par les anciennes versions a été effacé. */
    public boolean fishingLootReset = false;
    public Map<String, long[]> questCosts = Costs.defaultQuestCosts();

    /** Réglage de l'animation des drops rares pour une activité (écran « Animations »). */
    public static class AnimRule {
        public boolean enabled = true;
        /** Valeur minimale du drop (0 = pas de seuil de valeur). */
        public double minValue = 1_000_000;
        /** Animation sur les messages « PRAY TO RNGESUS » / « RNGESUS INCARNATE ». */
        public boolean rngesus = true;
    }

    /** Animations par activité ; absent = valeurs par défaut de l'activité. */
    public Map<String, AnimRule> animations = new LinkedHashMap<>();
    /** Animation forcée par objet (écran des prix) : true = toujours, false = jamais ; absent = règle de l'activité. */
    public Map<String, Boolean> itemAnimation = new LinkedHashMap<>();
    /** Noter chaque son joué (écran des sons). Les règles (couper, remplacer) marchent même si c'est coupé. */
    public boolean soundCapture = true;

    public AnimRule animRule(Activity a) {
        AnimRule r = animations.get(a.id);
        if (r != null) return r;
        r = new AnimRule();
        r.minValue = a.rareMinValue > 0 ? a.rareMinValue : 1_000_000;
        r.rngesus = !a.rareKeywords.isEmpty() || "slayer".equals(a.group);
        return r;
    }

    /** Règle d'un son du jeu (par id, ex. "minecraft:entity.experience_orb.pickup"). */
    public static class SoundRule {
        /** NORMAL, MUTE (coupé) ou REPLACE (remplacé par {@link #sound}). */
        public String mode = "NORMAL";
        /** Son de remplacement : id Minecraft, ou "file:nom.ogg" (dossier config/rate/sounds). */
        public String sound;
        /** Volume en % (100 = inchangé). */
        public int volume = 100;
        /** Hauteur en % (100 = inchangée). */
        public int pitch = 100;

        public boolean isDefault() {
            return "NORMAL".equals(mode) && volume == 100 && pitch == 100;
        }
    }

    public Map<String, SoundRule> soundRules = new LinkedHashMap<>();
    /** Règles limitées à une source : clé "Sea Walker|minecraft:entity.zombie.hurt" (prioritaires sur les règles globales). */
    public Map<String, SoundRule> sourceRules = new LinkedHashMap<>();
    /** Sources dont tous les sons sont coupés (ex. "Sea Walker"). */
    public Map<String, Boolean> mutedSources = new LinkedHashMap<>();
    /** Menus repliés / dépliés de l'écran des sons (clés dont l'état diffère de l'état par défaut). */
    public java.util.Set<String> soundUiToggled = new java.util.LinkedHashSet<>();

    /** Type de mob du jeu de chaque mob vu (« Moogma » → « mooshroom »), pour connaître ses sons. */
    public Map<String, String> mobTypes = new LinkedHashMap<>();

    /** Règle qui s'applique à ce son joué par cette source (null = rien à changer). */
    public SoundRule ruleFor(String id, String source) {
        if (source != null) {
            if (Boolean.TRUE.equals(mutedSources.get(source))) {
                SoundRule mute = new SoundRule();
                mute.mode = "MUTE";
                return mute;
            }
            SoundRule scoped = sourceRules.get(source + "|" + id);
            if (scoped != null && !scoped.isDefault()) return scoped;
        }
        return soundRules.get(id);
    }


    /**
     * Règle d'un son selon ce que tu fais. En pêchant, les réglages par créature passent d'abord ; ensuite ceux du lieu.
     * @param place clé de {@link SoundPlace}
     */
    public SoundRule ruleFor(String id, String source, boolean fishing, String place) {
        SoundRule r = fishing && source != null ? ruleFor(id, source) : null;
        if (r != null && r != soundRules.get(id)) return r;
        if (place != null && !place.isEmpty()) {
            String who = SoundPlace.scope(place, source == null ? SoundPlace.FAMILY + SoundNames.family(id) : source);
            if (Boolean.TRUE.equals(mutedSources.get(SoundPlace.scope(place, null))) || Boolean.TRUE.equals(mutedSources.get(who))) {
                SoundRule mute = new SoundRule();
                mute.mode = "MUTE";
                return mute;
            }
            SoundRule scoped = sourceRules.get(who + "|" + id);
            if (scoped != null && !scoped.isDefault()) return scoped;
            if (mutedEverywhere(id, place) && scoped != null) return null; // rallumé exprès ici
            if (!mutedEverywhere(id, place) && soundRules.get(id) != null && "MUTE".equals(soundRules.get(id).mode)) return null;
        }
        return soundRules.get(id);
    }

    /** Activités (« Mining »…) où les sons coupés « partout » s'entendent quand même. */
    public java.util.Set<String> soundFree = new java.util.LinkedHashSet<>();

    /** Ce son est-il muet ici à cause d'un réglage « partout » ? */
    public boolean mutedEverywhere(String id, String place) {
        SoundRule g = soundRules.get(id);
        return g != null && "MUTE".equals(g.mode) && !soundFree.contains(SoundPlace.activity(place));
    }

    /** Alerte sonore de Rate (voir {@link Alerts}). */
    public static class Alert {
        public boolean enabled;
        public String sound;
        public int volume = 100;
        public int pitch = 100;
    }

    public Map<String, Alert> alerts = new LinkedHashMap<>();

    public boolean debug = false;
    /** Fréquence de mise à jour des prix (Bazaar, AH). */
    public int bazaarRefreshMinutes = 10;
    /** Source des prix « lowest BIN » de l'AH (JSON id -> prix). Hypixel n'en fournit pas directement. */
    public String ahPriceUrl = "https://moulberry.codes/lowestbin.json";
    /** Scan direct de l'AH officiel (api.hypixel.net, toutes les pages, en arrière-plan). 0 = désactivé. */
    public int ahScanMinutes = 20;
    /** Réglage de prix par objet (nom affiché dans le chat), modifiable en jeu avec /rate prices. */
    public Map<String, ItemPrice> itemPrices = new LinkedHashMap<>();
    /** Nom affiché dans le chat -> ID produit du Bazaar, quand la conversion automatique ne marche pas. */
    public Map<String, String> itemIds = new LinkedHashMap<>();
    /** Ancien format (gardé pour compatibilité) : utilise plutôt itemPrices. */
    public Map<String, Double> manualPrices = new LinkedHashMap<>();
    /** Règles de drops communes : le drop est attribué à l'activité active la plus récente. */
    public List<Rule> dropRules = new ArrayList<>();
    public List<Activity> activities = new ArrayList<>();

    public static class ItemPrice {
        /** AUTO, BAZAAR_SELL, BAZAAR_OFFER, AH, NPC, MANUAL ou NONE. */
        public String source = "AUTO";
        public double manual = 0;
    }

    public ItemPrice itemPrice(String item) {
        return itemPrices.computeIfAbsent(item, k -> new ItemPrice());
    }

    public static class Activity {
        public String id;
        public String name;
        /** Compteur qui sert de base aux taux de drop ("1 drop tous les X <base>"). */
        public String rateBase;
        /** Minutes sans événement avant de clôturer la session. */
        public int idleMinutes = 5;
        public List<Rule> rules = new ArrayList<>();
        public List<Ratio> ratios = new ArrayList<>();
        public List<String> hudKeys = new ArrayList<>();
        /** Animation de drop rare : valeur minimale du drop (0 = pas de seuil de valeur)… */
        public double rareMinValue = 0;
        /** …ou mots-clés dans le message de drop (ex. "PRAY TO RNGESUS"). */
        public List<String> rareKeywords = new ArrayList<>();
        /** Loots communs qui vont dans les sacks sans message "RARE DROP!" : lus dans les messages [Sacks]. */
        public List<String> sackLoot = new ArrayList<>();
        /** Groupe d'activités (ex. "slayer") pour les règles partagées. */
        public String group;
        /** Vue calculée sur les autres activités ({@link Spooky}) : pas de session à elle, exclue des totaux. */
        public boolean virtual;
        /** Slayers : XP de combat demandée -> tier ("10000" -> "IV"). */
        public Map<String, String> tierXp = new LinkedHashMap<>();

        /** Tier correspondant à l'XP demandée : valeur exacte, sinon le tier connu le plus proche. */
        public String tierFor(long xp) {
            String exact = tierXp.get(String.valueOf(xp));
            if (exact != null) return exact;
            String best = null;
            double bestDist = Double.MAX_VALUE;
            for (Map.Entry<String, String> e : tierXp.entrySet()) {
                double d = Math.abs(Math.log(xp) - Math.log(Long.parseLong(e.getKey())));
                if (d < bestDist) {
                    bestDist = d;
                    best = e.getValue();
                }
            }
            return best != null ? best : "?";
        }

        /** true = seuls les objets de knownLoot / sackLoot comptent (ignore Potato, Enchanted Bone…). */
        public boolean onlyKnownLoot = false;
        /** Objet -> compteur qui sert de base à son taux ("mob:Minos Hunter", "burrows"…). Par défaut : rateBase. */
        public Map<String, String> lootSource = new LinkedHashMap<>();
        /** Objets affichés dans la colonne « Trésors » au lieu de « Loot ». */
        public List<String> treasureLoot = new ArrayList<>();

        public boolean isLoot(String item) {
            return !onlyKnownLoot || knownLoot.contains(item) || sackLoot.contains(item);
        }

        public String sourceOf(String item) {
            return lootSource.getOrDefault(item, rateBase);
        }

        /** Tous les loots possibles de l'activité, pour régler leurs prix avant même de les avoir drop. */
        public List<String> knownLoot = new ArrayList<>();
    }

    /**
     * kind = "count" : incrémente chaque clé de {@code keys} ({name} est remplacé par le groupe nommé "name").
     * kind = "coins" : ajoute le groupe "coins" aux pièces gagnées.
     * kind = "drop"  : ajoute l'objet du groupe "item" (quantité = groupe "qty" ou 1).
     */
    public static class Rule {
        public String regex;
        public String kind = "count";
        public List<String> keys = new ArrayList<>();
        /** Règle partagée : ne s'applique que si la session la plus récente est de ce groupe (ex. "slayer"). */
        public String onlyGroup;
        private transient Pattern compiled;

        public Pattern pattern() {
            if (compiled == null) compiled = Pattern.compile(regex);
            return compiled;
        }

        static Rule of(String kind, String regex, String... keys) {
            Rule r = new Rule();
            r.kind = kind;
            r.regex = regex;
            r.keys = new ArrayList<>(List.of(keys));
            return r;
        }
    }

    /** Taux affiché en % : num divisé par den (deux clés de compteurs). */
    public static class Ratio {
        public String label;
        public String num;
        public String den;

        static Ratio of(String label, String num, String den) {
            Ratio r = new Ratio();
            r.label = label;
            r.num = num;
            r.den = den;
            return r;
        }
    }

    public Activity activity(String id) {
        for (Activity a : activities) if (a.id.equals(id)) return a;
        return null;
    }

    /** Compile toutes les regex pour signaler une erreur dès le chargement. */
    public void validate() {
        for (Rule r : dropRules) r.pattern();
        for (Activity a : activities) for (Rule r : a.rules) r.pattern();
    }

    /** Complète un rules.json déjà enregistré avec les loots et les IDs Bazaar ajoutés depuis (sans toucher à tes réglages). */
    private void updateFishingData() {
        FishingData fd = FishingData.get();
        for (FishingData.Location l : fd.locations) {
            Activity a = activity(l.id);
            if (a == null) continue;
            for (String x : l.loot) {
                if (!a.knownLoot.contains(x)) a.knownLoot.add(x);
                if (!a.sackLoot.contains(x)) a.sackLoot.add(x);
            }
        }
        for (Map.Entry<String, String> e : fd.ids.entrySet()) itemIds.putIfAbsent(e.getKey(), e.getValue());
    }

    /** Lieux de minage : toujours ceux de cette version (rien n'y est réglable dans rules.json). */
    private void addMining() {
        activities.removeIf(Mining::is);
        activities.addAll(Mining.activities());
        for (Map.Entry<String, String> e : Mining.ids().entrySet()) itemIds.putIfAbsent(e.getKey(), e.getValue());
    }

    /** Tiers et loot des slayers ajoutés par cette version, sans toucher au reste des règles de l'utilisateur. */
    private void updateSlayers() {
        for (Activity d : defaults().activities) {
            Activity a = "slayer".equals(d.group) ? activity(d.id) : null;
            if (a == null) continue;
            a.tierXp.putAll(d.tierXp);
            for (String l : d.knownLoot) if (!a.knownLoot.contains(l)) a.knownLoot.add(l);
        }
    }

    public static RateConfig load(Path file) throws IOException {
        if (Files.exists(file)) {
            RateConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), RateConfig.class);
            if (c == null) throw new IOException("fichier vide");
            if (c.version < CURRENT_VERSION) {
                RateConfig d = defaults();
                c.activities = d.activities;
                c.dropRules = d.dropRules;
                for (Map.Entry<String, String> e : d.itemIds.entrySet()) c.itemIds.putIfAbsent(e.getKey(), e.getValue());
                c.version = CURRENT_VERSION;
                c.save(file);
            }
            c.activities.removeIf(a -> Spooky.ID.equals(a.id) || AllFishing.ID.equals(a.id));
            c.activities.add(spooky());
            c.updateSlayers();
            c.addMining();
            c.updateFishingData();
            c.activities.add(allFishing(c.activities));
            c.validate();
            return c;
        }
        RateConfig c = defaults();
        c.save(file);
        return c;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
    }

    // ---------------------------------------------------------------- valeurs par défaut

    private static final String DIANA_MOBS = "Minos Inquisitor|Minos Champion|Minos Hunter|Minotaur|Gaia Construct|"
            + "Siamese Lynxes|Sphinx|Manticore|King Minos|Harpy|Cretan Bull|Stranded Nymph";

    /** Activité d'un slayer : quête lancée = "» Slay N Combat XP worth of <mobs>", boss tué = "<Type> Slayer LVL". */
    private static Activity slayer(String id, String name, String type, String mobs, Map<String, String> tierXp,
                                   List<String> sack, List<String> loot) {
        Activity a = new Activity();
        a.id = id;
        a.name = name;
        a.group = "slayer";
        a.rateBase = "bosses";
        a.idleMinutes = 6;
        a.rules.add(Rule.of("quest", "^» Slay (?<xp>[\\d,]+) Combat XP worth of " + mobs, "quests"));
        a.rules.add(Rule.of("count", "^(?:→ )?" + type + " Slayer LVL", "bosses", "tier:{tier}"));
        a.hudKeys.addAll(List.of("bosses", "fails"));
        a.rareKeywords.addAll(List.of("PRAY TO RNGESUS", "RNGESUS INCARNATE"));
        a.tierXp.putAll(new java.util.TreeMap<>(tierXp));
        a.sackLoot.addAll(sack);
        a.knownLoot.addAll(loot);
        return a;
    }

    /** Catégorie Spooky Festival (voir {@link Spooky}). */
    private static Activity spooky() {
        Activity a = new Activity();
        a.id = Spooky.ID;
        a.name = "Spooky";
        a.group = "fishing";
        a.virtual = true;
        a.rateBase = "spawned";
        a.hudKeys.add("spawned");
        a.onlyKnownLoot = true;
        a.knownLoot.addAll(FishingData.get().eventLoot);
        return a;
    }

    /** Toute la pêche réunie (voir {@link AllFishing}) : le loot de tous les lieux. */
    private static Activity allFishing(List<Activity> places) {
        Activity a = new Activity();
        a.id = AllFishing.ID;
        a.name = "Tout";
        a.group = "fishing";
        a.virtual = true;
        a.rateBase = "spawned";
        a.onlyKnownLoot = true;
        java.util.Set<String> loot = new java.util.LinkedHashSet<>(), hud = new java.util.LinkedHashSet<>();
        for (Activity p : places) {
            if (!"fishing".equals(p.group)) continue;
            loot.addAll(p.knownLoot);
            loot.addAll(p.sackLoot);
            hud.addAll(p.hudKeys);
            a.onlyKnownLoot &= p.onlyKnownLoot;
        }
        a.knownLoot.addAll(loot);
        a.hudKeys.addAll(hud);
        return a;
    }

    public static RateConfig defaults() {
        RateConfig c = new RateConfig();
        c.version = CURRENT_VERSION;

        // Messages de drop Hypixel : "RARE DROP! Chimera I (+250% ✯ Magic Find)",
        // "VERY RARE DROP!  (Scythe Blade) (+300% ✯ Magic Find)", "RARE DROP! You dug out a Griffin Feather!"
        c.dropRules.add(Rule.of("drop",
                "^(?:[A-Z ]+!\\s+)*[A-Z ]*DROP!\\s+(?:You dug out )?(?:an? )?(?:(?<qty>\\d+)x )?(?<item>.+?)(?:\\s*\\(\\+(?<mf>[\\d,.]+)%?\\s*\\S?\\s*Magic Find\\))?(?:\\s*\\([\\d.,]+% Chance\\))?!?$"));

        Activity diana = new Activity();
        diana.id = "diana";
        diana.name = "Diana";
        diana.rateBase = "mobs";
        diana.idleMinutes = 5;
        diana.rules.add(Rule.of("count", "^You dug out a Griffin Burrow!", "burrows"));
        diana.rules.add(Rule.of("count", "^You finished the Griffin burrow chain!", "burrows", "chains"));
        diana.rules.add(Rule.of("count",
                "You dug out (?:a |an |the )?(?<name>" + DIANA_MOBS + ")!?$", "mobs", "mob:{name}"));
        diana.rules.add(Rule.of("coins", "You dug out (?<coins>[\\d,]+) [Cc]oins!"));
        // Trésors sans "RARE DROP!" devant (ex. "You dug out a Griffin Feather!"), après les mobs et les pièces.
        diana.rules.add(Rule.of("drop",
                "^(?:[A-Za-z' ]+! )?You dug out (?:a |an |the )?(?:(?<qty>\\d+)x )?(?<item>(?!Griffin Burrow)[A-Z][^!]*?)!$"));
        diana.ratios.add(Ratio.of("Inquis", "mob:Minos Inquisitor", "mobs"));
        diana.ratios.add(Ratio.of("Manticore", "mob:Manticore", "mobs"));
        diana.ratios.add(Ratio.of("Sphinx", "mob:Sphinx", "mobs"));
        diana.ratios.add(Ratio.of("King Minos", "mob:King Minos", "mobs"));
        diana.hudKeys.addAll(List.of("burrows", "mobs"));
        diana.rareMinValue = 1_000_000;
        diana.onlyKnownLoot = true;
        diana.treasureLoot.addAll(List.of("Griffin Feather", "Mythos Fragment", "Braided Griffin Feather", "Myth the Fish"));
        for (String t : diana.treasureLoot) diana.lootSource.put(t, "burrows");
        // loot propre à chaque mob (wiki Hypixel SkyBlock, Mythological Ritual)
        String[][] byMob = {
                {"Minos Hunter", "Hilt of Revelations", "Minos Hunter Shard"},
                {"Siamese Lynxes", "Crochet Tiger Plushie"},
                {"Stranded Nymph", "Washed-up Souvenir"},
                {"Cretan Bull", "Cretan Urn", "Cretan Bull Shard"},
                {"Harpy", "Antique Remedies", "Harpy Shard"},
                {"Gaia Construct", "Dwarf Turtle Shelmet"},
                {"Minotaur", "Daedalus Stick", "Minotaur Shard"},
                {"Minos Champion", "Minos Relic"},
                {"Sphinx", "Brain Food", "Looting VII", "Sphinx Shard"},
                {"Minos Inquisitor", "Chimera I"},
                {"Manticore", "Fateful Stinger", "Manti-core"},
                {"King Minos", "Crown of Greed", "Shimmering Wool", "King Minos Shard"}};
        for (String[] row : byMob) for (int i = 1; i < row.length; i++) diana.lootSource.put(row[i], "mob:" + row[0]);
        diana.sackLoot.addAll(List.of("Ancient Claw", "Enchanted Ancient Claw", "Enchanted Gold Ingot", "Enchanted Gold"));
        diana.knownLoot.addAll(List.of(
                // trésors des burrows
                "Griffin Feather", "Mythos Fragment", "Braided Griffin Feather", "Myth the Fish",
                // drops communs des mobs
                "Ancient Claw", "Enchanted Ancient Claw", "Enchanted Gold Ingot", "Mythological Dye",
                // drops par mob
                "Hilt of Revelations", "Minos Hunter Shard", "Crochet Tiger Plushie", "Washed-up Souvenir",
                "Cretan Urn", "Cretan Bull Shard", "Antique Remedies", "Harpy Shard", "Dwarf Turtle Shelmet",
                "Daedalus Stick", "Minotaur Shard", "Minos Relic", "Brain Food", "Looting VII", "Sphinx Shard", "Chimera I",
                "Fateful Stinger", "Manti-core", "Crown of Greed", "Shimmering Wool", "King Minos Shard"));
        c.activities.add(diana);

        // ---- Slayers : une activité par boss (sessions, loot, graphiques et prix séparés)
        c.activities.add(slayer("revenant", "Revenant", "Zombie", "Zombies",
                Map.of("100", "I", "1000", "II", "2500", "III", "5000", "IV", "10000", "V"),
                List.of("Revenant Flesh", "Foul Flesh", "Revenant Viscera"),
                List.of("Revenant Flesh", "Revenant Viscera", "Foul Flesh", "Pestilence Rune I", "Undead Catalyst", "Smite VI", "Revenant Catalyst",
                        "Beheaded Horror", "Snake Rune I", "Scythe Blade", "Shard of the Shredded", "Warden Heart",
                        "Severed Hand", "Matcha Dye")));
        c.activities.add(slayer("tarantula", "Tarantula", "Spider", "Spiders",
                Map.of("250", "I", "650", "II", "1500", "III", "3000", "IV", "10000", "V"),
                List.of("Tarantula Web", "Tarantula Silk", "Toxic Arrow Poison"),
                List.of("Tarantula Web", "Tarantula Silk", "Toxic Arrow Poison", "Spider Catalyst", "Bane of Arthropods VI", "Bite Rune I",
                        "Fly Swatter", "Tarantula Talisman", "Digested Mosquito", "Brick Red Dye")));
        // XP de combat demandée par tier (wiki Hypixel SkyBlock, déc. 2026) ; le scoreboard corrige en jeu.
        c.activities.add(slayer("sven", "Sven", "Wolf", "Wolves",
                Map.of("750", "I", "2000", "II", "5000", "III", "10000", "IV", "20000", "V"),
                List.of("Wolf Tooth"),
                List.of("Wolf Tooth", "Hamster Wheel", "Spirit Rune I", "Critical VI", "Furball", "Red Claw Egg",
                        "Couture Rune I", "Grizzly Bait", "Grizzly Salmon", "Bowl of Fresh Air", "Slayen't Ring", "Ever Regenerating Heart",
                        "Nature Spirit", "Pointy Eye", "Soul of the Omega", "Plasma Nucleus", "Overflux Capacitor", "Golden Tooth", "Packmaster Shard",
                        "Celeste Dye")));
        c.activities.add(slayer("voidgloom", "Voidgloom", "Enderman", "Endermen",
                Map.of("2750", "I", "6600", "II", "11000", "III", "22000", "IV"),
                List.of("Null Sphere", "Twilight Arrow Poison"),
                List.of("Null Sphere", "Twilight Arrow Poison", "Endersnake Rune I", "Summoning Eye", "Mana Steal I",
                        "Transmission Tuner", "Null Atom", "Hazmat Enderman", "Pocket Espresso Machine", "Smarty Pants I",
                        "End Rune I", "Handy Blood Chalice", "Sinful Dice", "Exceedingly Rare Ender Artifact Upgrader",
                        "Etherwarp Merger", "Judgement Core", "Enchant Rune I", "Ender Slayer VII", "Byzantium Dye")));
        c.activities.add(slayer("inferno", "Inferno", "Blaze", "Blazes",
                Map.of("6000", "I", "10000", "II", "14000", "III", "28000", "IV"),
                // Derelict Ashe (jeton du boss) va directement dans le sack, sans message "RARE DROP!"
                List.of("Derelict Ashe", "Enchanted Blaze Powder"),
                List.of("Derelict Ashe", "Enchanted Blaze Powder", "Lavatears Rune I", "Wisp's Ice-Flavored Water I",
                        "Bundle of Magma Arrows", "Mana Disintegrator", "Scorched Books", "Kelvin Inverter",
                        "Blaze Rod Distillate", "Glowstone Distillate", "Magma Cream Distillate", "Nether Wart Distillate",
                        "Gabagool Distillate", "Archfiend Dice", "Duplex I", "High Class Archfiend Dice", "Fire Aspect IV",
                        "Flame Dye")));
        c.activities.add(slayer("riftstalker", "Riftstalker", "Vampire", "Vampires", Map.of(), List.of(), List.of()));

        // ---- Pêche : une activité par lieu (sea creatures, loot et prix du lieu)
        FishingData fd = FishingData.get();
        for (FishingData.Location l : fd.locations) {
            Activity a = new Activity();
            a.id = l.id;
            a.name = l.name;
            a.group = "fishing";
            a.rateBase = "spawned";
            a.idleMinutes = 5;
            a.hudKeys.addAll(List.of("spawned", "casts", "doubleHooks"));
            a.onlyKnownLoot = false; // la liste du lieu sert aux prix et aux sacks ; tous les drops restent affichés
            a.knownLoot.addAll(l.loot);
            a.sackLoot.addAll(l.loot);
            c.activities.add(a);
        }
        c.activities.add(spooky());
        c.addMining();
        c.activities.add(allFishing(c.activities));
        for (Map.Entry<String, String> e : fd.ids.entrySet()) c.itemIds.putIfAbsent(e.getKey(), e.getValue());

        // Règles partagées des slayers : appliquées à la session de slayer la plus récente.
        Rule fail = Rule.of("count", "^SLAYER QUEST FAILED!", "fails");
        fail.onlyGroup = "slayer";
        c.dropRules.add(0, fail);

        // Livres d'enchantement : le nom dans le chat ne correspond pas à l'ID Bazaar.
        c.itemIds.put("Chimera I", "ENCHANTMENT_ULTIMATE_CHIMERA_1");
        // Objets vendus à l'AH : mets ton propre prix (exemple à adapter).
        c.manualPrices.put("Minos Relic", 0.0);
        return c;
    }
}

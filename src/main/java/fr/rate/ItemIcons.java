package fr.rate;

import fr.rate.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;

/**
 * Vraies icônes des objets SkyBlock.
 * 1) Copie exacte de l'objet dès qu'il apparaît dans un menu ou ton inventaire (AH, Vincent, coffre...).
 * 2) Sinon, objet reconstruit tout seul : modèle du pack SkyBlock ou tête texturée, d'après la liste
 *    embarquée dans le mod (rate_items.json, tirée du dépôt NEU), puis l'API officielle des items.
 * 3) Sinon, icône dessinée (fiole de la couleur du dye, ou carré de couleur).
 */
public final class ItemIcons {
    private static final Map<String, ItemStack> CACHE = new HashMap<>();
    /** Noms dont on a une copie exacte vue en jeu (prioritaire sur les icônes reconstruites). */
    private static final java.util.Set<String> CAPTURED = new java.util.HashSet<>();

    private ItemIcons() {}

    /** Enregistre les objets visibles dont le nom nous intéresse (appelé quelques fois par seconde). */
    static void capture(Minecraft mc, java.util.Set<String> wanted) {
        if (wanted.isEmpty()) return;
        if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) {
            for (Slot slot : screen.getMenu().slots) offer(slot.getItem(), wanted);
        }
        if (mc.player != null) {
            var inv = mc.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) offer(inv.getItem(i), wanted);
        }
    }

    private static void offer(ItemStack stack, java.util.Set<String> wanted) {
        if (stack == null || stack.isEmpty()) return;
        String name = fr.rate.core.Tracker.clean(stack.getHoverName().getString());
        if (!wanted.contains(name) || CAPTURED.contains(name)) return;
        ItemStack copy = stack.copy();
        copy.setCount(1);
        CACHE.put(name, copy);
        CAPTURED.add(name);
        boolean changed = false;
        Identifier model = stack.get(DataComponents.ITEM_MODEL);
        if (model != null && !model.toString().equals(RateMod.config.itemModels.get(name))) {
            RateMod.config.itemModels.put(name, model.toString());
            changed = true;
        }
        String skin = skinOf(stack);
        if (skin != null && !skin.equals(RateMod.config.itemSkins.get(name))) {
            RateMod.config.itemSkins.put(name, skin);
            changed = true;
        }
        if (changed) RateMod.saveConfig();
    }

    /** Apparence embarquée d'un objet (rate_items.json). */
    private record Bundled(String id, String item, int damage, String model, String texture, String signature, boolean glint) {}

    private static Map<String, Bundled> bundled;

    private static synchronized Map<String, Bundled> bundled() {
        if (bundled != null) return bundled;
        Map<String, Bundled> out = new HashMap<>();
        try (var in = ItemIcons.class.getResourceAsStream("/rate_items.json")) {
            if (in != null) {
                var root = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                for (var e : root.entrySet()) {
                    var o = e.getValue().getAsJsonObject();
                    out.put(e.getKey(), new Bundled(str(o, "id"), str(o, "item"), o.has("damage") ? o.get("damage").getAsInt() : 0,
                            str(o, "model"), str(o, "texture"), str(o, "signature"), o.has("glint") && o.get("glint").getAsBoolean()));
                }
            }
        } catch (Exception ignored) {
            // pas de liste embarquée : on se rabat sur l'API
        }
        bundled = out;
        return out;
    }

    private static String str(com.google.gson.JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }

    /** Objet à afficher pour ce nom, ou null si on ne sait pas le dessiner. */
    public static ItemStack stack(String name) {
        ItemStack s = CACHE.get(name);
        if (s != null) return s;
        ItemStack built = null;
        try {
            Bundled b = bundled().get(name);
            fr.rate.core.Prices.Look look = RateMod.prices.look(name);
            String model = RateMod.config.itemModels.get(name);
            if (model == null && b != null) model = b.model();
            if (model == null) model = RateMod.prices.itemModel(name);
            String skin = RateMod.config.itemSkins.get(name);
            String signature = null;
            if (skin == null && b != null && b.texture() != null) {
                skin = b.texture();
                signature = b.signature();
            }
            if (skin == null && look != null) skin = look.skin();
            boolean isHead = model == null || model.endsWith("player_head");
            if (isHead && skin != null) {
                // têtes (dyes, runes…) : le modèle seul donnerait une tête vide, il faut la texture
                built = head(skin, signature);
            } else if (model != null && !model.endsWith("player_head")) {
                built = modelStack(model);
                if (built != null && b != null && b.glint()) glint(built);
            }
            if (built == null) {
                if (look != null) built = classic(look);
                else if (b != null) built = classic(new fr.rate.core.Prices.Look(b.item().replace("minecraft:", ""), b.damage(), b.texture(), b.glint(), null));
                else if (ENCHANT.matcher(name).matches()) { // livre d'enchantement (ex. "Chimera I")
                    built = vanilla("ENCHANTED_BOOK");
                    glint(built);
                }
            }
        } catch (Throwable t) {
            built = null;
        }
        if (built != null && (Minecraft.getInstance().level != null || !isHeadName(name))) CACHE.put(name, built);
        return built;
    }

    // ------------------------------------------------------------------ apparence « classique »
    // Tout passe par la réflexion : si un nom change dans une version de Minecraft, l'icône manque,
    // mais le mod compile et fonctionne quand même.

    private static final java.util.regex.Pattern ENCHANT = java.util.regex.Pattern.compile("^[A-Z][A-Za-z' ]+ (?:I|II|III|IV|V|VI|VII|VIII|IX|X)$");
    private static final String[] COLORS = {"WHITE", "ORANGE", "MAGENTA", "LIGHT_BLUE", "YELLOW", "LIME", "PINK", "GRAY",
            "LIGHT_GRAY", "CYAN", "PURPLE", "BLUE", "BROWN", "GREEN", "RED", "BLACK"};
    private static final String[] INK = {"INK_SAC", "RED_DYE", "GREEN_DYE", "COCOA_BEANS", "LAPIS_LAZULI", "PURPLE_DYE", "CYAN_DYE",
            "LIGHT_GRAY_DYE", "GRAY_DYE", "PINK_DYE", "LIME_DYE", "YELLOW_DYE", "LIGHT_BLUE_DYE", "MAGENTA_DYE", "ORANGE_DYE", "BONE_MEAL"};
    private static final Map<String, String> RENAMED = Map.ofEntries(
            Map.entry("RED_ROSE", "POPPY"), Map.entry("YELLOW_FLOWER", "DANDELION"), Map.entry("WATCH", "CLOCK"),
            Map.entry("BOOK_AND_QUILL", "WRITABLE_BOOK"), Map.entry("SULPHUR", "GUNPOWDER"), Map.entry("NETHER_STALK", "NETHER_WART"),
            Map.entry("SEEDS", "WHEAT_SEEDS"), Map.entry("EXP_BOTTLE", "EXPERIENCE_BOTTLE"), Map.entry("FIREWORK_CHARGE", "FIREWORK_STAR"),
            Map.entry("LEASH", "LEAD"), Map.entry("RAW_CHICKEN", "CHICKEN"), Map.entry("PORK", "PORKCHOP"), Map.entry("RAW_BEEF", "BEEF"),
            Map.entry("CARROT_ITEM", "CARROT"), Map.entry("POTATO_ITEM", "POTATO"), Map.entry("SNOW_BALL", "SNOWBALL"),
            Map.entry("LOG", "OAK_LOG"), Map.entry("WOOD", "OAK_PLANKS"), Map.entry("GOLD_RECORD", "MUSIC_DISC_13"),
            Map.entry("GREEN_RECORD", "MUSIC_DISC_CAT"), Map.entry("FIREBALL", "FIRE_CHARGE"), Map.entry("MUSHROOM_SOUP", "MUSHROOM_STEW"),
            Map.entry("SPECKLED_MELON", "GLISTERING_MELON_SLICE"), Map.entry("MELON", "MELON_SLICE"), Map.entry("CLAY_BALL", "CLAY_BALL"),
            Map.entry("IRON_BARDING", "IRON_HORSE_ARMOR"), Map.entry("GOLD_BARDING", "GOLDEN_HORSE_ARMOR"),
            Map.entry("DIAMOND_BARDING", "DIAMOND_HORSE_ARMOR"), Map.entry("GOLD_SWORD", "GOLDEN_SWORD"), Map.entry("WOOD_SWORD", "WOODEN_SWORD"),
            Map.entry("GOLD_AXE", "GOLDEN_AXE"), Map.entry("GOLD_HOE", "GOLDEN_HOE"), Map.entry("GOLD_PICKAXE", "GOLDEN_PICKAXE"),
            Map.entry("STICK", "STICK"), Map.entry("EYE_OF_ENDER", "ENDER_EYE"), Map.entry("ENDER_PORTAL_FRAME", "END_PORTAL_FRAME"),
            Map.entry("MONSTER_EGG", "PIG_SPAWN_EGG"), Map.entry("RAW_FISH", "COD"), Map.entry("COOKED_FISH", "COOKED_COD"));

    /** Objet vanilla correspondant au matériau 1.8 de l'API (ou tête texturée). */
    private static ItemStack classic(fr.rate.core.Prices.Look look) {
        String m = look.material().toUpperCase(java.util.Locale.ROOT);
        int d = Math.max(0, look.durability());
        ItemStack stack;
        if (m.equals("SKULL_ITEM") || m.equals("PLAYER_HEAD")) {
            if (look.skin() != null && (d == 3 || m.equals("PLAYER_HEAD"))) return head(look.skin());
            String[] skulls = {"SKELETON_SKULL", "WITHER_SKELETON_SKULL", "ZOMBIE_HEAD", "PLAYER_HEAD", "CREEPER_HEAD", "DRAGON_HEAD"};
            stack = vanilla(skulls[Math.min(d, skulls.length - 1)]);
        } else if (m.equals("WOOL") || m.equals("CARPET") || m.equals("STAINED_GLASS") || m.equals("STAINED_GLASS_PANE")
                || m.equals("STAINED_CLAY") || m.equals("CONCRETE")) {
            String suffix = switch (m) {
                case "WOOL" -> "_WOOL";
                case "CARPET" -> "_CARPET";
                case "STAINED_GLASS" -> "_STAINED_GLASS";
                case "STAINED_GLASS_PANE" -> "_STAINED_GLASS_PANE";
                case "STAINED_CLAY" -> "_TERRACOTTA";
                default -> "_CONCRETE";
            };
            stack = vanilla(COLORS[d % 16] + suffix);
        } else if (m.equals("INK_SACK")) {
            stack = vanilla(INK[d % 16]);
        } else if (m.equals("RAW_FISH")) {
            stack = vanilla(new String[]{"COD", "SALMON", "TROPICAL_FISH", "PUFFERFISH"}[Math.min(d, 3)]);
        } else {
            stack = vanilla(RENAMED.getOrDefault(m, m));
        }
        if (stack != null && (look.glowing() || m.equals("ENCHANTED_BOOK"))) glint(stack);
        return stack;
    }

    private static Object staticField(Class<?> c, String name) {
        try {
            return c.getField(name).get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Versions récentes : « WHITE_CARPET » est rangé dans Items.CARPET.white(). */
    private static Object colored(String field) {
        for (String c : COLORS) {
            if (!field.startsWith(c + "_")) continue;
            Object group = staticField(Items.class, field.substring(c.length() + 1));
            if (group == null) continue;
            String getter = c.equals("LIGHT_BLUE") ? "lightBlue" : c.equals("LIGHT_GRAY") ? "lightGray" : c.toLowerCase(java.util.Locale.ROOT);
            try {
                return group.getClass().getMethod(getter).invoke(group);
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static ItemStack vanilla(String itemField) {
        Object item = staticField(Items.class, itemField);
        if (item == null) item = colored(itemField);
        return item instanceof net.minecraft.world.item.Item i ? new ItemStack(i) : null;
    }

    /** stack.set(DataComponents.<champ>, valeur), par réflexion. */
    private static void setComponent(ItemStack stack, String componentField, Object value) {
        Object type = staticField(DataComponents.class, componentField);
        if (stack == null || type == null || value == null) return;
        for (java.lang.reflect.Method m : stack.getClass().getMethods()) {
            if (!m.getName().equals("set") || m.getParameterCount() != 2) continue;
            try {
                m.invoke(stack, type, value);
                return;
            } catch (Throwable ignored) {
                // essaie la surcharge suivante
            }
        }
    }

    private static void glint(ItemStack stack) {
        setComponent(stack, "ENCHANTMENT_GLINT_OVERRIDE", Boolean.TRUE);
    }

    /** Objet avec un modèle : objet vanilla s'il s'agit d'un modèle "minecraft:", sinon papier + modèle du pack SkyBlock. */
    private static ItemStack modelStack(String model) {
        if (model.startsWith("minecraft:")) {
            ItemStack v = vanilla(model.substring(10).toUpperCase(java.util.Locale.ROOT));
            if (v != null) return v;
        }
        ItemStack paper = new ItemStack(Items.PAPER);
        paper.set(DataComponents.ITEM_MODEL, Identifier.parse(model));
        return paper;
    }

    /** Tête de joueur avec la texture SkyBlock (valeur base64, ou simple identifiant de texture). */
    private static ItemStack head(String skin) {
        return head(skin, null);
    }

    private static ItemStack head(String skin, String signature) {
        String textures = skin.startsWith("ey") ? skin : java.util.Base64.getEncoder().encodeToString(
                ("{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + skin + "\"}}}")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        ItemStack viaCodec = headFromJson(textures, signature);
        if (viaCodec != null) return viaCodec;
        ItemStack stack = vanilla("PLAYER_HEAD");
        if (stack == null) return null;
        Object profile = profile(textures);
        if (profile == null) return null; // une tête vide n'aide pas : icône dessinée à la place
        setComponent(stack, "PROFILE", profile);
        return stack;
    }

    /**
     * Tête construite comme le ferait le jeu en lisant un objet sauvegardé :
     * {"id":"minecraft:player_head","components":{"minecraft:profile":{"properties":[…]}}} décodé par ItemStack.CODEC.
     * Ne dépend pas des constructeurs d'authlib, qui changent d'une version à l'autre.
     */
    private static ItemStack headFromJson(String textures, String signature) {
        try {
            Minecraft mc = Minecraft.getInstance();
            Object access = null;
            for (Object holder : new Object[]{mc.level, mc.getConnection()}) {
                if (holder == null) continue;
                try {
                    access = holder.getClass().getMethod("registryAccess").invoke(holder);
                    if (access != null) break;
                } catch (Throwable ignored) {
                    // suivant
                }
            }
            if (access == null) return null; // pas de monde chargé : on réessaiera plus tard
            com.google.gson.JsonObject prop = new com.google.gson.JsonObject();
            prop.addProperty("name", "textures");
            prop.addProperty("value", textures);
            if (signature != null) prop.addProperty("signature", signature);
            com.google.gson.JsonArray props = new com.google.gson.JsonArray();
            props.add(prop);
            com.google.gson.JsonObject profile = new com.google.gson.JsonObject();
            profile.add("properties", props);
            com.google.gson.JsonObject comps = new com.google.gson.JsonObject();
            comps.add("minecraft:profile", profile);
            com.google.gson.JsonObject json = new com.google.gson.JsonObject();
            json.addProperty("id", "minecraft:player_head");
            json.addProperty("count", 1);
            json.add("components", comps);

            Class<?> opsC = Class.forName("com.mojang.serialization.DynamicOps");
            Object jsonOps = Class.forName("com.mojang.serialization.JsonOps").getField("INSTANCE").get(null);
            Object ops = null;
            for (java.lang.reflect.Method m : access.getClass().getMethods()) {
                if (m.getName().equals("createSerializationContext") && m.getParameterCount() == 1) {
                    ops = m.invoke(access, jsonOps);
                    break;
                }
            }
            if (ops == null) return null;
            Object codec = ItemStack.class.getField("CODEC").get(null);
            Object result = codec.getClass().getMethod("parse", opsC, Object.class).invoke(codec, ops, json);
            Object opt = result.getClass().getMethod("result").invoke(result);
            if (opt instanceof java.util.Optional<?> o && o.isPresent() && o.get() instanceof ItemStack st) return st;
        } catch (Throwable t) {
            lastHeadError = "codec : " + t;
        }
        return null;
    }

    static volatile String lastHeadError;

    /** Construit un ResolvableProfile avec la propriété "textures", en s'adaptant aux versions d'authlib. */
    private static Object profile(String textures) {
        try {
            Class<?> propC = Class.forName("com.mojang.authlib.properties.Property");
            Class<?> mapC = Class.forName("com.mojang.authlib.properties.PropertyMap");
            Class<?> gpC = Class.forName("com.mojang.authlib.GameProfile");
            Object prop = propC.getConstructor(String.class, String.class).newInstance("textures", textures);
            java.util.UUID id = java.util.UUID.nameUUIDFromBytes(textures.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Object gp = null;
            try { // authlib récent : PropertyMap immuable + GameProfile(UUID, String, PropertyMap)
                Class<?> mm = Class.forName("com.google.common.collect.ImmutableMultimap");
                Object multimap = mm.getMethod("of", Object.class, Object.class).invoke(null, "textures", prop);
                Object map = mapC.getConstructor(Class.forName("com.google.common.collect.Multimap")).newInstance(multimap);
                gp = gpC.getConstructor(java.util.UUID.class, String.class, mapC).newInstance(id, "rate", map);
            } catch (Throwable ignored) {
                // ancien authlib
            }
            if (gp == null) {
                gp = gpC.getConstructor(java.util.UUID.class, String.class).newInstance(id, "rate");
                Object map = gpC.getMethod("getProperties").invoke(gp);
                map.getClass().getMethod("put", Object.class, Object.class).invoke(map, "textures", prop);
            }
            Class<?> rp = Class.forName("net.minecraft.world.item.component.ResolvableProfile");
            for (String factory : new String[]{"createResolved", "of"}) {
                try {
                    return rp.getMethod(factory, gpC).invoke(null, gp);
                } catch (Throwable ignored) {
                    // essaie la suivante
                }
            }
            return rp.getConstructor(gpC).newInstance(gp);
        } catch (Throwable t) {
            lastHeadError = (lastHeadError == null ? "" : lastHeadError + " | ") + "profil : " + t;
            return null;
        }
    }

    /** Texture de tête connue pour cet objet (capturée, embarquée ou API), ou null. */
    static String texture(String name) {
        String skin = RateMod.config.itemSkins.get(name);
        if (skin != null) return skin;
        Bundled b = bundled().get(name);
        if (b != null && b.texture() != null) return b.texture();
        fr.rate.core.Prices.Look look = RateMod.prices.look(name);
        return look != null ? look.skin() : null;
    }

    /** Hors monde, une tête n'a pas pu être décodée proprement : on ne la garde pas en cache pour réessayer. */
    private static boolean isHeadName(String name) {
        Bundled b = bundled().get(name);
        return b != null && b.texture() != null;
    }

    /** D'où vient l'icône de cet objet (pour /rate icons). */
    public static String source(String name) {
        if (CAPTURED.contains(name)) return "§avue en jeu";
        Bundled b = bundled().get(name);
        String tex = texture(name);
        if (tex != null) {
            if (HeadFaces.face(tex) != null) return "§avisage dessiné (skin téléchargé)";
            return "§eskin en téléchargement" + (HeadFaces.lastError != null ? " §c[" + HeadFaces.lastError + "]" : "");
        }
        if (b != null) return "§aliste du mod : " + b.model();
        if (RateMod.config.itemModels.containsKey(name)) return "§amodèle mémorisé";
        if (RateMod.config.itemSkins.containsKey(name)) return "§atête mémorisée";
        if (RateMod.prices.itemModel(name) != null) return "§amodèle (API) " + RateMod.prices.itemModel(name);
        fr.rate.core.Prices.Look l = RateMod.prices.look(name);
        if (l != null) return (stack(name) != null ? "§a" : "§c") + "API : " + l.material() + ":" + l.durability()
                + (l.skin() != null ? " + texture" : "") + (stack(name) == null ? " (échec)" : "");
        if (ENCHANT.matcher(name).matches()) return "§alivre enchanté";
        return "§cintrouvable dans l'API";
    }

    /** Valeur "textures" du profil d'une tête (par réflexion), ou null. */
    private static String skinOf(ItemStack stack) {
        try {
            Object type = staticField(DataComponents.class, "PROFILE");
            if (type == null) return null;
            Object profile = null;
            for (java.lang.reflect.Method m : stack.getClass().getMethods()) {
                if (m.getName().equals("get") && m.getParameterCount() == 1) {
                    try {
                        profile = m.invoke(stack, type);
                        break;
                    } catch (Throwable ignored) {
                        // surcharge suivante
                    }
                }
            }
            if (profile == null) return null;
            Object gp = null;
            for (String getter : new String[]{"partialProfile", "gameProfile", "profile"}) {
                try {
                    gp = profile.getClass().getMethod(getter).invoke(profile);
                    if (gp != null) break;
                } catch (Throwable ignored) {
                    // essaie le suivant
                }
            }
            if (gp == null) return null;
            Object props = null;
            for (String getter : new String[]{"properties", "getProperties"}) {
                try {
                    props = gp.getClass().getMethod(getter).invoke(gp);
                    if (props != null) break;
                } catch (Throwable ignored) {
                    // essaie le suivant
                }
            }
            if (props == null) return null;
            Object coll = props.getClass().getMethod("get", Object.class).invoke(props, "textures");
            if (!(coll instanceof java.util.Collection<?> c) || c.isEmpty()) return null;
            Object prop = c.iterator().next();
            for (String getter : new String[]{"value", "getValue"}) {
                try {
                    Object v = prop.getClass().getMethod(getter).invoke(prop);
                    if (v instanceof String s && !s.isEmpty()) return s;
                } catch (Throwable ignored) {
                    // essaie le suivant
                }
            }
        } catch (Throwable ignored) {
            // pas une tête, ou API différente
        }
        return null;
    }

    /** Dessine l'icône 16×16 de l'objet, ou un carré de sa couleur. */
    public static void draw(GuiGraphicsExtractor g, String name, int color, int x, int y) {
        // Têtes SkyBlock : Minecraft 26.2 affiche une tête de Steve au lieu du skin quand on la construit nous-mêmes.
        // Seule une copie vue en jeu est fiable ; sinon on dessine le visage du skin.
        String tex = CAPTURED.contains(name) ? null : texture(name);
        if (tex != null) {
            HeadFaces.Head face = HeadFaces.face(tex);
            if (face != null) HeadFaces.draw(g, face, x, y);
            else placeholder(g, name, color, x, y);
            return;
        }
        ItemStack s = stack(name);
        if (s != null) {
            g.item(s, x, y);
            return;
        }
        placeholder(g, name, color, x, y);
    }

    private static final Map<String, ItemStack> VANILLA = new HashMap<>();

    /** Icône d'un objet Minecraft normal (nom du champ de Items, ex. "NOTE_BLOCK"), pour les menus. */
    static void drawVanilla(GuiGraphicsExtractor g, String field, int color, int x, int y) {
        ItemStack s = VANILLA.get(field);
        if (s == null) {
            try {
                s = vanilla(field);
            } catch (Throwable ignored) {
                // objet renommé : carré de couleur
            }
            if (s != null) VANILLA.put(field, s);
        }
        if (s != null) g.item(s, x, y);
        else placeholder(g, field, color, x, y);
    }

    private static void placeholder(GuiGraphicsExtractor g, String name, int color, int x, int y) {
        if (name.endsWith(" Dye")) { // fiole de dye dessinée, de la couleur du dye
            drawDyeBottle(g, color, x, y);
            return;
        }
        Ui.round(g, x + 1, y + 1, 14, 14, 0xFF0C0F15);
        Ui.outline(g, x + 1, y + 1, 14, 14, 0xFFD4A017);
        Ui.round(g, x + 4, y + 4, 8, 8, 0xFF000000 | color);
    }

    /** Petite fiole 16×16 en pixel art, remplie de la couleur donnée. */
    public static void drawDyeBottle(GuiGraphicsExtractor g, int color, int x, int y) {
        int c = 0xFF000000 | color;
        int dark = 0xFF000000 | ((color >> 1) & 0x7F7F7F);
        int glass = 0xFFC9D6E3, cork = 0xFF8A5A2B, outline = 0xFF1A1E27;
        g.fill(x + 6, y + 1, x + 10, y + 3, cork);          // bouchon
        g.fill(x + 6, y + 3, x + 10, y + 5, glass);         // goulot
        g.fill(x + 5, y + 3, x + 6, y + 5, outline);
        g.fill(x + 10, y + 3, x + 11, y + 5, outline);
        g.fill(x + 3, y + 5, x + 13, y + 15, outline);      // contour du corps
        g.fill(x + 4, y + 6, x + 12, y + 14, glass);
        g.fill(x + 4, y + 8, x + 12, y + 14, c);            // liquide
        g.fill(x + 4, y + 12, x + 12, y + 14, dark);
        g.fill(x + 5, y + 8, x + 6, y + 11, 0xA0FFFFFF);    // reflet
    }
}

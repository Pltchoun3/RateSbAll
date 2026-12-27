package fr.rate;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lecture des entités autour du joueur, par réflexion (noms de méthodes stables, mais on reste prudent). */
final class EntityScan {
    private static final Map<String, Method> CACHE = new HashMap<>();

    private EntityScan() {}

    private static Object call(Object o, String name) {
        if (o == null) return null;
        String key = o.getClass().getName() + "#" + name;
        try {
            Method m = CACHE.get(key);
            if (m == null) {
                if (CACHE.containsKey(key)) return null;
                try {
                    m = o.getClass().getMethod(name);
                } catch (NoSuchMethodException e) {
                    CACHE.put(key, null);
                    return null;
                }
                CACHE.put(key, m);
            }
            return m.invoke(o);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Toutes les entités chargées. */
    static List<Object> entities(Minecraft mc) {
        List<Object> out = new ArrayList<>();
        Object level = null;
        try {
            level = mc.getClass().getField("level").get(mc);
        } catch (Throwable ignored) {
            // pas de monde
        }
        Object it = call(level, "entitiesForRendering");
        if (it instanceof Iterable<?> iter) for (Object e : iter) out.add(e);
        return out;
    }

    static double[] pos(Object e) {
        Object x = call(e, "getX"), y = call(e, "getY"), z = call(e, "getZ");
        if (x instanceof Double dx && y instanceof Double dy && z instanceof Double dz) return new double[]{dx, dy, dz};
        return null;
    }

    /** Nom affiché au-dessus de l'entité (sans codes couleur), ou null. */
    static String name(Object e) {
        Object has = call(e, "hasCustomName");
        if (!(has instanceof Boolean b) || !b) return null;
        Object c = call(e, "getCustomName");
        Object s = call(c, "getString");
        return s instanceof String str ? fr.rate.core.Tracker.clean(str) : null;
    }

    /** Objet porté par une entité d'objet au sol, ou null. */
    static ItemStack item(Object e) {
        if (!e.getClass().getSimpleName().contains("Item")) return null;
        Object st = call(e, "getItem");
        return st instanceof ItemStack s ? s : null;
    }

    private static Method headMethod;
    private static Object headSlot;
    private static boolean headBroken;

    /** Objet porté sur la tête (armor stand : tête du minion), ou null. */
    static ItemStack head(Object e) {
        if (e == null || headBroken) return null;
        try {
            if (headMethod == null) {
                for (Method m : e.getClass().getMethods()) {
                    if (m.getName().equals("getItemBySlot") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isEnum()) {
                        @SuppressWarnings({"unchecked", "rawtypes"})
                        Object head = Enum.valueOf((Class) m.getParameterTypes()[0], "HEAD");
                        headSlot = head;
                        headMethod = m;
                        break;
                    }
                }
                if (headMethod == null) return null; // essaiera sur une autre entité
            }
            Object st = headMethod.invoke(e, headSlot);
            return st instanceof ItemStack s && !s.isEmpty() ? s : null;
        } catch (IllegalArgumentException wrongClass) {
            return null;
        } catch (Throwable t) {
            headBroken = true;
            return null;
        }
    }

    static boolean isArmorStand(Object e) {
        return e.getClass().getSimpleName().contains("ArmorStand");
    }

    /** Bloc visé par le joueur ("x,y,z"), ou null. */
    static String targetedBlock(Minecraft mc) {
        try {
            Object hr = mc.getClass().getField("hitResult").get(mc);
            if (hr == null || !hr.getClass().getSimpleName().contains("BlockHitResult")) return null;
            if ("MISS".equals(String.valueOf(call(hr, "getType")))) return null; // MISS : on regarde dans le vide
            Object bp = hr.getClass().getMethod("getBlockPos").invoke(hr);
            Object x = call(bp, "getX"), y = call(bp, "getY"), z = call(bp, "getZ");
            if (x instanceof Integer ix && y instanceof Integer iy && z instanceof Integer iz) return ix + "," + iy + "," + iz;
        } catch (Throwable ignored) {
            // pas de bloc visé
        }
        return null;
    }

    /** Ce bloc est un coffre. */
    static boolean isChest(Minecraft mc, int x, int y, int z) {
        try {
            Object level = mc.getClass().getField("level").get(mc);
            if (level == null) return false;
            Class<?> bpC = Class.forName("net.minecraft.core.BlockPos");
            Object bp = bpC.getConstructor(int.class, int.class, int.class).newInstance(x, y, z);
            Object state = level.getClass().getMethod("getBlockState", bpC).invoke(level, bp);
            Object block = call(state, "getBlock");
            return block != null && (block.getClass().getSimpleName().contains("Chest")
                    || String.valueOf(block).toLowerCase(java.util.Locale.ROOT).contains("chest"));
        } catch (Throwable t) {
            return false;
        }
    }

    /** Coffre posé à côté de ce minion (côtés ou dessous), "x,y,z" ou null. */
    static String chestNear(Minecraft mc, String minionKey) {
        String[] p = minionKey.split(",");
        int x = Integer.parseInt(p[0]), y = Integer.parseInt(p[1]), z = Integer.parseInt(p[2]);
        int[][] around = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};
        for (int[] d : around) if (isChest(mc, x + d[0], y + d[1], z + d[2])) return (x + d[0]) + "," + (y + d[1]) + "," + (z + d[2]);
        return null;
    }

    private static final java.util.regex.Pattern TAB_MINIONS = java.util.regex.Pattern.compile("Minions:\\s*(\\d+)\\s*/\\s*(\\d+)");

    /** « Minions: 25/26 » dans la liste des joueurs (Tab) de ton île : {posés, maximum}, ou null. */
    static int[] tabMinions(Minecraft mc) {
        try {
            Object conn = mc.getConnection();
            if (conn == null) return null;
            Object players = conn.getClass().getMethod("getListedOnlinePlayers").invoke(conn);
            if (!(players instanceof java.util.Collection<?> list)) return null;
            for (Object pi : list) {
                Object comp = call(pi, "getTabListDisplayName");
                Object text = call(comp, "getString");
                if (!(text instanceof String str)) continue;
                java.util.regex.Matcher m = TAB_MINIONS.matcher(fr.rate.core.Tracker.clean(str));
                if (m.find()) return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))};
            }
        } catch (Throwable ignored) {
            // liste des joueurs illisible
        }
        return null;
    }

    private static final java.util.regex.Pattern TAB_PLAYER = java.util.regex.Pattern.compile("^\\[\\d+\\] (\\w{1,16})\\b.*");

    /** Joueurs de ton lobby SkyBlock, lus dans la liste Tab (« [287] Pseudo »). */
    static List<String> tabPlayers(Minecraft mc) {
        List<String> out = new ArrayList<>();
        try {
            Object conn = mc.getConnection();
            if (conn == null) return out;
            Object players = conn.getClass().getMethod("getListedOnlinePlayers").invoke(conn);
            if (!(players instanceof java.util.Collection<?> list)) return out;
            for (Object pi : list) {
                if (!(call(call(pi, "getTabListDisplayName"), "getString") instanceof String str)) continue;
                java.util.regex.Matcher m = TAB_PLAYER.matcher(fr.rate.core.Tracker.clean(str));
                if (m.matches()) out.add(m.group(1));
            }
        } catch (Throwable ignored) {
            // liste des joueurs illisible
        }
        return out;
    }

    /** Le Tab est trié par équipe, puis par nom de profil. */
    private static String tabKey(Object pi) {
        Object team = call(call(pi, "getTeam"), "getName"), profile = call(pi, "getProfile"), name = call(profile, "name");
        return (team == null ? "" : team) + "\u0000" + (name == null ? call(profile, "getName") : name);
    }

    /** Toutes les lignes du Tab, sans couleurs, de haut en bas. */
    static java.util.List<String> tabLines(Minecraft mc) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            Object conn = mc.getConnection();
            if (conn == null || !(conn.getClass().getMethod("getListedOnlinePlayers").invoke(conn) instanceof java.util.Collection<?> list)) return out;
            java.util.List<Object> sorted = new java.util.ArrayList<>(list); // dans l'ordre de l'écran, pas celui d'arrivée
            java.util.Map<Object, String> keys = new java.util.IdentityHashMap<>();
            for (Object pi : sorted) keys.put(pi, tabKey(pi));
            sorted.sort(java.util.Comparator.comparing(keys::get));
            for (Object pi : sorted) if (call(call(pi, "getTabListDisplayName"), "getString") instanceof String s) out.add(fr.rate.core.Tracker.clean(s).trim());
        } catch (Throwable ignored) {
            // Tab illisible
        }
        return out;
    }

    /** Île où tu es, lue dans le Tab (« Area: Hub »), ou null. */
    static String tabArea(Minecraft mc) {
        try {
            Object conn = mc.getConnection();
            if (conn == null || !(conn.getClass().getMethod("getListedOnlinePlayers").invoke(conn) instanceof java.util.Collection<?> list)) return null;
            for (Object pi : list) {
                if (!(call(call(pi, "getTabListDisplayName"), "getString") instanceof String str)) continue;
                String s = fr.rate.core.Tracker.clean(str).trim();
                if (s.startsWith("Area: ")) return s.substring(6).trim();
            }
        } catch (Throwable ignored) {
            // Tab illisible
        }
        return null;
    }

    /** Pièce d'armure portée (« HEAD », « CHEST », « LEGS », « FEET »), ou null. */
    static ItemStack armor(Object e, String slot) {
        try {
            for (Method m : e.getClass().getMethods()) {
                if (!m.getName().equals("getItemBySlot") || m.getParameterCount() != 1 || !m.getParameterTypes()[0].isEnum()) continue;
                @SuppressWarnings({"unchecked", "rawtypes"})
                Object s = Enum.valueOf((Class) m.getParameterTypes()[0], slot);
                return m.invoke(e, s) instanceof ItemStack st && !st.isEmpty() ? st : null;
            }
        } catch (Throwable ignored) {
            // armure illisible
        }
        return null;
    }

    /** Petit armor stand (comme les minions). */
    static boolean isSmall(Object e) {
        return Boolean.TRUE.equals(call(e, "isSmall"));
    }

    static double dist2(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz;
    }
}

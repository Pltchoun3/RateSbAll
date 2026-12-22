package fr.rate;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Identifiant de texture (textures.minecraft.net/texture/&lt;id&gt;) d'une tête de joueur.
 * Lu dans le composant « profile » de l'objet ; si son texte ne le montre pas, l'objet est converti en JSON
 * comme le ferait une sauvegarde. Résultat gardé par objet (les têtes des minions ne changent pas).
 */
final class HeadTexture {
    private static final Map<ItemStack, String> CACHE = new WeakHashMap<>();
    private static final Pattern HASH = Pattern.compile("texture/([0-9a-fA-F]{16,})");
    private static final Pattern B64 = Pattern.compile("(ey[A-Za-z0-9+/]{40,}={0,2})");
    private static Object profileType;
    private static boolean noProfileType;

    private HeadTexture() {}

    static String hash(ItemStack st) {
        if (st == null || st.isEmpty()) return null;
        synchronized (CACHE) {
            if (CACHE.containsKey(st)) return CACHE.get(st);
        }
        String h = null;
        try {
            Object comp = profile(st);
            if (comp != null) h = find(String.valueOf(comp));
            if (h == null && comp != null) h = find(encode(st));
        } catch (Throwable ignored) {
            // pas une tête lisible
        }
        synchronized (CACHE) {
            CACHE.put(st, h);
        }
        return h;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object profile(ItemStack st) {
        if (noProfileType) return null;
        try {
            if (profileType == null) {
                profileType = net.minecraft.core.component.DataComponents.class.getField("PROFILE").get(null);
            }
            return st.get((net.minecraft.core.component.DataComponentType) profileType);
        } catch (Throwable t) {
            noProfileType = true;
            return null;
        }
    }

    static String find(String s) {
        if (s == null) return null;
        Matcher m = HASH.matcher(s);
        if (m.find()) return m.group(1).toLowerCase(java.util.Locale.ROOT);
        Matcher b = B64.matcher(s);
        while (b.find()) {
            String json = decode(b.group(1));
            if (json == null) continue;
            Matcher u = HASH.matcher(json);
            if (u.find()) return u.group(1).toLowerCase(java.util.Locale.ROOT);
        }
        return null;
    }

    private static String decode(String b64) {
        String t = b64.replace("=", "");
        while (t.length() % 4 != 0) t += "=";
        try {
            return new String(Base64.getDecoder().decode(t), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** L'objet en JSON (ItemStack.CODEC), ou null. */
    private static String encode(ItemStack st) {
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
            if (access == null) return null;
            Object jsonOps = Class.forName("com.mojang.serialization.JsonOps").getField("INSTANCE").get(null);
            Object ops = null;
            for (java.lang.reflect.Method m : access.getClass().getMethods()) {
                if (m.getName().equals("createSerializationContext") && m.getParameterCount() == 1) {
                    ops = m.invoke(access, jsonOps);
                    break;
                }
            }
            if (ops == null) return null;
            Class<?> opsC = Class.forName("com.mojang.serialization.DynamicOps");
            Object codec = ItemStack.class.getField("CODEC").get(null);
            Object result = null;
            for (java.lang.reflect.Method m : codec.getClass().getMethods()) {
                if (m.getName().equals("encodeStart") && m.getParameterCount() == 2) {
                    result = m.invoke(codec, ops, st);
                    break;
                }
            }
            if (result == null) return null;
            Object opt = result.getClass().getMethod("result").invoke(result);
            return opt instanceof java.util.Optional<?> o && o.isPresent() ? String.valueOf(o.get()) : null;
        } catch (Throwable t) {
            return null;
        }
    }
}

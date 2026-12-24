package fr.rate.core;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Langue de l'interface. Les textes sont écrits en français dans le code et passent par {@link #t} ;
 * la version anglaise est dans rate_en.json (français → anglais). Un texte absent du fichier reste en français.
 */
public final class Lang {
    public static final String AUTO = "AUTO", FR = "fr", EN = "en";
    /** Noms de lieux de pêche propres à Rate, à traduire. */
    public static final String[] PLACES = {"Tout", "Eau"};
    /** true = français. */
    public static volatile boolean french = true;
    private static volatile Map<String, String> english;

    private Lang() {}

    /** @param choice réglage de l'utilisateur ; @param game langue de Minecraft (« fr_fr »), null si inconnue */
    public static void apply(String choice, String game) {
        french = FR.equals(choice) || !EN.equals(choice)
                && (game != null && game.startsWith("fr") || "fr".equals(java.util.Locale.getDefault().getLanguage()));
    }

    /** Virgule en français, point en anglais. */
    public static java.util.Locale locale() {
        return french ? java.util.Locale.FRANCE : java.util.Locale.ROOT;
    }

    public static String t(String fr) {
        return french || fr == null ? fr : english().getOrDefault(fr, fr);
    }

    public static Map<String, String> english() {
        Map<String, String> m = english;
        if (m != null) return m;
        try (var in = Lang.class.getResourceAsStream("/rate_en.json")) {
            m = in == null ? Map.of() : new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), new TypeToken<Map<String, String>>() {}.getType());
        } catch (Exception e) {
            System.err.println("[Rate] Traduction anglaise illisible : " + e);
            m = Map.of();
        }
        return english = m;
    }
}

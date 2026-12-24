package fr.rate.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Génère un rapport HTML autonome (graphiques + tableau) à ouvrir dans un navigateur. */
public final class HtmlExporter {
    private HtmlExporter() {}

    public static Path export(Path out, RateConfig cfg, List<Session> sessions) throws IOException {
        String template;
        try (InputStream in = HtmlExporter.class.getResourceAsStream("/rate_report_template.html")) {
            if (in == null) throw new IOException("template HTML introuvable dans le jar");
            template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        JsonObject data = new JsonObject();
        JsonArray acts = new JsonArray();
        for (RateConfig.Activity a : cfg.activities) {
            if (a.virtual) continue; // vues : leurs sessions sont déjà dans les autres
            JsonObject o = new JsonObject();
            o.addProperty("id", a.id);
            o.addProperty("name", a.name);
            o.addProperty("rateBase", a.rateBase);
            o.add("hudKeys", RateConfig.GSON.toJsonTree(a.hudKeys));
            o.add("ratios", RateConfig.GSON.toJsonTree(a.ratios));
            acts.add(o);
        }
        data.add("activities", acts);
        data.add("sessions", RateConfig.GSON.toJsonTree(sessions));
        data.addProperty("exportedAt", System.currentTimeMillis());

        // "</" est échappé pour ne jamais fermer la balise <script> par accident.
        String json = RateConfig.GSON.toJson(data).replace("</", "<\\/");
        if (!Lang.french) { // textes du rapport : entre deux balises
            for (java.util.Map.Entry<String, String> e : Lang.english().entrySet()) template = template.replace(">" + e.getKey() + "<", ">" + e.getValue() + "<");
            template = template.replace("Exporté le ", "Exported on ").replace("fr-FR", "en-GB").replace("lang=\"fr\"", "lang=\"en\"");
        }
        Files.createDirectories(out.getParent());
        Files.writeString(out, template.replace("/*RATE_DATA*/null", json), StandardCharsets.UTF_8);
        return out;
    }
}

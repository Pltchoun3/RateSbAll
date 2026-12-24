package fr.rate.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Une session de jeu sur une activité (Diana, Slayer...). Sérialisée telle quelle dans sessions.json. */
public class Session {
    public String activity;
    public long start;
    public long end;
    public long lastEvent;
    /** Temps actif : somme des écarts entre événements, chaque écart plafonné au délai d'inactivité. */
    public long activeMs;
    /** Temps passé à pêcher des créatures du Spooky Festival, et heure de la dernière. */
    public long eventMs, eventLast;
    public Map<String, Long> counters = new LinkedHashMap<>();
    public Map<String, Long> drops = new LinkedHashMap<>();
    public long coins;
    /** Magic Find : somme et nombre de valeurs vues par objet (pour la moyenne). */
    public Map<String, Long> mfSum = new LinkedHashMap<>();
    public Map<String, Long> mfCount = new LinkedHashMap<>();
    /** Valeur des drops figée à la clôture (les prix du Bazaar bougent). */
    public double dropValue;
    public boolean closed;
    /** Session reconstruite depuis les logs du jeu (/rate import). */
    public boolean imported;
    /** Maire / ministre en place pendant la session (null si l'API n'a pas répondu). */
    public String mayor;
    public String minister;
    public int sbYear;
    public java.util.List<String> perks = new java.util.ArrayList<>();

    public String mayorLabel() {
        if (mayor == null) return Lang.t("Inconnu");
        return minister == null || minister.isEmpty() ? mayor : mayor + " + " + minister;
    }

    void setMayor(Mayors.Term t) {
        if (t == null) return;
        mayor = t.mayor;
        minister = t.minister;
        sbYear = t.year;
        perks = new java.util.ArrayList<>(t.perks);
    }

    public long get(String key) {
        return counters.getOrDefault(key, 0L);
    }

    /** Heures actives, avec un minimum d'une minute pour éviter des taux absurdes en début de session. */
    public double hours() {
        return Math.max(activeMs, 60_000L) / 3_600_000.0;
    }

    /** MF moyenne sur les drops de cet objet, ou -1 si aucune MF n'était indiquée. */
    public double avgMf(String item) {
        long n = mfCount.getOrDefault(item, 0L);
        return n == 0 ? -1 : mfSum.getOrDefault(item, 0L) / (double) n;
    }

    public long eventCount() {
        long n = 0;
        for (long v : counters.values()) n += v;
        for (long v : drops.values()) n += v;
        return n;
    }
}

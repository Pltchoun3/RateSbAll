package fr.rate.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Catégorie « Tout » du menu Fishing : une vue sur toutes les sessions de pêche, tous lieux confondus.
 * Comme {@link Spooky}, rien n'est enregistré à part : aucun total ne compte deux fois.
 */
public final class AllFishing {
    public static final String ID = "fishing_all";

    private AllFishing() {}

    private static boolean fishing(Session s) {
        return s.activity != null && FishingData.get().location(s.activity) != null;
    }

    /** Copie d'une session, rangée dans cette vue. */
    private static Session view(List<Session> list, Session from) {
        Session o = Stats.total(list, ID);
        o.start = from.start;
        o.end = from.end;
        o.lastEvent = from.lastEvent;
        o.closed = from.closed;
        o.imported = from.imported;
        o.mayor = from.mayor;
        o.minister = from.minister;
        o.sbYear = from.sbYear;
        o.perks = from.perks;
        return o;
    }

    static List<Session> of(List<Session> list) {
        List<Session> out = new ArrayList<>();
        for (Session s : list) if (fishing(s)) out.add(view(List.of(s), s));
        return out;
    }

    /** Sessions de pêche en cours réunies, ou null. */
    static Session current(Iterable<Session> open) {
        List<Session> list = new ArrayList<>();
        Session last = null;
        for (Session s : open) {
            if (!fishing(s)) continue;
            list.add(s);
            if (last == null || s.lastEvent > last.lastEvent) last = s;
        }
        return last == null ? null : view(list, last);
    }
}

package fr.rate.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tes amis Hypixel rangés en dossiers (config/rate/friends.json). La liste est lue dans le chat quand elle s'affiche
 * (/friend list) : Rate ne demande jamais une page tout seul.
 * Entre deux lectures, la liste reste à jour en direct : connexions, déconnexions, ajouts et retraits annoncés dans le chat,
 * amis qui écrivent, et amis présents dans ton lobby. Un ami peut être dans plusieurs dossiers.
 */
public final class Friends {
    public static class Friend {
        public String name;
        /** « offline », « in SkyBlock »… tel que lu la dernière fois. */
        public String status = "";
        public boolean online;
        public long seen;
        /** Le statut est connu depuis le lancement du jeu (sinon il date d'une partie précédente). */
        public transient boolean known;
        /** N'était plus dans la liste à la dernière lecture complète. */
        public boolean gone;
    }

    public static class Folder {
        public String name;
        public Set<String> members = new LinkedHashSet<>();
    }

    private static class Data {
        Map<String, Friend> friends = new LinkedHashMap<>();
        List<Folder> folders = new ArrayList<>();
        long updated;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern HEADER = Pattern.compile("^(?:<<\\s*)?(Best )?Friends \\(Page (\\d+) of (\\d+)\\)(?:\\s*>>)?$");
    private static final Pattern ROW = Pattern.compile("^(?:\\[[^\\]]+\\] )?(\\w{1,16}) is (.+?)\\.?$");
    private static final Pattern ADDED = Pattern.compile("^You are now friends with (?:\\[[^\\]]+\\] )?(\\w{1,16})$");
    private static final Pattern REMOVED = Pattern.compile("^You removed (?:\\[[^\\]]+\\] )?(\\w{1,16}) from your friends list!$");
    private static final Pattern MOVED = Pattern.compile("^Friend > (?:\\[[^\\]]+\\] )?(\\w{1,16}) (joined|left)\\.$");
    /** Un ami qui écrit est forcément en ligne. */
    private static final Pattern TALKS = Pattern.compile("^(?:From|Party >|Guild >|Co-op >) (?:\\[[^\\]]+\\] )?(\\w{1,16})(?: \\[[^\\]]+\\])?: .*$");
    /** Une lecture complète doit se faire en moins de ce temps. */
    private static final long READ_MS = 15 * 60_000L, ROWS_MS = 1500;

    private final Path file;
    private Data data = new Data();
    private boolean dirty;
    private long headerAt = -ROWS_MS - 1, readStart;
    private final Set<Integer> pagesRead = new TreeSet<>();
    private final Set<String> namesRead = new LinkedHashSet<>();
    /** Dernière page lue et nombre de pages (0 = pas encore lu). */
    public int page, pages;

    public Friends(Path file) {
        this.file = file;
    }

    Path fileForTest() {
        return file;
    }

    public synchronized void load() throws IOException {
        if (file == null || !Files.exists(file)) return;
        Data d = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Data.class);
        if (d == null) return;
        if (d.friends == null) d.friends = new LinkedHashMap<>();
        if (d.folders == null) d.folders = new ArrayList<>();
        for (Friend f : d.friends.values()) f.online = false; // on ne sait plus : relu dans le chat
        data = d;
    }

    public synchronized void saveIfDirty() {
        if (!dirty || file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
        } catch (IOException e) {
            System.err.println("[Rate] friends.json non enregistré : " + e);
        }
    }

    // ------------------------------------------------------------------ chat

    /** @return true si une page de la liste vient d'être lue */
    public synchronized boolean onChat(String raw, long now) {
        boolean read = false, offlineRow = false;
        Set<String> rows = new java.util.HashSet<>();
        for (String line : raw.split("\n")) {
            String l = Tracker.clean(line);
            Matcher m = HEADER.matcher(l);
            if (m.matches()) {
                header(m.group(1) != null, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), now);
                read = true;
                continue;
            }
            if (now - headerAt <= ROWS_MS && (m = ROW.matcher(l)).matches()) {
                Friend f = add(m.group(1), now);
                f.status = m.group(2).replaceFirst("^currently ", "");
                f.online = !f.status.startsWith("offline");
                f.known = true;
                namesRead.add(key(f.name));
                rows.add(key(f.name));
                offlineRow |= !f.online;
                continue;
            }
            if ((m = MOVED.matcher(l)).matches()) {
                Friend f = add(m.group(1), now);
                f.online = m.group(2).equals("joined");
                f.status = f.online ? "" : "offline";
                f.known = true;
            } else if ((m = ADDED.matcher(l)).matches()) {
                add(m.group(1), now);
            } else if ((m = REMOVED.matcher(l)).matches()) {
                forget(m.group(1));
            } else if ((m = TALKS.matcher(l)).matches()) {
                online(m.group(1), null, now);
            }
        }
        // Hypixel range les amis en ligne d'abord : un « offline » sur la page 1 = tous les autres sont hors ligne
        if (read) onlineKnown = page == 1 && offlineRow;
        if (read && onlineKnown) {
            for (Map.Entry<String, Friend> e : data.friends.entrySet()) {
                if (rows.contains(e.getKey())) continue;
                e.getValue().online = false;
                e.getValue().known = true;
                e.getValue().status = "offline";
            }
        }
        if (read) finishIfComplete(now);
        return read;
    }

    /** Cet ami (s'il en est un) est en ligne. @param where où il est, ou null si on ne sait pas */
    private void online(String name, String where, long now) {
        Friend f = data.friends.get(key(name));
        if (f == null) return;
        if (!f.online) f.status = "";
        if (where != null) f.status = where;
        f.online = true;
        f.known = true;
        f.seen = now;
    }

    /** Joueurs de ton lobby (liste Tab). */
    public synchronized void lobby(java.util.Collection<String> names, long now) {
        Set<String> here = new java.util.HashSet<>();
        for (String n : names) {
            here.add(key(n));
            online(n, "dans ton lobby", now);
        }
        // parti du lobby : toujours en ligne, mais on ne sait plus où
        for (Friend f : data.friends.values()) if (f.status.equals("dans ton lobby") && !here.contains(key(f.name))) f.status = "";
    }

    /** Déconnecté d'Hypixel : les connexions des amis ne sont plus annoncées. */
    public synchronized void unknown() {
        for (Friend f : data.friends.values()) f.known = f.online = false;
    }

    private boolean onlineKnown;
    private long askedAt = -60_000;

    /** /fr vient d'être tapé : faut-il demander la page 1 ? (pas deux fois en 20 secondes) */
    public synchronized boolean ask(long now) {
        if (now - askedAt < 20_000) return false;
        askedAt = now;
        return true;
    }

    /** Réponse à la demande faite par /fr : inutile de l'afficher dans le chat. */
    public synchronized boolean hideReply(String raw, long now) {
        return now - askedAt < 3000 && raw.contains("Friends (Page 1 of ");
    }

    /** Une page suffit pour savoir qui est en ligne ; les suivantes ne servent qu'à la toute première lecture. */
    public synchronized boolean enough() {
        return complete() || onlineKnown && data.updated > 0;
    }

    private void header(boolean best, int p, int of, long now) {
        headerAt = now;
        if (best) return; // liste des meilleurs amis : mêmes lignes, mais ce n'est pas la liste complète
        if (now - readStart > READ_MS || of != pages || p == 1) {
            pagesRead.clear();
            namesRead.clear();
            readStart = now;
        }
        pagesRead.add(p);
        page = p;
        pages = of;
    }

    /** Toutes les pages lues : ceux qui n'y sont plus sont retirés, ou signalés s'ils sont dans un dossier. */
    private void finishIfComplete(long now) {
        if (pages == 0 || pagesRead.size() < pages || namesRead.isEmpty()) return;
        data.friends.entrySet().removeIf(e -> !namesRead.contains(e.getKey()) && foldersOf(e.getValue().name).isEmpty());
        for (Map.Entry<String, Friend> e : data.friends.entrySet()) e.getValue().gone = !namesRead.contains(e.getKey());
        data.updated = now;
        dirty = true;
    }

    public synchronized boolean complete() {
        return pages > 0 && pagesRead.size() >= pages;
    }

    /** Prochaine page à lire (1 pour recommencer). */
    public synchronized int nextPage(long now) {
        if (pages == 0 || enough() || now - readStart > READ_MS) return 1;
        for (int i = 1; i <= pages; i++) if (!pagesRead.contains(i)) return i;
        return 1;
    }

    private Friend add(String name, long now) {
        Friend f = data.friends.computeIfAbsent(key(name), k -> new Friend());
        f.name = name;
        f.seen = now;
        f.gone = false;
        dirty = true;
        return f;
    }

    private void forget(String name) {
        data.friends.remove(key(name));
        for (Folder d : data.folders) d.members.remove(key(name));
        dirty = true;
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ dossiers

    /** En ligne d'abord, puis par ordre alphabétique. */
    public synchronized List<Friend> all() {
        List<Friend> out = new ArrayList<>(data.friends.values());
        out.sort(java.util.Comparator.comparing((Friend f) -> !f.online).thenComparing(f -> key(f.name)));
        return out;
    }

    public synchronized List<Folder> folders() {
        return new ArrayList<>(data.folders);
    }

    public synchronized long updated() {
        return data.updated;
    }

    public synchronized Folder folder(String name) {
        for (Folder f : data.folders) if (f.name.equalsIgnoreCase(name)) return f;
        return null;
    }

    /** @return le dossier créé, ou null si le nom est vide ou déjà pris */
    public synchronized Folder create(String name) {
        String n = name.trim();
        if (n.isEmpty() || folder(n) != null) return null;
        Folder f = new Folder();
        f.name = n;
        data.folders.add(f);
        dirty = true;
        return f;
    }

    public synchronized boolean rename(Folder f, String name) {
        String n = name.trim();
        Folder same = folder(n);
        if (n.isEmpty() || same != null && same != f) return false;
        f.name = n;
        dirty = true;
        return true;
    }

    /** Supprime le dossier, jamais les amis. */
    public synchronized void delete(Folder f) {
        data.folders.remove(f);
        dirty = true;
    }

    public synchronized boolean has(Folder f, String friend) {
        return f.members.contains(key(friend));
    }

    public synchronized void toggle(Folder f, String friend) {
        if (!f.members.remove(key(friend))) f.members.add(key(friend));
        dirty = true;
    }

    public synchronized List<Folder> foldersOf(String friend) {
        List<Folder> out = new ArrayList<>();
        for (Folder f : data.folders) if (f.members.contains(key(friend))) out.add(f);
        return out;
    }
}

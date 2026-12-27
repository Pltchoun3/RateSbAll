package fr.rate.core;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/**
 * Lien avec le serveur de Rate (dossier server/ du dépôt) : liste des parties et corpses partagés dans un mineshaft.
 * Connecté seulement quand il sert ({@link #need}). L'identité est vérifiée par Mojang, comme sur n'importe quel serveur Minecraft :
 * le jeton du compte ne va jamais au serveur de Rate.
 */
public final class PartyNet {
    /** Adresse du serveur, lue dans le dépôt : elle peut changer sans nouvelle version du mod. */
    private static final String ADDRESS = "https://raw.githubusercontent.com/Pltchoun3/RateSbAll/main/server/url.txt";

    /** Preuve d'identité auprès de Mojang. */
    public interface Auth {
        void join(String serverId) throws Exception;
    }

    public record Party(String cat, String place, String note, int max, int members, int level, long stat, long since, String leader, String uuid, boolean verified) {
        public boolean full() {
            return members >= max;
        }
    }

    public record Request(String name, String uuid, boolean verified, int level, long stat, String info, long at) {}

    /** OFF = pas demandé, NONE = pas de serveur, WAIT = connexion, ON = prêt, FAILED = nouvel essai plus tard. */
    public enum State { OFF, NONE, WAIT, ON, FAILED }

    public volatile State state = State.OFF;
    public volatile List<Party> parties = List.of();
    /** Ta party telle que le serveur l'affiche, null si tu n'en as pas. */
    public volatile JsonObject mine;
    public final List<Request> requests = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Messages du serveur à traiter dans le fil du jeu : request, answer, sent, error, corpse. */
    public final ConcurrentLinkedQueue<JsonObject> events = new ConcurrentLinkedQueue<>();

    private final Gson gson = new Gson();
    private final Auth auth;
    private final String name, uuid;
    /** Adresse imposée (réglage ou test), sinon celle du dépôt. */
    private final String fixed;
    private HttpClient http;
    private WebSocket socket;
    private String url;
    private long needUntil, retryAt, pingAt;
    private int failures;
    private boolean listing;
    private String room;
    private int generation;

    public PartyNet(String name, String uuid, String fixed, Auth auth) {
        this.name = name;
        this.uuid = uuid;
        this.fixed = fixed;
        this.auth = auth;
    }

    /** Le lien doit rester ouvert encore ce temps-là. */
    public synchronized void need(long ms, long now) {
        needUntil = Math.max(needUntil, now + ms);
    }

    /** Chaque seconde. */
    public synchronized void tick(long now) {
        boolean wanted = now < needUntil || mine != null || room != null;
        if (!wanted) {
            if (socket != null || state != State.OFF) close();
            return;
        }
        if (state == State.ON && now > pingAt) {
            pingAt = now + 45_000;
            text("ping");
        }
        if (state == State.WAIT || state == State.ON || now < retryAt) return;
        connect(now);
    }

    private void connect(long now) {
        state = State.WAIT;
        retryAt = now + Math.min(120_000L, 5_000L << Math.min(5, failures));
        failures++;
        int gen = ++generation;
        if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        CompletableFuture<String> address = fixed != null && !fixed.isBlank() ? CompletableFuture.completedFuture(fixed.trim())
                : http.sendAsync(HttpRequest.newBuilder(URI.create(ADDRESS)).timeout(Duration.ofSeconds(15)).build(), HttpResponse.BodyHandlers.ofString())
                .thenApply(r -> r.statusCode() == 200 ? r.body().trim() : "");
        address.thenCompose(a -> {
            String ws = a.replaceFirst("^http", "ws");
            if (!ws.startsWith("wss://") && !ws.startsWith("ws://127.0.0.1")) return CompletableFuture.<WebSocket>completedFuture(null);
            url = ws;
            return http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(15)).buildAsync(URI.create(ws), new Reader(gen));
        }).whenComplete((ws, error) -> {
            synchronized (this) {
                if (gen != generation) {
                    if (ws != null) ws.abort();
                    return;
                }
                if (ws != null) socket = ws;
                else if (error != null) state = State.FAILED;
                else {
                    state = State.NONE;
                    retryAt = System.currentTimeMillis() + 300_000;
                }
            }
        });
    }

    public synchronized void close() {
        generation++;
        if (socket != null) socket.abort();
        socket = null;
        state = State.OFF;
        parties = List.of();
        requests.clear();
        mine = null;
        room = null;
        listing = false;
        needUntil = 0;
        failures = 0;
        retryAt = 0;
    }

    private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);

    private synchronized void text(String s) {
        WebSocket ws = socket;
        if (ws != null) sending = sending.handle((a, b) -> null).thenCompose(x -> ws.sendText(s, true)).exceptionally(e -> null);
    }

    private void send(JsonObject o) {
        if (state == State.ON) text(gson.toJson(o));
    }

    private static JsonObject msg(String type, Object... kv) {
        JsonObject o = new JsonObject();
        o.addProperty("t", type);
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] instanceof Number n) o.addProperty((String) kv[i], n);
            else if (kv[i + 1] instanceof Boolean b) o.addProperty((String) kv[i], b);
            else o.addProperty((String) kv[i], (String) kv[i + 1]);
        }
        return o;
    }

    // ------------------------------------------------------------------ demandes

    public synchronized void list(boolean on) {
        if (listing == on) return;
        listing = on;
        send(msg("list", "on", on));
    }

    public synchronized void create(String cat, String place, String note, int max, int members, int level, long stat) {
        mine = msg("create", "cat", cat, "place", place, "note", note, "max", max, "members", members, "level", level, "stat", stat);
        send(mine);
    }

    public synchronized void members(int n) {
        if (mine == null || mine.get("members").getAsInt() == n) return;
        mine.addProperty("members", n);
        send(msg("members", "n", n));
    }

    public synchronized void remove() {
        if (mine == null) return;
        mine = null;
        requests.clear();
        send(msg("remove"));
    }

    public void request(Party p, int level, long stat, String info) {
        need(180_000, System.currentTimeMillis());
        send(msg("request", "to", p.uuid(), "level", level, "stat", stat, "info", info));
    }

    public void answer(Request r, boolean ok) {
        requests.remove(r);
        send(msg("answer", "to", r.uuid(), "ok", ok));
    }

    /** Serveur Hypixel du mineshaft où tu es, null dehors. */
    public synchronized void room(String id) {
        if (java.util.Objects.equals(id, room)) return;
        room = id;
        send(msg("room", "id", id == null ? "" : id));
    }

    public void corpse(String type, int x, int y, int z) {
        send(msg("corpse", "type", type, "x", x, "y", y, "z", z));
    }

    // ------------------------------------------------------------------ réponses

    private void receive(String raw, WebSocket ws) {
        if (raw.equals("pong")) return;
        JsonObject o = gson.fromJson(raw, JsonObject.class);
        switch (string(o, "t")) {
            case "challenge" -> {
                try {
                    auth.join(string(o, "id"));
                } catch (Exception e) {
                    System.err.println("[Rate] Mojang n'a pas confirmé ton compte : " + e);
                }
                ws.sendText(gson.toJson(msg("hello", "name", name, "uuid", uuid)), true);
            }
            case "ready" -> {
                synchronized (this) {
                    state = State.ON;
                    failures = 0;
                    pingAt = System.currentTimeMillis() + 45_000;
                    if (listing) send(msg("list", "on", true));
                    if (mine != null) send(mine);
                    if (room != null) send(msg("room", "id", room));
                }
                events.add(o);
            }
            case "parties" -> {
                List<Party> out = new ArrayList<>();
                JsonArray list = o.getAsJsonArray("list");
                for (JsonElement e : list) {
                    JsonObject p = e.getAsJsonObject();
                    out.add(new Party(string(p, "cat"), string(p, "place"), string(p, "note"), (int) number(p, "max"), (int) number(p, "members"), (int) number(p, "level"),
                            number(p, "stat"), number(p, "since"), string(p, "leader"), string(p, "uuid"), p.has("verified") && p.get("verified").getAsBoolean()));
                }
                parties = out;
            }
            case "request" -> {
                requests.removeIf(r -> r.uuid().equals(string(o, "uuid")));
                requests.add(new Request(string(o, "name"), string(o, "uuid"), o.get("verified").getAsBoolean(), (int) number(o, "level"), number(o, "stat"),
                        string(o, "info"), System.currentTimeMillis()));
                events.add(o);
            }
            default -> events.add(o);
        }
    }

    public static String string(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString().replace("§", "") : "";
    }

    public static long number(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : 0;
    }

    private void lost(int gen, String why) {
        synchronized (this) {
            if (gen != generation) return;
            socket = null;
            parties = List.of();
            requests.clear();
            state = State.FAILED;
            generation++;
            retryAt = Math.max(retryAt, System.currentTimeMillis() + 5_000);
            if (why.contains("connected elsewhere")) needUntil = 0;
        }
    }

    private final class Reader implements WebSocket.Listener {
        private final int gen;
        private final StringBuilder part = new StringBuilder();

        Reader(int gen) {
            this.gen = gen;
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            if (part.length() < 500_000) part.append(data);
            if (last) {
                String s = part.toString();
                part.setLength(0);
                synchronized (PartyNet.this) {
                    if (gen == generation && socket == null) socket = ws;
                }
                try {
                    if (gen == generation) receive(s, ws);
                } catch (RuntimeException e) {
                    System.err.println("[Rate] message du serveur de party illisible : " + e);
                }
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            lost(gen, reason);
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            lost(gen, String.valueOf(error));
        }
    }

    /** Attend une condition (tests). */
    static boolean await(java.util.function.BooleanSupplier ok, long ms, Consumer<Long> tick) throws InterruptedException {
        for (long end = System.currentTimeMillis() + ms; System.currentTimeMillis() < end; Thread.sleep(50)) {
            tick.accept(System.currentTimeMillis());
            if (ok.getAsBoolean()) return true;
        }
        return false;
    }
}

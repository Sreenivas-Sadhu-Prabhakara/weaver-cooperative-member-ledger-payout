package openmsme.weaver.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import openmsme.weaver.domain.Book;
import openmsme.weaver.domain.EntryKind;
import openmsme.weaver.domain.Member;
import openmsme.weaver.domain.Money;
import openmsme.weaver.domain.Passbook;
import openmsme.weaver.domain.PassbookRenderer;

/**
 * The local web interface and its JSON API, on the JDK's built-in HTTP server.
 * Same-origin only: the interface is served from the jar's resources and talks
 * to /api on the same loopback address. No outbound request of any kind.
 */
final class Server {

    private static final int MAX_BODY = 1 << 20;

    private final Store store;
    private final Clock clock;
    private final HttpServer http;

    Server(Store store, Clock clock, InetSocketAddress addr) throws IOException {
        this.store = store;
        this.clock = clock;
        this.http = HttpServer.create(addr, 0);
        http.createContext("/api/", this::api);
        http.createContext("/", this::asset);
    }

    void start() {
        http.start();
    }

    void stop() {
        http.stop(0);
    }

    InetSocketAddress address() {
        return http.getAddress();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private Instant now() {
        return clock.instant();
    }

    // ---------- static files ----------

    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8", "svg", "image/svg+xml");

    private void asset(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"GET".equals(ex.getRequestMethod()) && !"HEAD".equals(ex.getRequestMethod())) {
                send(ex, 405, "text/plain; charset=utf-8", "method not allowed");
                return;
            }
            String p = ex.getRequestURI().getPath();
            if (p.equals("/")) {
                p = "/index.html";
            }
            if (p.contains("..") || p.contains("\\") || !p.matches("/[A-Za-z0-9_./-]+")) {
                send(ex, 404, "text/plain; charset=utf-8", "not found");
                return;
            }
            String ext = p.substring(p.lastIndexOf('.') + 1);
            String type = TYPES.get(ext);
            try (InputStream in = Server.class.getResourceAsStream("/web" + p)) {
                if (in == null || type == null) {
                    send(ex, 404, "text/plain; charset=utf-8", "not found");
                    return;
                }
                send(ex, 200, type, in.readAllBytes());
            }
        }
    }

    // ---------- API ----------

    private void api(HttpExchange ex) throws IOException {
        try (ex) {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            try {
                if (!"GET".equals(method) && !sameOrigin(ex)) {
                    sendError(ex, 403, "cross-origin request refused");
                    return;
                }
                route(ex, method, path, q);
            } catch (IllegalArgumentException e) {
                sendError(ex, 400, e.getMessage());
            } catch (IllegalStateException e) {
                sendError(ex, 409, e.getMessage());
            }
        }
    }

    private void route(HttpExchange ex, String method, String path, Map<String, String> q) throws IOException {
        String key = method + " " + path;
        switch (key) {
            case "GET /api/state" -> sendJson(ex, 200, store.read(b -> Codec.state(b, today(), store.path().toString())));
            case "GET /api/member" -> sendJson(ex, 200, memberView(q.get("id")));
            case "POST /api/member" -> {
                Map<String, Object> b = body(ex);
                String id = store.write(book -> book.addMember(Codec.str(b, "id"), Codec.str(b, "name"),
                        Codec.date(b, "joinDate"), Codec.str(b, "note")).id());
                sendJson(ex, 200, memberView(id));
            }
            case "PUT /api/member" -> {
                Map<String, Object> b = body(ex);
                String id = q.get("id");
                store.update(book -> book.updateMember(id, Codec.str(b, "name"), Codec.date(b, "joinDate"),
                        b.containsKey("active") ? Codec.bool(b, "active") : true, Codec.str(b, "note")));
                sendJson(ex, 200, memberView(id));
            }
            case "POST /api/entry" -> {
                Map<String, Object> b = body(ex);
                String id = q.get("id");
                EntryKind kind = EntryKind.parse(q.get("kind"));
                LocalDate on = Codec.date(b, "eventDate");
                String note = Codec.str(b, "note");
                store.update(book -> recordEntry(book, id, kind, b, on, note));
                sendJson(ex, 200, memberView(id));
            }
            case "POST /api/reverse" -> {
                Map<String, Object> b = body(ex);
                int seq = Codec.integer(new HashMap<>(q), "seq", 0);
                LocalDate on = Codec.date(b, "eventDate");
                String id = store.read(book -> book.entryBySeq(seq).memberId());
                store.update(book -> book.reverse(seq, on, now(), Codec.str(b, "note")));
                sendJson(ex, 200, memberView(id));
            }
            case "GET /api/passbook.html" -> {
                String id = q.get("id");
                String html = store.read(book -> {
                    Member m = book.member(id);
                    return PassbookRenderer.html(book, m, Passbook.of(book, id), today());
                });
                send(ex, 200, "text/html; charset=utf-8", html);
            }
            case "GET /api/passbook.csv" -> {
                String id = q.get("id");
                String csv = store.read(book -> {
                    Member m = book.member(id);
                    return PassbookRenderer.csv(m, Passbook.of(book, id));
                });
                ex.getResponseHeaders().set("Content-Disposition",
                        "attachment; filename=\"passbook-" + id.replaceAll("[^A-Za-z0-9]", "") + ".csv\"");
                send(ex, 200, "text/csv; charset=utf-8", csv);
            }
            default -> sendError(ex, 404, "no such endpoint: " + key);
        }
    }

    private void recordEntry(Book book, String id, EntryKind kind, Map<String, Object> b, LocalDate on, String note) {
        switch (kind) {
            case SHARE_IN -> book.shareIn(id, Money.rupeesToPaise(Codec.str(b, "amount")), on, now(), note);
            case SHARE_OUT -> book.shareOut(id, Money.rupeesToPaise(Codec.str(b, "amount")), on, now(), note);
            case ADVANCE -> book.advance(id, Money.rupeesToPaise(Codec.str(b, "amount")), on, now(), note);
            case PAYOUT -> book.payout(id, Money.rupeesToPaise(Codec.str(b, "amount")), on, now(), note);
            case CLOTH_RECEIPT -> book.cloth(id, Money.quantity(Codec.str(b, "metres")), Codec.str(b, "grade"),
                    Money.rupeesToPaise(Codec.str(b, "rate")), on, now(), note);
            case YARN_ISSUE -> book.yarn(id, Money.quantity(Codec.str(b, "quantity")), Codec.str(b, "unit"),
                    Money.rupeesToPaise(Codec.str(b, "rate")), on, now(), note);
            case DIVIDEND -> book.dividend(id, Money.quantity(Codec.str(b, "ratePercent")), on, now(), note);
            case REVERSAL -> throw new IllegalArgumentException("use the reverse action to correct an entry");
        }
    }

    private Map<String, Object> memberView(String id) {
        return store.read(book -> Codec.memberView(book, id, today()));
    }

    private static boolean sameOrigin(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        String host = ex.getRequestHeaders().getFirst("Host");
        if (origin == null) {
            return true;
        }
        return host != null && (origin.equals("http://" + host) || origin.equals("https://" + host));
    }

    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BODY) {
                    throw new IllegalArgumentException("request body too large");
                }
            }
            String s = out.toString(StandardCharsets.UTF_8);
            return s.isBlank() ? new HashMap<>() : Json.parseObject(s);
        }
    }

    static Map<String, String> query(String raw) {
        Map<String, String> q = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return q;
        }
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            String k = eq < 0 ? part : part.substring(0, eq);
            String v = eq < 0 ? "" : part.substring(eq + 1);
            q.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return q;
    }

    private static void sendJson(HttpExchange ex, int status, Object body) throws IOException {
        send(ex, status, "application/json; charset=utf-8", Json.write(body));
    }

    private static void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, Map.of("error", message == null ? "error" : message));
    }

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        send(ex, status, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        var h = ex.getResponseHeaders();
        h.set("Content-Type", type);
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "no-referrer");
        h.set("Cache-Control", "no-store");
        h.set("X-Frame-Options", "DENY");
        boolean head = "HEAD".equals(ex.getRequestMethod());
        ex.sendResponseHeaders(status, head ? -1 : body.length);
        if (!head) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        }
    }
}

package openmsme.weaver.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerTest {

    @TempDir
    Path dir;

    private Server server;
    private String base;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void start() throws IOException {
        Clock clock = Clock.fixed(Instant.parse("2026-12-20T06:00:00Z"), ZoneOffset.UTC);
        server = new Server(Store.open(dir.resolve("data.json")), clock, new InetSocketAddress("127.0.0.1", 0));
        server.start();
        base = "http://127.0.0.1:" + server.address().getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private HttpResponse<String> call(String method, String path, String body) throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create(base + path));
        r.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return client.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void servesTheInterface() throws Exception {
        HttpResponse<String> r = call("GET", "/", null);
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("<title>Weaver Cooperative"));
        assertEquals(200, call("GET", "/assets/app.js", null).statusCode());
        assertEquals(404, call("GET", "/../pom.xml", null).statusCode());
        assertEquals(404, call("GET", "/nothing.html", null).statusCode());
    }

    @Test
    void recordsAMemberAndComputesTheNetPayout() throws Exception {
        assertEquals(200, call("POST", "/api/member",
                "{\"id\":\"M1\",\"name\":\"Asha Rao\",\"joinDate\":\"2024-04-01\"}").statusCode());
        call("POST", "/api/entry?id=M1&kind=SHARE_IN", "{\"amount\":\"500\",\"eventDate\":\"2026-12-18\"}");
        // A rupee amount with Indian grouping must survive the API too.
        call("POST", "/api/entry?id=M1&kind=CLOTH_RECEIPT",
                "{\"metres\":\"50\",\"grade\":\"A\",\"rate\":\"45.50\",\"eventDate\":\"2026-12-18\"}");
        call("POST", "/api/entry?id=M1&kind=YARN_ISSUE",
                "{\"quantity\":\"4\",\"unit\":\"kg\",\"rate\":\"300\",\"eventDate\":\"2026-12-18\"}");
        call("POST", "/api/entry?id=M1&kind=ADVANCE", "{\"amount\":\"500\",\"eventDate\":\"2026-12-18\"}");
        HttpResponse<String> div = call("POST", "/api/entry?id=M1&kind=DIVIDEND",
                "{\"ratePercent\":\"7.5\",\"eventDate\":\"2026-12-18\"}");
        assertEquals(200, div.statusCode(), div.body());

        Map<String, Object> v = Json.parseObject(call("GET", "/api/member?id=M1", null).body());
        assertEquals("500.00", v.get("share"));
        assertEquals("612.50", v.get("payable"));  // 2275 + 37.50 - 1200 - 500
        assertEquals(true, v.get("chainOk"));

        HttpResponse<String> html = call("GET", "/api/passbook.html?id=M1", null);
        assertTrue(html.body().contains("Member passbook"));
        assertTrue(html.body().contains("612.50"));
        HttpResponse<String> csv = call("GET", "/api/passbook.csv?id=M1", null);
        assertTrue(csv.headers().firstValue("Content-Disposition").orElse("").contains("passbook-M1.csv"));

        assertEquals(200, call("POST", "/api/entry?id=M1&kind=PAYOUT",
                "{\"amount\":\"600\",\"eventDate\":\"2026-12-18\"}").statusCode());
        v = Json.parseObject(call("GET", "/api/member?id=M1", null).body());
        assertEquals("12.50", v.get("payable"));
    }

    @Test
    void failuresSurfaceAsErrorsNeverAsAReassuringZero() throws Exception {
        // An unknown member must be an error, not an empty "nothing owed" view.
        assertEquals(400, call("GET", "/api/member?id=M9", null).statusCode());
        call("POST", "/api/member", "{\"id\":\"M1\",\"name\":\"Asha\"}");
        assertEquals(409, call("POST", "/api/entry?id=M1&kind=PAYOUT",
                "{\"amount\":\"100\",\"eventDate\":\"2026-12-18\"}").statusCode()); // nothing due
        assertEquals(400, call("POST", "/api/entry?id=M1&kind=CLOTH_RECEIPT",
                "{\"metres\":\"10\",\"grade\":\"A\",\"rate\":\"1,5\",\"eventDate\":\"2026-12-18\"}").statusCode()); // bad comma
        assertEquals(400, call("POST", "/api/entry?id=M1&kind=NONSENSE",
                "{\"amount\":\"5\",\"eventDate\":\"2026-12-18\"}").statusCode());
        assertEquals(400, call("POST", "/api/member", "{not json").statusCode());
        assertEquals(404, call("GET", "/api/nothing", null).statusCode());
    }

    @Test
    void refusesCrossOriginWrites() throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create(base + "/api/member"))
                .header("Origin", "https://evil.example")
                .POST(HttpRequest.BodyPublishers.ofString("{\"id\":\"M1\",\"name\":\"x\"}")).build();
        assertEquals(403, client.send(r, HttpResponse.BodyHandlers.ofString()).statusCode());
    }
}

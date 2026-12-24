package dev.buildlink.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildlink.mcp.McpProtocol;
import dev.buildlink.schematic.SchematicReader;
import java.io.IOException;
import java.net.BindException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LocalServerTest {
    private static final String TOKEN = "segredo-de-teste";
    private static final String VIEWER_TOKEN = "chave-do-visualizador";
    private static final String PING = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";

    private final McpProtocol protocol = new McpProtocol("0.1.0", "", List.of());
    private final HttpClient client = HttpClient.newHttpClient();
    private final Api api = new Api() {
        @Override
        public Optional<Reply> get(String path, Map<String, String> query) throws Exception {
            return switch (path) {
                case "eco" -> Optional.of(Reply.json("{\"q\":\"" + query.get("q") + "\"}"));
                case "lento" -> throw new TimeoutException();
                case "malha" -> Optional.of(Reply.binary("{\"a\":\"é\"}", new byte[] {7}));
                case "igual" -> Optional.empty();
                case "falha" -> throw new IllegalStateException("falhou");
                default -> throw new IllegalArgumentException("inválido");
            };
        }

        @Override
        public void post(String path, String body) {
            if (!path.equals("aprovar")) {
                throw new IllegalArgumentException("inválido");
            }
            lastPost = path + " " + body;
        }

        @Override
        public Reply upload(String path, Map<String, String> query, byte[] file) {
            return Reply.json("{\"recebido\":\"" + path + " " + query.get("name") + " " + file.length + "\"}");
        }
    };
    private String lastPost = "";
    private long now = 1000;
    private final Tickets tickets = new Tickets(() -> now);
    private LocalServer server;

    @BeforeEach
    void start() throws IOException {
        server = new LocalServer(0, TOKEN, VIEWER_TOKEN, protocol, api, tickets);
    }

    @AfterEach
    void stop() {
        server.close();
        client.close();
    }

    @Test
    void answersRequestsAndAcceptsNotifications() throws Exception {
        HttpResponse<String> response = send(post(PING));
        assertEquals(200, response.statusCode());
        assertEquals("application/json", response.headers().firstValue("Content-Type").orElseThrow());
        assertTrue(response.body().contains("\"result\":{}"));

        HttpResponse<String> accepted = send(post("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        assertEquals(202, accepted.statusCode());
        assertEquals("", accepted.body());
    }

    @Test
    void requiresTheToken() throws Exception {
        assertEquals(401, send(HttpRequest.newBuilder(uri("/mcp")).POST(BodyPublishers.ofString(PING))).statusCode());
        assertEquals(401, send(post(PING).setHeader("Authorization", "Bearer errado")).statusCode());
    }

    @Test
    void rejectsOtherSites() throws Exception {
        assertEquals(403, send(post(PING).header("Origin", "https://example.com")).statusCode());
        assertEquals(403, send(post(PING).header("Origin", "null")).statusCode());
        assertEquals(200, send(post(PING).header("Origin", "http://127.0.0.1:" + server.port())).statusCode());
    }

    @Test
    void rejectsWhatTheTransportDoesNotSupport() throws Exception {
        assertEquals(405, send(post("").GET()).statusCode());
        assertEquals(404, send(post("").uri(uri("/mcp/outro")).GET()).statusCode());
        assertEquals(400, send(post(PING).header("MCP-Protocol-Version", "2026-07-28")).statusCode());
        assertEquals(200, send(post(PING).header("MCP-Protocol-Version", "2025-06-18")).statusCode());
        assertEquals(413, send(post("x".repeat(LocalServer.MAX_BODY_BYTES + 1))).statusCode());
    }

    @Test
    void failsWhenThePortIsTakenAndFreesItOnClose() throws Exception {
        int port = server.port();
        assertThrows(BindException.class, () -> new LocalServer(port, TOKEN, VIEWER_TOKEN, protocol, api, tickets));
        server.close();
        new LocalServer(port, TOKEN, VIEWER_TOKEN, protocol, api, tickets).close();
    }

    @Test
    void answersTheViewer() throws Exception {
        assertEquals("{\"q\":\"a b\"}", send(api("eco?q=a%20b")).body());
        assertEquals(204, send(api("igual")).statusCode());
        assertEquals(400, send(api("invalido")).statusCode());
        assertEquals(503, send(api("falha")).statusCode());
        assertEquals(405, send(api("eco").method("DELETE", BodyPublishers.noBody())).statusCode());
        assertEquals(204, send(api("aprovar").POST(BodyPublishers.ofString("7"))).statusCode());
        assertEquals("aprovar 7", lastPost);
        assertEquals(400, send(api("invalido").POST(BodyPublishers.ofString("7"))).statusCode());
        assertEquals(401, send(HttpRequest.newBuilder(uri("/api/eco"))).statusCode());
    }

    @Test
    void sendsBinaryDataAligned() throws Exception {
        HttpResponse<byte[]> response = client.send(api("malha").build(), BodyHandlers.ofByteArray());
        assertEquals("application/octet-stream", response.headers().firstValue("Content-Type").orElseThrow());
        ByteBuffer body = ByteBuffer.wrap(response.body()).order(ByteOrder.LITTLE_ENDIAN);
        byte[] header = new byte[body.getInt()];
        assertEquals(0, header.length % 4);
        body.get(header);
        assertEquals("{\"a\":\"é\"}", new String(header, StandardCharsets.UTF_8).strip());
        assertEquals(7, body.get());
        assertEquals(0, body.remaining());
    }

    @Test
    void explainsWhenTheGameIsBusy() throws Exception {
        HttpResponse<String> response = send(api("lento"));
        assertEquals(503, response.statusCode());
        assertTrue(response.body().contains("The game did not respond in time"));
    }

    @Test
    void receivesFilesUpToTheLimit() throws Exception {
        assertEquals("{\"recebido\":\"casa a b.schem 100000\"}",
                send(api("upload/casa?name=a%20b.schem").POST(BodyPublishers.ofByteArray(new byte[100_000]))).body());
        HttpResponse<String> refused = send(api("upload/casa?name=x")
                .POST(BodyPublishers.ofByteArray(new byte[SchematicReader.MAX_FILE_BYTES + 1])));
        assertEquals(400, refused.statusCode());
        assertTrue(refused.body().contains("32 MB"));
        assertEquals(401, send(post("x").uri(uri("/api/upload/casa?name=x"))).statusCode());
    }

    @Test
    void keepsTheKeysApart() throws Exception {
        assertEquals(401, send(post("7").uri(uri("/api/aprovar"))).statusCode());
        assertEquals(401, send(api("eco").uri(uri("/mcp")).POST(BodyPublishers.ofString(PING))).statusCode());
        assertEquals("", lastPost);
    }

    @Test
    void exchangesEachTicketOnceAndOnlyInTime() throws Exception {
        String ticket = URI.create(server.viewerUrl()).getFragment();
        HttpResponse<String> session = send(session(ticket));
        assertEquals(200, session.statusCode());
        assertTrue(session.body().contains(VIEWER_TOKEN));
        assertEquals(401, send(session(ticket)).statusCode());
        assertEquals(401, send(session("")).statusCode());

        String late = tickets.issue();
        now += Tickets.LIFETIME_MILLIS;
        assertEquals(401, send(session(late)).statusCode());
    }

    @Test
    void servesOnlyThePage() throws Exception {
        HttpResponse<String> page = send(HttpRequest.newBuilder(uri("/")));
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("<title>BuildLink</title>"));
        assertTrue(page.headers().firstValue("Content-Security-Policy").isPresent());
        for (String path : List.of("/nada.html", "/assets/", "/../dev/buildlink/BuildLink.class", "/%2e%2e/META-INF/neoforge.mods.toml")) {
            assertEquals(404, send(HttpRequest.newBuilder(uri(path))).statusCode(), path);
        }
    }

    private HttpRequest.Builder api(String path) {
        return HttpRequest.newBuilder(uri("/api/" + path)).header("Authorization", "Bearer " + VIEWER_TOKEN);
    }

    private HttpRequest.Builder session(String ticket) {
        return HttpRequest.newBuilder(uri("/api/session")).POST(BodyPublishers.ofString(ticket));
    }

    private HttpRequest.Builder post(String body) {
        return HttpRequest.newBuilder(uri("/mcp"))
                .header("Authorization", "Bearer " + TOKEN)
                .header("Accept", "application/json, text/event-stream")
                .POST(BodyPublishers.ofString(body));
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + server.port() + path);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), BodyHandlers.ofString());
    }
}

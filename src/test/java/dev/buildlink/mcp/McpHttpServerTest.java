package dev.buildlink.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.BindException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class McpHttpServerTest {
    private static final String TOKEN = "segredo-de-teste";
    private static final String PING = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";

    private final McpProtocol protocol = new McpProtocol("0.1.0", "", List.of(new FakeTool()));
    private final HttpClient client = HttpClient.newHttpClient();
    private McpHttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = new McpHttpServer(0, TOKEN, protocol);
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
        assertEquals(404, send(post(PING).uri(uri("/mcp/outro"))).statusCode());
        assertEquals(400, send(post(PING).header("MCP-Protocol-Version", "2026-07-28")).statusCode());
        assertEquals(200, send(post(PING).header("MCP-Protocol-Version", "2025-06-18")).statusCode());
        assertEquals(413, send(post("x".repeat(McpHttpServer.MAX_BODY_BYTES + 1))).statusCode());
    }

    @Test
    void failsWhenThePortIsTakenAndFreesItOnClose() throws Exception {
        int port = server.port();
        assertThrows(BindException.class, () -> new McpHttpServer(port, TOKEN, protocol));
        server.close();
        new McpHttpServer(port, TOKEN, protocol).close();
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

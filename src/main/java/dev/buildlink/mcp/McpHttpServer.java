package dev.buildlink.mcp;

import com.google.gson.JsonNull;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Transporte HTTP do MCP, acessível apenas neste computador e com token. */
public final class McpHttpServer implements AutoCloseable {
    static final int MAX_BODY_BYTES = 1024 * 1024;
    private static final String PATH = "/mcp";

    private final McpProtocol protocol;
    private final byte[] authorization;
    private final HttpServer server;
    private final ExecutorService executor;
    private final Set<String> allowedOrigins;

    /** A porta 0 escolhe uma porta livre. */
    public McpHttpServer(int port, String token, McpProtocol protocol) throws IOException {
        this.protocol = protocol;
        this.authorization = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
        this.server = HttpServer.create(
                new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 0);
        this.allowedOrigins = Set.of("http://127.0.0.1:" + port(), "http://localhost:" + port());
        this.executor = Executors.newFixedThreadPool(4, Thread.ofPlatform().daemon().name("BuildLink-HTTP-", 0).factory());
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public String url() {
        return "http://127.0.0.1:" + port() + PATH;
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var headers = exchange.getRequestHeaders();
            String origin = headers.getFirst("Origin");
            if (origin != null && !allowedOrigins.contains(origin)) {
                send(exchange, 403, null);
                return;
            }
            String given = headers.getFirst("Authorization");
            if (given == null || !MessageDigest.isEqual(authorization, given.getBytes(StandardCharsets.UTF_8))) {
                exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
                send(exchange, 401, null);
                return;
            }
            if (!PATH.equals(exchange.getRequestURI().getPath())) {
                send(exchange, 404, null);
                return;
            }
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "POST");
                send(exchange, 405, null);
                return;
            }
            String version = headers.getFirst("MCP-Protocol-Version");
            if (version != null && !McpProtocol.SUPPORTED_VERSIONS.contains(version)) {
                send(exchange, 400, McpProtocol.error(JsonNull.INSTANCE, McpProtocol.INVALID_REQUEST,
                        "Versão do MCP não suportada. Use initialize com: " + McpProtocol.SUPPORTED_VERSIONS));
                return;
            }
            byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
            if (body.length > MAX_BODY_BYTES) {
                send(exchange, 413, null);
                return;
            }
            Optional<String> response = protocol.handle(new String(body, StandardCharsets.UTF_8));
            send(exchange, response.isPresent() ? 200 : 202, response.orElse(null));
        }
    }

    private static void send(HttpExchange exchange, int status, String json) throws IOException {
        if (json == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}

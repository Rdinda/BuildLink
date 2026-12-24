package dev.buildlink.http;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.buildlink.Problem;
import dev.buildlink.mcp.McpProtocol;
import dev.buildlink.schematic.SchematicReader;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;

/** Servidor acessível apenas neste computador: MCP, consultas do visualizador e a própria página. */
public final class LocalServer implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int MAX_BODY_BYTES = 1024 * 1024;
    private static final int MAX_UPLOAD_BYTES = SchematicReader.MAX_FILE_BYTES;

    private static final String MCP_PATH = "/mcp";
    private static final String API_PREFIX = "/api/";
    private static final String UPLOAD_PREFIX = "upload/";
    private static final String SESSION_PATH = "/api/session";
    private static final String PAGE_ROOT = "/buildlink-web";
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "html", "text/html; charset=utf-8",
            "js", "text/javascript; charset=utf-8",
            "css", "text/css; charset=utf-8");

    private final McpProtocol protocol;
    private final Api api;
    private final String viewerToken;
    private final byte[] mcpAuthorization;
    private final byte[] viewerAuthorization;
    private final Tickets tickets;
    private final HttpServer server;
    private final ExecutorService executor;
    private final Set<String> allowedOrigins;

    /**
     * A porta 0 escolhe uma porta livre. As chaves são distintas para que a IA, que só tem a do MCP, não possa aprovar
     * as próprias propostas.
     */
    public LocalServer(int port, String mcpToken, String viewerToken, McpProtocol protocol, Api api, Tickets tickets) throws IOException {
        this.protocol = protocol;
        this.api = api;
        this.viewerToken = viewerToken;
        this.mcpAuthorization = authorization(mcpToken);
        this.viewerAuthorization = authorization(viewerToken);
        this.tickets = tickets;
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

    public String mcpUrl() {
        return "http://127.0.0.1:" + port() + MCP_PATH;
    }

    /** Endereço que abre o visualizador uma única vez. O código vai no fragmento, que não sai do navegador. */
    public String viewerUrl() {
        return "http://127.0.0.1:" + port() + "/#" + tickets.issue();
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            String origin = exchange.getRequestHeaders().getFirst("Origin");
            if (origin != null && !allowedOrigins.contains(origin)) {
                send(exchange, 403, null);
                return;
            }
            String path = exchange.getRequestURI().getPath();
            if (path.equals(SESSION_PATH)) {
                openSession(exchange);
            } else if (path.equals(MCP_PATH) || path.startsWith(API_PREFIX)) {
                if (!isAuthorized(exchange, path.equals(MCP_PATH) ? mcpAuthorization : viewerAuthorization)) {
                    exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
                    send(exchange, 401, null);
                } else if (path.equals(MCP_PATH)) {
                    handleMcp(exchange);
                } else {
                    handleApi(exchange, path);
                }
            } else {
                sendPage(exchange, path);
            }
        }
    }

    private static byte[] authorization(String token) {
        return ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }

    private static boolean isAuthorized(HttpExchange exchange, byte[] expected) {
        String given = exchange.getRequestHeaders().getFirst("Authorization");
        return given != null && MessageDigest.isEqual(expected, given.getBytes(StandardCharsets.UTF_8));
    }

    private void handleMcp(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        String version = exchange.getRequestHeaders().getFirst("MCP-Protocol-Version");
        if (version != null && !McpProtocol.SUPPORTED_VERSIONS.contains(version)) {
            send(exchange, 400, McpProtocol.unsupportedVersion());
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

    /** Troca o código de uso único pela chave do visualizador. */
    private void openSession(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        String ticket = new String(exchange.getRequestBody().readNBytes(64), StandardCharsets.UTF_8);
        if (!tickets.redeem(ticket)) {
            send(exchange, 401, null);
            return;
        }
        JsonObject session = new JsonObject();
        session.addProperty("token", viewerToken);
        send(exchange, 200, session.toString());
    }

    private void handleApi(HttpExchange exchange, String path) throws IOException {
        String route = path.substring(API_PREFIX.length());
        int status;
        Reply body;
        try {
            Optional<Reply> result = Optional.empty();
            if ("POST".equals(exchange.getRequestMethod()) && route.startsWith(UPLOAD_PREFIX)) {
                byte[] file = exchange.getRequestBody().readNBytes(MAX_UPLOAD_BYTES + 1);
                if (file.length > MAX_UPLOAD_BYTES) {
                    throw Problem.invalid("file_too_large", MAX_UPLOAD_BYTES / 1024 / 1024);
                }
                result = Optional.of(api.upload(route.substring(UPLOAD_PREFIX.length()), query(exchange.getRequestURI().getRawQuery()), file));
            } else if ("POST".equals(exchange.getRequestMethod())) {
                api.post(route, new String(exchange.getRequestBody().readNBytes(64), StandardCharsets.UTF_8));
            } else if (requireMethod(exchange, "GET")) {
                result = api.get(route, query(exchange.getRequestURI().getRawQuery()));
            } else {
                return;
            }
            status = result.isPresent() ? 200 : 204;
            body = result.orElse(null);
        } catch (Exception e) {
            boolean expected = e instanceof IllegalArgumentException || e instanceof IllegalStateException;
            if (!expected) {
                LOGGER.warn("Viewer request {} failed", route, e);
            }
            JsonObject error = new JsonObject();
            error.addProperty("error", Problem.describe(e).getString());
            status = e instanceof IllegalArgumentException ? 400 : 503;
            body = Reply.json(error);
        }
        if (body == null) {
            send(exchange, status, null);
        } else {
            sendBytes(exchange, status, body.type(), body.body());
        }
    }

    private static void sendPage(HttpExchange exchange, String path) throws IOException {
        if (!requireMethod(exchange, "GET")) {
            return;
        }
        String file = path.equals("/") ? "/index.html" : path;
        String type = CONTENT_TYPES.get(file.substring(file.lastIndexOf('.') + 1));
        // Só nomes simples, como os que o Vite gera: nada de "..", que sairia da pasta da página.
        if (type == null || !file.matches("(/assets)?/[A-Za-z0-9_-]+\\.[a-z]+")) {
            send(exchange, 404, null);
            return;
        }
        try (InputStream content = LocalServer.class.getResourceAsStream(PAGE_ROOT + file)) {
            if (content == null) {
                send(exchange, 404, null);
                return;
            }
            exchange.getResponseHeaders().set("Content-Security-Policy", "default-src 'self'; frame-ancestors 'none'");
            sendBytes(exchange, 200, type, content.readAllBytes());
        }
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> query = new HashMap<>();
        if (raw != null) {
            for (String pair : raw.split("&")) {
                int equals = pair.indexOf('=');
                if (equals > 0) {
                    query.put(pair.substring(0, equals), URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
                }
            }
        }
        return query;
    }

    private static boolean requireMethod(HttpExchange exchange, String method) throws IOException {
        if (method.equals(exchange.getRequestMethod())) {
            return true;
        }
        exchange.getResponseHeaders().set("Allow", method);
        send(exchange, 405, null);
        return false;
    }

    private static void send(HttpExchange exchange, int status, String json) throws IOException {
        if (json == null) {
            exchange.sendResponseHeaders(status, -1);
        } else {
            sendBytes(exchange, status, "application/json", json.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void sendBytes(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}

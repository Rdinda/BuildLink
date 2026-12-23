package dev.buildlink.mcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Mensagens JSON-RPC do MCP, sem depender de rede nem do Minecraft. */
public final class McpProtocol {
    public static final String LATEST_VERSION = "2025-11-25";
    public static final List<String> SUPPORTED_VERSIONS = List.of(LATEST_VERSION, "2025-06-18");

    static final int PARSE_ERROR = -32700;
    static final int INVALID_REQUEST = -32600;
    static final int METHOD_NOT_FOUND = -32601;
    static final int INVALID_PARAMS = -32602;

    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

    private final String serverVersion;
    private final String instructions;
    private final Map<String, McpTool> tools = new LinkedHashMap<>();

    public McpProtocol(String serverVersion, String instructions, List<McpTool> tools) {
        this.serverVersion = serverVersion;
        this.instructions = instructions;
        tools.forEach(tool -> this.tools.put(tool.name(), tool));
    }

    /** Devolve a resposta, ou vazio quando a mensagem não pede uma (notificações e respostas). */
    public Optional<String> handle(String body) {
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(body);
        } catch (JsonParseException e) {
            return Optional.of(error(JsonNull.INSTANCE, PARSE_ERROR, "JSON inválido"));
        }
        if (!parsed.isJsonObject()) {
            return Optional.of(error(JsonNull.INSTANCE, INVALID_REQUEST, "Envie uma única mensagem JSON-RPC"));
        }

        JsonObject message = parsed.getAsJsonObject();
        JsonElement id = message.has("id") ? message.get("id") : JsonNull.INSTANCE;
        if (!message.has("method") && (message.has("result") || message.has("error"))) {
            return Optional.empty();
        }
        String method = string(message.get("method"));
        if (method == null || !"2.0".equals(string(message.get("jsonrpc")))) {
            return Optional.of(error(id, INVALID_REQUEST, "Mensagem JSON-RPC inválida"));
        }
        if (!message.has("id")) {
            return Optional.empty();
        }
        if (message.has("params") && !message.get("params").isJsonObject()) {
            return Optional.of(error(id, INVALID_PARAMS, "params deve ser um objeto"));
        }
        JsonObject params = message.has("params") ? message.getAsJsonObject("params") : new JsonObject();

        return Optional.of(switch (method) {
            case "initialize" -> result(id, initialize(params));
            case "ping" -> result(id, new JsonObject());
            case "tools/list" -> result(id, listTools());
            case "tools/call" -> callTool(id, params);
            default -> error(id, METHOD_NOT_FOUND, "Método desconhecido: " + method);
        });
    }

    /** Corpo do erro HTTP para clientes que pedem uma versão desconhecida; eles recuam para initialize. */
    public static String unsupportedVersion() {
        return error(JsonNull.INSTANCE, INVALID_REQUEST,
                "Versão do MCP não suportada. Use initialize com: " + SUPPORTED_VERSIONS);
    }

    private static String error(JsonElement id, int code, String message) {
        JsonObject error = new JsonObject();
        error.addProperty("code", code);
        error.addProperty("message", message);
        return envelope(id, "error", error);
    }

    private JsonObject initialize(JsonObject params) {
        String requested = string(params.get("protocolVersion"));
        JsonObject serverInfo = new JsonObject();
        serverInfo.addProperty("name", "buildlink");
        serverInfo.addProperty("title", "BuildLink");
        serverInfo.addProperty("version", serverVersion);
        JsonObject capabilities = new JsonObject();
        capabilities.add("tools", new JsonObject());

        JsonObject result = new JsonObject();
        result.addProperty("protocolVersion", SUPPORTED_VERSIONS.contains(requested) ? requested : LATEST_VERSION);
        result.add("capabilities", capabilities);
        result.add("serverInfo", serverInfo);
        result.addProperty("instructions", instructions);
        return result;
    }

    private JsonObject listTools() {
        JsonArray list = new JsonArray();
        for (McpTool tool : tools.values()) {
            JsonObject annotations = new JsonObject();
            annotations.addProperty("readOnlyHint", tool.readOnly());
            annotations.addProperty("destructiveHint", false);
            annotations.addProperty("openWorldHint", false);
            JsonObject entry = new JsonObject();
            entry.addProperty("name", tool.name());
            entry.addProperty("description", tool.description());
            entry.add("inputSchema", tool.inputSchema());
            entry.add("annotations", annotations);
            list.add(entry);
        }
        JsonObject result = new JsonObject();
        result.add("tools", list);
        return result;
    }

    private String callTool(JsonElement id, JsonObject params) {
        String name = string(params.get("name"));
        McpTool tool = name == null ? null : tools.get(name);
        if (tool == null) {
            return error(id, INVALID_PARAMS, "Ferramenta desconhecida: " + name);
        }
        JsonElement arguments = params.has("arguments") ? params.get("arguments") : new JsonObject();
        if (!arguments.isJsonObject()) {
            return error(id, INVALID_PARAMS, "arguments deve ser um objeto");
        }
        try {
            return result(id, toolResult(GSON.toJson(tool.call(arguments.getAsJsonObject())), false));
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return result(id, toolResult(reason, true));
        }
    }

    private static JsonObject toolResult(String text, boolean isError) {
        JsonObject content = new JsonObject();
        content.addProperty("type", "text");
        content.addProperty("text", text);
        JsonArray contents = new JsonArray();
        contents.add(content);
        JsonObject result = new JsonObject();
        result.add("content", contents);
        result.addProperty("isError", isError);
        return result;
    }

    private static String result(JsonElement id, JsonObject result) {
        return envelope(id, "result", result);
    }

    private static String envelope(JsonElement id, String key, JsonObject value) {
        JsonObject message = new JsonObject();
        message.addProperty("jsonrpc", "2.0");
        message.add("id", id);
        message.add(key, value);
        return GSON.toJson(message);
    }

    private static String string(JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                ? element.getAsString()
                : null;
    }
}

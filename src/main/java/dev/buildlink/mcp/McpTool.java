package dev.buildlink.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Uma ferramenta que a IA pode chamar. */
public interface McpTool {
    String name();

    String description();

    /** JSON Schema dos argumentos. */
    JsonObject inputSchema();

    /** Falhas lançadas aqui chegam à IA como erro da ferramenta, com a mensagem da exceção. */
    JsonElement call(JsonObject arguments) throws Exception;
}

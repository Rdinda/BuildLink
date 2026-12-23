package dev.buildlink.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Devolve os argumentos recebidos, ou falha quando recebe "fail". */
record FakeTool() implements McpTool {
    @Override
    public String name() {
        return "echo";
    }

    @Override
    public String description() {
        return "Eco";
    }

    @Override
    public JsonObject inputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        return schema;
    }

    @Override
    public JsonElement call(JsonObject arguments) {
        if (arguments.has("fail")) {
            throw new IllegalStateException("falhou de propósito");
        }
        return arguments;
    }
}

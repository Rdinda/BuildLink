package dev.buildlink.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.buildlink.mcp.McpTool;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class SearchBlocksTool implements McpTool {
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    private final MinecraftServer server;

    public SearchBlocksTool(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public String name() {
        return "search_blocks";
    }

    @Override
    public String description() {
        return "Busca blocos que existem neste mundo, inclusive os de mods. Devolve o ID, o nome e os estados "
                + "possíveis, com o valor padrão de cada um. Use só IDs devolvidos aqui.";
    }

    @Override
    public JsonObject inputSchema() {
        JsonObject properties = new JsonObject();
        properties.add("query", property("string",
                "Palavras que devem aparecer no ID ou no nome, por exemplo \"oak stairs\". Vazio lista todos."));
        properties.add("mod", property("string", "ID do mod, por exemplo \"minecraft\" ou \"create\"."));
        JsonObject limit = property("integer", "Máximo de resultados. Padrão: " + DEFAULT_LIMIT + ".");
        limit.addProperty("minimum", 1);
        limit.addProperty("maximum", MAX_LIMIT);
        properties.add("limit", limit);
        JsonObject offset = property("integer", "Quantos resultados pular, para ver a próxima página.");
        offset.addProperty("minimum", 0);
        properties.add("offset", offset);

        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        schema.addProperty("additionalProperties", false);
        return schema;
    }

    @Override
    public JsonElement call(JsonObject arguments) throws Exception {
        List<String> words = Arrays.stream(normalize(string(arguments, "query")).split("\\s+"))
                .filter(word -> !word.isEmpty())
                .toList();
        String mod = string(arguments, "mod").trim();
        int limit = integer(arguments, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT);
        int offset = integer(arguments, "offset", 0, 0, Integer.MAX_VALUE);
        return ServerThread.call(server, () -> search(words, mod, limit, offset));
    }

    private static JsonObject search(List<String> words, String mod, int limit, int offset) {
        List<Block> matches = BuiltInRegistries.BLOCK.stream().filter(block -> {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (!mod.isEmpty() && !id.getNamespace().equals(mod)) {
                return false;
            }
            String text = normalize(id + " " + block.getName().getString());
            return words.stream().allMatch(text::contains);
        }).toList();

        JsonArray blocks = new JsonArray();
        matches.stream().skip(offset).limit(limit).forEach(block -> blocks.add(describe(block)));
        JsonObject result = new JsonObject();
        result.addProperty("total", matches.size());
        result.add("blocks", blocks);
        return result;
    }

    private static JsonObject describe(Block block) {
        JsonObject json = new JsonObject();
        json.addProperty("id", BuiltInRegistries.BLOCK.getKey(block).toString());
        json.addProperty("name", block.getName().getString());
        if (!block.getStateDefinition().getProperties().isEmpty()) {
            JsonObject states = new JsonObject();
            block.getStateDefinition().getProperties()
                    .forEach(property -> states.add(property.getName(), state(block.defaultBlockState(), property)));
            json.add("states", states);
        }
        return json;
    }

    private static <T extends Comparable<T>> JsonObject state(BlockState defaults, Property<T> property) {
        JsonArray values = new JsonArray();
        property.getPossibleValues().forEach(value -> values.add(property.getName(value)));
        JsonObject json = new JsonObject();
        json.addProperty("default", property.getName(defaults.getValue(property)));
        json.add("values", values);
        return json;
    }

    /** Ignora maiúsculas, acentos e o "_" dos IDs. */
    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('_', ' ')
                .toLowerCase(Locale.ROOT);
    }

    private static JsonObject property(String type, String description) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type);
        json.addProperty("description", description);
        return json;
    }

    private static String string(JsonObject arguments, String key) {
        if (!arguments.has(key)) {
            return "";
        }
        if (arguments.get(key) instanceof JsonPrimitive value && value.isString()) {
            return value.getAsString();
        }
        throw new IllegalArgumentException(key + " deve ser um texto");
    }

    private static int integer(JsonObject arguments, String key, int fallback, int min, int max) {
        if (!arguments.has(key)) {
            return fallback;
        }
        if (arguments.get(key) instanceof JsonPrimitive value && value.isNumber()) {
            double number = value.getAsDouble();
            if (number == Math.rint(number) && number >= min && number <= max) {
                return (int) number;
            }
        }
        throw new IllegalArgumentException(key + " deve ser um número inteiro entre " + min + " e " + max);
    }
}

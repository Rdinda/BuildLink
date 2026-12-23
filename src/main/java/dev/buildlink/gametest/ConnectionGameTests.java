package dev.buildlink.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.buildlink.BuildLink;
import dev.buildlink.BuildLinkServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Chama as ferramentas por HTTP com um mundo real aberto. */
@GameTestHolder(BuildLink.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConnectionGameTests {
    private static final String TEMPLATE = "gametest_empty";
    /** O servidor de testes não espera entre ticks, então o limite precisa ser folgado. */
    private static final int TIMEOUT_TICKS = 100_000;

    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    private ConnectionGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = TIMEOUT_TICKS)
    public static void readsWorldInfo(GameTestHelper helper) {
        callTool(helper, "world_info", "{}", info -> {
            helper.assertValueEqual(info.get("minecraft_version").getAsString(), "1.21.1", "versão");
            helper.assertValueEqual(info.get("block_count").getAsInt(), BuiltInRegistries.BLOCK.size(), "total de blocos");
            helper.assertTrue(info.get("player").isJsonNull(), "não há jogador neste teste");
            helper.assertTrue(contains(info.getAsJsonArray("mods"), "buildlink"), "falta o próprio mod");
            helper.assertTrue(contains(info.getAsJsonArray("dimensions"), "minecraft:overworld"), "falta a dimensão");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = TIMEOUT_TICKS)
    public static void findsBlocksWithTheirStates(GameTestHelper helper) {
        callTool(helper, "search_blocks", "{\"query\":\"Dark oak_STAIRS\",\"mod\":\"minecraft\"}", found -> {
            helper.assertValueEqual(found.get("total").getAsInt(), 1, "total");
            JsonObject block = found.getAsJsonArray("blocks").get(0).getAsJsonObject();
            helper.assertValueEqual(block.get("id").getAsString(), "minecraft:dark_oak_stairs", "id");
            JsonObject facing = block.getAsJsonObject("states").getAsJsonObject("facing");
            helper.assertValueEqual(facing.get("default").getAsString(), "north", "direção padrão");
            helper.assertValueEqual(facing.getAsJsonArray("values").size(), 4, "direções");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = TIMEOUT_TICKS)
    public static void pagesThroughEveryBlock(GameTestHelper helper) {
        int total = BuiltInRegistries.BLOCK.size();
        callTool(helper, "search_blocks", "{\"limit\":200,\"offset\":" + (total - 3) + "}", found -> {
            helper.assertValueEqual(found.get("total").getAsInt(), total, "total");
            helper.assertValueEqual(found.getAsJsonArray("blocks").size(), 3, "última página");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = TIMEOUT_TICKS)
    public static void refusesInvalidArguments(GameTestHelper helper) {
        CompletableFuture<JsonObject> response = request("search_blocks", "{\"limit\":0}");
        helper.succeedWhen(() -> {
            helper.assertTrue(response.isDone(), "sem resposta");
            helper.assertTrue(response.join().get("isError").getAsBoolean(), "deveria recusar limit 0");
        });
    }

    private static void callTool(GameTestHelper helper, String tool, String arguments, Consumer<JsonObject> check) {
        CompletableFuture<JsonObject> response = request(tool, arguments);
        helper.succeedWhen(() -> {
            helper.assertTrue(response.isDone(), "sem resposta");
            JsonObject result = response.join();
            String text = result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
            helper.assertFalse(result.get("isError").getAsBoolean(), text);
            check.accept(JsonParser.parseString(text).getAsJsonObject());
        });
    }

    private static CompletableFuture<JsonObject> request(String tool, String arguments) {
        var connection = BuildLinkServer.connection().orElseThrow();
        HttpRequest request = HttpRequest.newBuilder(URI.create(connection.server().url()))
                .header("Authorization", "Bearer " + connection.token())
                .POST(BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\""
                        + tool + "\",\"arguments\":" + arguments + "}}"))
                .build();
        return CLIENT.sendAsync(request, BodyHandlers.ofString())
                .thenApply(response -> JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("result"));
    }

    private static boolean contains(JsonArray entries, String id) {
        return entries.asList().stream().anyMatch(entry -> entry.getAsJsonObject().get("id").getAsString().equals(id));
    }
}

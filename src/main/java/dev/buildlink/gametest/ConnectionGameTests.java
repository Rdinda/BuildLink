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
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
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

    @GameTest(template = TEMPLATE, timeoutTicks = TIMEOUT_TICKS)
    public static void readsRegionAsLayers(GameTestHelper helper) {
        helper.setBlock(0, 1, 0, Blocks.STONE);
        helper.setBlock(2, 1, 1, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
        BlockPos from = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos to = helper.absolutePos(new BlockPos(2, 2, 1));
        callTool(helper, "read_region", box(to, from), region -> {
            JsonArray layers = region.getAsJsonArray("layers");
            helper.assertValueEqual(layers.size(), 1, "camadas sem contar a de ar");
            JsonObject layer = layers.get(0).getAsJsonObject();
            helper.assertValueEqual(layer.get("y_from").getAsInt(), from.getY(), "altura");
            helper.assertValueEqual(layer.get("rows").toString(), "[\"A..\",\"..B\"]", "linhas");
            JsonObject legend = region.getAsJsonObject("legend");
            helper.assertValueEqual(legend.get("A").getAsString(), "minecraft:stone", "pedra");
            helper.assertTrue(legend.get("B").getAsString().startsWith("minecraft:oak_stairs[facing=east"), "escada");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = TIMEOUT_TICKS)
    public static void doesNotLoadDistantTerrain(GameTestHelper helper) {
        CompletableFuture<JsonObject> response =
                request("read_region", box(new BlockPos(1_000_000, 0, 0), new BlockPos(1_000_001, 0, 0)));
        helper.succeedWhen(() -> {
            helper.assertTrue(response.isDone(), "sem resposta");
            helper.assertTrue(response.join().toString().contains("não está carregada"), "deveria recusar");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = TIMEOUT_TICKS)
    public static void describesShapesToTheViewer(GameTestHelper helper) {
        helper.setBlock(1, 1, 1, Blocks.OAK_SLAB);
        helper.setBlock(2, 1, 1, Blocks.GLASS);
        BlockPos center = helper.absolutePos(new BlockPos(1, 1, 1));
        var connection = BuildLinkServer.connection().orElseThrow();
        URI uri = URI.create("http://127.0.0.1:" + connection.server().port() + "/api/region?radius=16&x="
                + center.getX() + "&y=" + center.getY() + "&z=" + center.getZ());
        var response = CLIENT.sendAsync(HttpRequest.newBuilder(uri)
                .header("Authorization", "Bearer " + connection.viewerToken()).build(), BodyHandlers.ofString());
        helper.succeedWhen(() -> {
            helper.assertTrue(response.isDone(), "sem resposta");
            JsonObject region = JsonParser.parseString(response.join().body()).getAsJsonObject();
            JsonObject slab = state(region, "minecraft:oak_slab");
            helper.assertValueEqual(slab.get("boxes").toString(), "[[0.0,0.0,0.0,1.0,0.5,1.0]]", "laje");
            helper.assertFalse(slab.get("solid").getAsBoolean(), "laje não cobre os vizinhos");
            helper.assertTrue(state(region, "minecraft:glass").get("translucent").getAsBoolean(), "vidro");
        });
    }

    /** Do pedido da IA ao mundo, passando pela aprovação na página. Só este teste usa as propostas da conexão. */
    @GameTest(template = TEMPLATE, timeoutTicks = TIMEOUT_TICKS)
    public static void buildsWhatThePlayerApproves(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        String edit = String.format("{\"title\":\"Teste\",\"operations\":[{\"op\":\"set\",\"block\":\"minecraft:gold_block\","
                + "\"positions\":[[%d,%d,%d]]}]}", pos.getX(), pos.getY(), pos.getZ());
        var connection = BuildLinkServer.connection().orElseThrow();
        CompletableFuture<List<Integer>> decision = request("propose_edit", edit)
                .thenApply(result -> JsonParser.parseString(result.getAsJsonArray("content").get(0).getAsJsonObject()
                        .get("text").getAsString()).getAsJsonObject().get("id").getAsString())
                .thenCompose(id -> approve(connection.mcpToken(), id).thenCompose(refused ->
                        approve(connection.viewerToken(), id).thenApply(accepted -> List.of(refused, accepted))));
        helper.succeedWhen(() -> {
            helper.assertTrue(decision.isDone(), "sem resposta");
            helper.assertValueEqual(decision.join(), List.of(401, 204), "a IA não aprova; o jogador, sim");
            helper.assertBlockPresent(Blocks.GOLD_BLOCK, 1, 1, 1);
        });
    }

    private static CompletableFuture<Integer> approve(String token, String id) {
        URI uri = URI.create("http://127.0.0.1:" + BuildLinkServer.connection().orElseThrow().server().port()
                + "/api/proposal/approve");
        return CLIENT.sendAsync(HttpRequest.newBuilder(uri).header("Authorization", "Bearer " + token)
                .POST(BodyPublishers.ofString(id)).build(), BodyHandlers.discarding()).thenApply(HttpResponse::statusCode);
    }

    private static JsonObject state(JsonObject region, String prefix) {
        return region.getAsJsonArray("palette").asList().stream().map(entry -> entry.getAsJsonObject())
                .filter(entry -> entry.get("state").getAsString().startsWith(prefix)).findFirst().orElseThrow();
    }

    private static String box(BlockPos from, BlockPos to) {
        return String.format("{\"x1\":%d,\"y1\":%d,\"z1\":%d,\"x2\":%d,\"y2\":%d,\"z2\":%d}",
                from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ());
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
        HttpRequest request = HttpRequest.newBuilder(URI.create(connection.server().mcpUrl()))
                .header("Authorization", "Bearer " + connection.mcpToken())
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

package dev.buildlink.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import dev.buildlink.Problem;
import dev.buildlink.client.GameLanguage;
import dev.buildlink.client.PlayerSkins;
import dev.buildlink.client.mesh.SceneMesh;
import dev.buildlink.edit.History;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import dev.buildlink.http.Api;
import dev.buildlink.http.Reply;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.fml.loading.FMLEnvironment;

/** Dados e ações do visualizador. */
public final class ViewerApi implements Api {
    private static final List<Integer> RADII = List.of(16, 32, 48);
    private static final int BLOCKS_BELOW = 16;
    private static final int BLOCKS_ABOVE = 32;
    private static final int MAX_STEP = 64;

    private final MinecraftServer server;
    private final Proposals proposals;

    public ViewerApi(MinecraftServer server, Proposals proposals) {
        this.server = server;
        this.proposals = proposals;
    }

    @Override
    public Optional<Reply> get(String path, Map<String, String> query) throws Exception {
        return switch (path) {
            case "world" -> Optional.of(Reply.json(ServerThread.call(server, this::world)));
            case "region" -> region(query);
            case "proposal" -> Optional.of(proposal());
            case "skin" -> hasGraphics() ? Optional.of(Reply.json(PlayerSkins.read())) : Optional.empty();
            default -> throw new IllegalArgumentException("Unknown query: " + path);
        };
    }

    @Override
    public void post(String path, String body) throws Exception {
        String[] words = body.split(" ");
        int id = number(words, 0);
        ServerThread.call(server, () -> switch (path) {
            case "proposal/move" -> proposals.adjust(id, layout ->
                    layout.moved(number(words, 1), number(words, 2), number(words, 3)));
            case "proposal/turn" -> proposals.adjust(id, layout -> layout.turned(number(words, 1)));
            case "proposal/resize" -> proposals.adjust(id, layout -> layout.resized(axis(words), number(words, 2)));
            case "proposal/adjust" -> proposals.reopen(id);
            case "proposal/approve" -> proposals.approve(id);
            case "proposal/reject" -> proposals.reject(id);
            case "proposal/undo" -> proposals.undo(id);
            default -> throw new IllegalArgumentException("Unknown action: " + path);
        });
    }

    @Override
    public Reply upload(String path, Map<String, String> query, byte[] file) throws Exception {
        if (!path.equals("schematic")) {
            throw new IllegalArgumentException("Unknown upload: " + path);
        }
        SchematicImport.Result result = SchematicImport.run(server, proposals, query.getOrDefault("name", ""), file);
        JsonObject ignored = new JsonObject();
        result.ignored().forEach(ignored::addProperty);
        JsonObject json = new JsonObject();
        json.addProperty("id", result.proposal().id());
        json.add("ignored", ignored);
        return Reply.json(json);
    }

    private static int number(String[] words, int index) {
        try {
            int number = Integer.parseInt(words[index]);
            if (index == 0 || Math.abs(number) <= MAX_STEP) {
                return number;
            }
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            // Cai na mensagem abaixo.
        }
        throw new IllegalArgumentException("Send the proposal number and adjustments of up to " + MAX_STEP + " blocks");
    }

    private static Direction.Axis axis(String[] words) {
        Direction.Axis axis = words.length > 1 ? Direction.Axis.byName(words[1]) : null;
        if (axis == null) {
            throw new IllegalArgumentException("The axis must be x, y or z");
        }
        return axis;
    }

    private JsonObject world() {
        JsonObject json = new JsonObject();
        json.addProperty("world", server.getWorldData().getLevelName());
        json.addProperty("language", hasGraphics() ? GameLanguage.code() : Language.DEFAULT);
        json.add("player", Players.owner(server).<JsonElement>map(ViewerApi::describe).orElse(JsonNull.INSTANCE));
        json.add("pending", summary(proposals.pending()));
        JsonArray history = new JsonArray();
        proposals.history().reversed().forEach(entry -> history.add(describe(entry)));
        json.add("history", history);
        return json;
    }

    private static JsonObject describe(ServerPlayer player) {
        JsonObject json = Players.describe(player);
        json.addProperty("exactX", player.getX());
        json.addProperty("exactY", player.getY());
        json.addProperty("exactZ", player.getZ());
        json.addProperty("yaw", player.getYRot());
        json.addProperty("pitch", player.getXRot());
        json.addProperty("skin", hasGraphics() ? PlayerSkins.id() : "");
        return json;
    }

    /** O servidor dos testes de jogo não tem a parte gráfica. */
    private static boolean hasGraphics() {
        return FMLEnvironment.dist.isClient();
    }

    private static JsonElement summary(Optional<Proposal> proposal) {
        return proposal.<JsonElement>map(value -> {
            JsonObject json = new JsonObject();
            json.addProperty("id", value.id());
            json.addProperty("title", value.title());
            json.addProperty("dimension", value.dimension().location().toString());
            json.addProperty("placed", value.placed());
            json.addProperty("replaced", value.replaced());
            json.addProperty("removed", value.removed());
            json.addProperty("containers", value.containers());
            json.addProperty("revision", value.revision());
            json.add("min", array(value.layout().min()));
            json.add("size", array(value.layout().size()));
            return json;
        }).orElse(JsonNull.INSTANCE);
    }

    private static JsonObject describe(History.Entry entry) {
        JsonObject json = new JsonObject();
        json.addProperty("id", entry.id());
        json.addProperty("title", entry.title());
        json.addProperty("dimension", entry.dimension().location().toString());
        json.addProperty("state", entry.state().name().toLowerCase(Locale.ROOT));
        json.addProperty("time", entry.time());
        json.addProperty("intact", entry.intact());
        json.addProperty("blocks", entry.placed() + entry.replaced() + entry.removed());
        json.add("min", array(entry.min()));
        json.add("size", array(entry.size()));
        return json;
    }

    /** A malha da proposta pendente, com as remoções em vermelho. */
    private Reply proposal() throws Exception {
        record Copy(Proposal proposal, BlockPos min, BlockPos max, SceneLevel level) {}
        Copy copy = ServerThread.call(server, () -> {
            Proposal proposal = proposals.pending()
                    .orElseThrow(() -> Problem.unavailable("not_pending"));
            BoundingBox box = BoundingBox.encapsulatingPositions(proposal.changes().keySet()).orElseThrow();
            BlockPos min = new BlockPos(box.minX(), box.minY(), box.minZ());
            BlockPos max = new BlockPos(box.maxX(), box.maxY(), box.maxZ());
            ServerLevel level = Players.level(server, proposal.dimension().location().toString());
            return new Copy(proposal, min, max, SceneLevel.of(level, min, max, proposal.changes()::get));
        });
        JsonObject header = new JsonObject();
        header.addProperty("revision", copy.proposal.revision());
        header.add("min", array(copy.min));
        header.add("size", array(copy.max.subtract(copy.min).offset(1, 1, 1)));
        byte[] mesh = hasGraphics() ? SceneMesh.build(copy.level, copy.proposal.dimension(), copy.min, copy.max,
                copy.proposal.changes()::forEach, false, header) : new byte[0];
        return Reply.binary(header, mesh);
    }

    private Optional<Reply> region(Map<String, String> query) throws Exception {
        int radius = integer(query, "radius");
        if (!RADII.contains(radius)) {
            throw new IllegalArgumentException("radius must be one of: " + RADII);
        }
        BlockPos center = new BlockPos(integer(query, "x"), integer(query, "y"), integer(query, "z"));
        record Copy(Region region, String version, ResourceKey<Level> dimension, SceneLevel level) {}
        Copy copy = ServerThread.call(server, () -> {
            ServerLevel level = Players.level(server, query.get("dimension"));
            Region region = Region.read(level, center.offset(-radius, -BLOCKS_BELOW, -radius),
                    center.offset(radius, BLOCKS_ABOVE, radius));
            String version = version(region);
            // Os biomas só fazem falta quando a página vai receber a área.
            SceneLevel scene = version.equals(query.get("known")) ? null
                    : SceneLevel.of(level, region.min(), region.max(), region::at);
            return new Copy(region, version, level.dimension(), scene);
        });
        if (copy.level == null) {
            return Optional.empty();
        }
        Region region = copy.region;
        JsonObject header = new JsonObject();
        header.add("min", array(region.min()));
        header.add("size", array(region.sizeX(), region.sizeY(), region.sizeZ()));
        header.addProperty("unloadedColumns", region.unloadedColumns());
        header.addProperty("version", copy.version);
        byte[] mesh = hasGraphics() ? SceneMesh.build(copy.level, copy.dimension, region.min(), region.max(),
                region::forEach, true, header) : new byte[0];
        return Optional.of(Reply.binary(header, mesh));
    }

    private static String version(Region region) {
        int hash = Objects.hash(region.min(), region.palette(), Arrays.hashCode(region.blocks()), region.unloadedColumns());
        return Integer.toHexString(hash) + (hasGraphics() ? "-" + SceneMesh.version() : "");
    }

    private static JsonArray array(Vec3i vector) {
        return array(vector.getX(), vector.getY(), vector.getZ());
    }

    private static JsonArray array(Number... values) {
        JsonArray array = new JsonArray();
        for (Number value : values) {
            array.add(value);
        }
        return array;
    }

    private static int integer(Map<String, String> query, String key) {
        try {
            int value = Integer.parseInt(query.getOrDefault(key, ""));
            if (Math.abs((long) value) <= 30_000_000) {
                return value;
            }
        } catch (NumberFormatException e) {
            // Mesmo erro de um valor fora do limite.
        }
        throw new IllegalArgumentException(key + " must be an integer");
    }
}

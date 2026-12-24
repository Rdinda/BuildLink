package dev.buildlink.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import dev.buildlink.client.PlayerSkins;
import dev.buildlink.edit.History;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import dev.buildlink.http.Api;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.loading.FMLEnvironment;

/** Dados e ações do visualizador. */
public final class ViewerApi implements Api {
    private static final List<Integer> RADII = List.of(16, 32, 48);
    private static final int BLOCKS_BELOW = 16;
    private static final int BLOCKS_ABOVE = 32;
    /** Formatos mais detalhados que isso viram a caixa que os envolve. */
    private static final int MAX_BOXES = 16;
    private static final int MAX_STEP = 64;
    private static final double LIQUID_HEIGHT = 0.875;

    private final MinecraftServer server;
    private final Proposals proposals;

    public ViewerApi(MinecraftServer server, Proposals proposals) {
        this.server = server;
        this.proposals = proposals;
    }

    @Override
    public Optional<String> get(String path, Map<String, String> query) throws Exception {
        return switch (path) {
            case "world" -> Optional.of(ServerThread.call(server, this::world).toString());
            case "region" -> region(query);
            case "proposal" -> Optional.of(ServerThread.call(server, this::proposal).toString());
            case "skin" -> hasSkins() ? Optional.of(PlayerSkins.read().toString()) : Optional.empty();
            default -> throw new IllegalArgumentException("Consulta desconhecida: " + path);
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
            default -> throw new IllegalArgumentException("Ação desconhecida: " + path);
        });
    }

    @Override
    public String upload(String path, Map<String, String> query, byte[] file) throws Exception {
        if (!path.equals("schematic")) {
            throw new IllegalArgumentException("Envio desconhecido: " + path);
        }
        SchematicImport.Result result = SchematicImport.run(server, proposals, query.getOrDefault("name", ""), file);
        JsonObject ignored = new JsonObject();
        result.ignored().forEach(ignored::addProperty);
        JsonObject json = new JsonObject();
        json.addProperty("id", result.proposal().id());
        json.add("ignored", ignored);
        return json.toString();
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
        throw new IllegalArgumentException("Envie o número da proposta e ajustes de até " + MAX_STEP + " blocos");
    }

    private static Direction.Axis axis(String[] words) {
        Direction.Axis axis = words.length > 1 ? Direction.Axis.byName(words[1]) : null;
        if (axis == null) {
            throw new IllegalArgumentException("O eixo deve ser x, y ou z");
        }
        return axis;
    }

    private JsonObject world() {
        JsonObject json = new JsonObject();
        json.addProperty("world", server.getWorldData().getLevelName());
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
        json.addProperty("skin", hasSkins() ? PlayerSkins.id() : "");
        return json;
    }

    /** O servidor dos testes de jogo não tem a parte gráfica. */
    private static boolean hasSkins() {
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

    /** Blocos da proposta pendente: x, y, z e índice da paleta, em inteiros de 32 bits. O índice 0 é remoção. */
    private JsonObject proposal() {
        Proposal proposal = proposals.pending()
                .orElseThrow(() -> new IllegalStateException("Não há proposta pendente"));
        ServerLevel level = Players.level(server, proposal.dimension().location().toString());
        Reference2IntOpenHashMap<BlockState> indexes = new Reference2IntOpenHashMap<>();
        JsonArray palette = new JsonArray();
        palette.add(describe(level, Blocks.AIR.defaultBlockState(), BlockPos.ZERO));
        ByteBuffer cells = ByteBuffer.allocate(proposal.changes().size() * 16).order(ByteOrder.LITTLE_ENDIAN);
        proposal.changes().forEach((pos, state) -> {
            int index = 0;
            if (!state.isAir()) {
                index = indexes.computeIfAbsent(state, key -> {
                    palette.add(describe(level, state, pos));
                    return palette.size() - 1;
                });
            }
            cells.putInt(pos.getX()).putInt(pos.getY()).putInt(pos.getZ()).putInt(index);
        });
        JsonObject json = new JsonObject();
        json.addProperty("revision", proposal.revision());
        json.add("palette", palette);
        json.addProperty("cells", Base64.getEncoder().encodeToString(cells.array()));
        return json;
    }

    private Optional<String> region(Map<String, String> query) throws Exception {
        int radius = integer(query, "radius");
        if (!RADII.contains(radius)) {
            throw new IllegalArgumentException("radius deve ser um destes: " + RADII);
        }
        BlockPos center = new BlockPos(integer(query, "x"), integer(query, "y"), integer(query, "z"));
        JsonObject json = ServerThread.call(server, () -> {
            ServerLevel level = Players.level(server, query.get("dimension"));
            Region region = Region.read(level, center.offset(-radius, -BLOCKS_BELOW, -radius),
                    center.offset(radius, BLOCKS_ABOVE, radius));
            return describe(level, region);
        });
        String version = json.get("version").getAsString();
        return version.equals(query.get("known")) ? Optional.empty() : Optional.of(json.toString());
    }

    private static JsonObject describe(ServerLevel level, Region region) {
        JsonArray palette = new JsonArray();
        for (int i = 0; i < region.palette().size(); i++) {
            palette.add(describe(level, region.palette().get(i), region.samples().get(i)));
        }
        ByteBuffer blocks = ByteBuffer.allocate(region.blocks().length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int index : region.blocks()) {
            blocks.putShort((short) index);
        }
        JsonObject json = new JsonObject();
        json.add("min", array(region.min().getX(), region.min().getY(), region.min().getZ()));
        json.add("size", array(region.sizeX(), region.sizeY(), region.sizeZ()));
        json.addProperty("unloadedColumns", region.unloadedColumns());
        json.add("palette", palette);
        json.addProperty("version", Integer.toHexString(31 * Arrays.hashCode(region.blocks()) + palette.hashCode())
                + "-" + region.unloadedColumns());
        json.addProperty("blocks", Base64.getEncoder().encodeToString(blocks.array()));
        return json;
    }

    private static JsonObject describe(ServerLevel level, BlockState state, BlockPos sample) {
        JsonObject json = new JsonObject();
        json.addProperty("state", BlockStateParser.serialize(state));
        json.addProperty("color", state.getMapColor(level, sample).col);
        boolean liquid = state.getBlock() instanceof LiquidBlock;
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        boolean full = Block.isShapeFullBlock(shape);
        json.addProperty("solid", full && state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
        json.addProperty("translucent", liquid
                || full && state.propagatesSkylightDown(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));

        JsonArray boxes = new JsonArray();
        if (liquid) {
            boxes.add(array(0, 0, 0, 1, LIQUID_HEIGHT, 1));
        } else if (!shape.isEmpty()) {
            List<AABB> parts = shape.toAabbs();
            for (AABB box : parts.size() > MAX_BOXES ? List.of(shape.bounds()) : parts) {
                boxes.add(array(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ));
            }
        }
        json.add("boxes", boxes);
        return json;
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
        throw new IllegalArgumentException(key + " deve ser um número inteiro");
    }
}

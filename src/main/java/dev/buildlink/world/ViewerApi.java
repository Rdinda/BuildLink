package dev.buildlink.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import dev.buildlink.http.Api;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Dados do visualizador: {@code world} e {@code region}. */
public final class ViewerApi implements Api {
    private static final List<Integer> RADII = List.of(16, 32, 48);
    private static final int BLOCKS_BELOW = 16;
    private static final int BLOCKS_ABOVE = 32;
    /** Formatos mais detalhados que isso viram a caixa que os envolve. */
    private static final int MAX_BOXES = 16;
    private static final double LIQUID_HEIGHT = 0.875;

    private final MinecraftServer server;

    public ViewerApi(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public Optional<String> get(String path, Map<String, String> query) throws Exception {
        return switch (path) {
            case "world" -> Optional.of(ServerThread.call(server, this::world).toString());
            case "region" -> region(query);
            default -> throw new IllegalArgumentException("Consulta desconhecida: " + path);
        };
    }

    private JsonObject world() {
        JsonObject json = new JsonObject();
        json.addProperty("world", server.getWorldData().getLevelName());
        json.add("player", Players.owner(server).<JsonElement>map(Players::describe).orElse(JsonNull.INSTANCE));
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

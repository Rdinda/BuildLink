package dev.buildlink.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.buildlink.mcp.McpTool;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;

public final class ReadRegionTool implements McpTool {
    private static final int MAX_SIDE = 64;
    private static final int MAX_BLOCKS = 16_384;
    private static final char AIR = '.';
    /** Um caractere por estado: ASCII primeiro, depois letras gregas e cirílicas. */
    private static final String SYMBOLS = symbols();

    private final MinecraftServer server;

    public ReadRegionTool(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public String name() {
        return "read_region";
    }

    @Override
    public String description() {
        return "Reads the blocks in a box of the world, between two inclusive corners. Returns a legend and layers from "
                + "bottom to top: in each layer, each row is one z (north to south) and each character is one x (west "
                + "to east), starting at min; \".\" is air. Consecutive identical layers are merged, and layers of "
                + "only air are left out. Limits: " + MAX_SIDE + " per side and " + MAX_BLOCKS + " blocks in total.";
    }

    @Override
    public JsonObject inputSchema() {
        JsonObject properties = new JsonObject();
        for (String key : new String[] {"x1", "y1", "z1", "x2", "y2", "z2"}) {
            JsonObject coordinate = new JsonObject();
            coordinate.addProperty("type", "integer");
            properties.add(key, coordinate);
        }
        JsonObject dimension = new JsonObject();
        dimension.addProperty("type", "string");
        dimension.addProperty("description", "Default: the player's dimension.");
        properties.add("dimension", dimension);
        JsonArray required = new JsonArray();
        properties.keySet().stream().filter(key -> !key.equals("dimension")).forEach(required::add);

        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        schema.add("required", required);
        schema.addProperty("additionalProperties", false);
        return schema;
    }

    @Override
    public JsonElement call(JsonObject arguments) throws Exception {
        BlockPos from = new BlockPos(coordinate(arguments, "x1"), coordinate(arguments, "y1"), coordinate(arguments, "z1"));
        BlockPos to = new BlockPos(coordinate(arguments, "x2"), coordinate(arguments, "y2"), coordinate(arguments, "z2"));
        long volume = 1;
        for (int side : new int[] {from.getX() - to.getX(), from.getY() - to.getY(), from.getZ() - to.getZ()}) {
            int length = Math.abs(side) + 1;
            if (length > MAX_SIDE) {
                throw new IllegalArgumentException("Each side can have up to " + MAX_SIDE + " blocks");
            }
            volume *= length;
        }
        if (volume > MAX_BLOCKS) {
            throw new IllegalArgumentException("The region has " + volume + " blocks; the limit is " + MAX_BLOCKS);
        }
        String dimension = arguments.get("dimension") instanceof JsonPrimitive value ? value.getAsString() : null;
        return ServerThread.call(server, () -> {
            var level = Players.level(server, dimension);
            Region region = Region.read(level, from, to);
            if (region.unloadedColumns() > 0) {
                throw new IllegalStateException("Part of the region is not loaded. Ask the player to move closer.");
            }
            JsonObject json = describe(region);
            json.addProperty("dimension", level.dimension().location().toString());
            return json;
        });
    }

    private static JsonObject describe(Region region) {
        if (region.palette().size() - 1 > SYMBOLS.length()) {
            throw new IllegalArgumentException("The region has too many kinds of blocks; read a smaller area");
        }
        JsonObject legend = new JsonObject();
        for (int i = 1; i < region.palette().size(); i++) {
            legend.addProperty(String.valueOf(SYMBOLS.charAt(i - 1)), BlockStateParser.serialize(region.palette().get(i)));
        }

        JsonArray layers = new JsonArray();
        JsonObject last = null;
        for (int y = 0; y < region.sizeY(); y++) {
            JsonArray rows = new JsonArray();
            boolean empty = true;
            for (int z = 0; z < region.sizeZ(); z++) {
                StringBuilder row = new StringBuilder(region.sizeX());
                for (int x = 0; x < region.sizeX(); x++) {
                    int index = region.blocks()[(y * region.sizeZ() + z) * region.sizeX() + x];
                    empty &= index == 0;
                    row.append(index == 0 ? AIR : SYMBOLS.charAt(index - 1));
                }
                rows.add(row.toString());
            }
            int worldY = region.min().getY() + y;
            if (empty) {
                last = null;
            } else if (last != null && last.get("rows").equals(rows)) {
                last.addProperty("y_to", worldY);
            } else {
                last = new JsonObject();
                last.addProperty("y_from", worldY);
                last.addProperty("y_to", worldY);
                last.add("rows", rows);
                layers.add(last);
            }
        }

        JsonObject min = new JsonObject();
        min.addProperty("x", region.min().getX());
        min.addProperty("y", region.min().getY());
        min.addProperty("z", region.min().getZ());
        JsonObject json = new JsonObject();
        json.add("min", min);
        json.add("legend", legend);
        json.add("layers", layers);
        return json;
    }

    private static int coordinate(JsonObject arguments, String key) {
        if (arguments.get(key) instanceof JsonPrimitive value && value.isNumber()) {
            double number = value.getAsDouble();
            if (number == Math.rint(number) && Math.abs(number) <= 30_000_000) {
                return (int) number;
            }
        }
        throw new IllegalArgumentException(key + " must be an integer coordinate");
    }

    private static String symbols() {
        StringBuilder symbols = new StringBuilder();
        for (char[] range : new char[][] {{'A', 'Z'}, {'a', 'z'}, {'0', '9'}, {'α', 'ω'}, {'а', 'я'}}) {
            for (char symbol = range[0]; symbol <= range[1]; symbol++) {
                symbols.append(symbol);
            }
        }
        return symbols.toString();
    }
}

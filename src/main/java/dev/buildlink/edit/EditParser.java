package dev.buildlink.edit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Traduz as operações da IA em um bloco por posição. Operações posteriores prevalecem. */
public final class EditParser {
    /** O mesmo limite do /fill do jogo. */
    public static final int MAX_BLOCKS = 32_768;
    private static final int MAX_COORDINATE = 30_000_000;

    private final HolderLookup<Block> blocks;
    private final Map<BlockPos, BlockState> result = new LinkedHashMap<>();

    private EditParser(HolderLookup<Block> blocks) {
        this.blocks = blocks;
    }

    /** @throws IllegalArgumentException com a operação e o motivo, para a IA corrigir */
    public static Map<BlockPos, BlockState> parse(JsonArray operations, HolderLookup<Block> blocks) {
        EditParser parser = new EditParser(blocks);
        for (int i = 0; i < operations.size(); i++) {
            try {
                parser.add(object(operations.get(i), "the operation"));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Operation " + (i + 1) + ": " + e.getMessage(), e);
            }
        }
        return parser.result;
    }

    private void add(JsonObject operation) {
        switch (string(operation, "op")) {
            case "fill" -> fill(operation);
            case "set" -> set(operation);
            case "layers" -> layers(operation);
            default -> throw new IllegalArgumentException("op must be fill, set or layers");
        }
    }

    private void fill(JsonObject operation) {
        BlockPos from = position(operation.get("from"));
        BlockPos to = position(operation.get("to"));
        BlockState state = block(string(operation, "block"));
        String mode = operation.has("mode") ? string(operation, "mode") : "solid";
        if (!mode.equals("solid") && !mode.equals("walls") && !mode.equals("shell")) {
            throw new IllegalArgumentException("mode must be solid, walls or shell");
        }
        int minX = Math.min(from.getX(), to.getX());
        int maxX = Math.max(from.getX(), to.getX());
        int minY = Math.min(from.getY(), to.getY());
        int maxY = Math.max(from.getY(), to.getY());
        int minZ = Math.min(from.getZ(), to.getZ());
        int maxZ = Math.max(from.getZ(), to.getZ());
        // Conferido antes do laço, para uma caixa enorme e oca não ocupar o servidor.
        if ((maxX - minX + 1L) * (maxY - minY + 1L) * (maxZ - minZ + 1L) > 8L * MAX_BLOCKS) {
            throw new IllegalArgumentException("the box is too large; split the build");
        }
        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    boolean wall = x == minX || x == maxX || z == minZ || z == maxZ;
                    boolean cap = y == minY || y == maxY;
                    if (mode.equals("solid") || wall || cap && mode.equals("shell")) {
                        put(new BlockPos(x, y, z), state);
                    }
                }
            }
        }
    }

    private void set(JsonObject operation) {
        BlockState state = block(string(operation, "block"));
        for (JsonElement position : array(operation.get("positions"), "positions")) {
            put(position(position), state);
        }
    }

    private void layers(JsonObject operation) {
        JsonObject min = object(operation.get("min"), "min");
        int minX = integer(min.get("x"), "min.x");
        int minZ = integer(min.get("z"), "min.z");
        Map<Character, BlockState> legend = new HashMap<>();
        legend.put('.', Blocks.AIR.defaultBlockState());
        object(operation.get("legend"), "legend").asMap().forEach((symbol, id) -> {
            if (symbol.length() != 1 || symbol.equals(".") || symbol.equals(" ")) {
                throw new IllegalArgumentException("each legend symbol must be a single character other than \".\" and space");
            }
            legend.put(symbol.charAt(0), block(text(id, "legend." + symbol)));
        });

        for (JsonElement element : array(operation.get("layers"), "layers")) {
            JsonObject layer = object(element, "each layer");
            int fromY = integer(layer.get("y_from"), "y_from");
            int toY = layer.has("y_to") ? integer(layer.get("y_to"), "y_to") : fromY;
            if (toY < fromY || toY - fromY > 4096) {
                throw new IllegalArgumentException("y_to must be greater than or equal to y_from");
            }
            JsonArray rows = array(layer.get("rows"), "rows");
            for (int y = fromY; y <= toY; y++) {
                for (int z = 0; z < rows.size(); z++) {
                    String row = text(rows.get(z), "each row");
                    for (int x = 0; x < row.length(); x++) {
                        char symbol = row.charAt(x);
                        if (symbol == ' ') {
                            continue;
                        }
                        BlockState state = legend.get(symbol);
                        if (state == null) {
                            throw new IllegalArgumentException("the symbol \"" + symbol + "\" is not in the legend");
                        }
                        put(new BlockPos(minX + x, y, minZ + z), state);
                    }
                }
            }
        }
    }

    private void put(BlockPos pos, BlockState state) {
        result.put(pos, state);
        if (result.size() > MAX_BLOCKS) {
            throw new IllegalArgumentException("the proposal is over " + MAX_BLOCKS + " blocks; split the build");
        }
    }

    private BlockState block(String text) {
        try {
            StringReader reader = new StringReader(text);
            BlockState state = BlockStateParser.parseForBlock(blocks, reader, false).blockState();
            if (reader.canRead()) {
                throw new IllegalArgumentException("invalid block \"" + text + "\": NBT data is not accepted");
            }
            return state;
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("invalid block \"" + text + "\": " + e.getMessage(), e);
        }
    }

    private static BlockPos position(JsonElement element) {
        JsonArray array = array(element, "each position");
        if (array.size() != 3) {
            throw new IllegalArgumentException("each position must be [x, y, z]");
        }
        return new BlockPos(integer(array.get(0), "x"), integer(array.get(1), "y"), integer(array.get(2), "z"));
    }

    private static int integer(JsonElement element, String name) {
        if (element instanceof JsonPrimitive value && value.isNumber()) {
            double number = value.getAsDouble();
            if (number == Math.rint(number) && Math.abs(number) <= MAX_COORDINATE) {
                return (int) number;
            }
        }
        throw new IllegalArgumentException(name + " must be an integer");
    }

    private static String string(JsonObject object, String key) {
        return text(object.get(key), key);
    }

    private static String text(JsonElement element, String name) {
        if (element instanceof JsonPrimitive value && value.isString()) {
            return value.getAsString();
        }
        throw new IllegalArgumentException(name + " must be a string");
    }

    private static JsonArray array(JsonElement element, String name) {
        if (element instanceof JsonArray array) {
            return array;
        }
        throw new IllegalArgumentException(name + " must be a list");
    }

    private static JsonObject object(JsonElement element, String name) {
        if (element instanceof JsonObject object) {
            return object;
        }
        throw new IllegalArgumentException(name + " must be an object");
    }
}

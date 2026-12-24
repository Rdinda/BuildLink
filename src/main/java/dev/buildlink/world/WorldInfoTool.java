package dev.buildlink.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import dev.buildlink.mcp.McpTool;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

public final class WorldInfoTool implements McpTool {
    private final MinecraftServer server;

    public WorldInfoTool(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public String name() {
        return "world_info";
    }

    @Override
    public String description() {
        return "Information about the open world: Minecraft version, installed mods, dimensions with their height "
                + "limits and the player's position. Use it before planning a build.";
    }

    @Override
    public JsonObject inputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.addProperty("additionalProperties", false);
        return schema;
    }

    @Override
    public JsonElement call(JsonObject arguments) throws Exception {
        return ServerThread.call(server, this::read);
    }

    private JsonObject read() {
        JsonObject info = new JsonObject();
        info.addProperty("world", server.getWorldData().getLevelName());
        info.addProperty("minecraft_version", SharedConstants.getCurrentVersion().getName());
        info.addProperty("block_count", BuiltInRegistries.BLOCK.size());
        info.add("player", Players.owner(server).<JsonElement>map(Players::describe).orElse(JsonNull.INSTANCE));

        JsonArray dimensions = new JsonArray();
        for (ServerLevel level : server.getAllLevels()) {
            JsonObject dimension = new JsonObject();
            dimension.addProperty("id", level.dimension().location().toString());
            dimension.addProperty("min_y", level.getMinBuildHeight());
            dimension.addProperty("max_y", level.getMaxBuildHeight() - 1);
            dimensions.add(dimension);
        }
        info.add("dimensions", dimensions);

        JsonArray mods = new JsonArray();
        ModList.get().getMods().forEach(mod -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", mod.getModId());
            entry.addProperty("name", mod.getDisplayName());
            entry.addProperty("version", mod.getVersion().toString());
            mods.add(entry);
        });
        info.add("mods", mods);
        return info;
    }
}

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
import net.minecraft.server.level.ServerPlayer;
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
        return "Informações do mundo aberto: versão do Minecraft, mods instalados, dimensões com limites de altura "
                + "e posição do jogador. Use antes de planejar uma construção.";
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
        info.add("player", player());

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

    /** O dono do mundo; nulo enquanto ele ainda não entrou. */
    private JsonElement player() {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (server.isSingleplayerOwner(player.getGameProfile())) {
                JsonObject json = new JsonObject();
                json.addProperty("dimension", player.level().dimension().location().toString());
                json.addProperty("x", player.getBlockX());
                json.addProperty("y", player.getBlockY());
                json.addProperty("z", player.getBlockZ());
                json.addProperty("facing", player.getDirection().getName());
                return json;
            }
        }
        return JsonNull.INSTANCE;
    }
}

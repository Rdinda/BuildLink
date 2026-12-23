package dev.buildlink.world;

import com.google.gson.JsonObject;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** O dono do mundo e a dimensão em que as consultas acontecem. */
final class Players {
    private Players() {}

    static Optional<ServerPlayer> owner(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream()
                .filter(player -> server.isSingleplayerOwner(player.getGameProfile()))
                .findFirst();
    }

    /** A dimensão pedida ou, sem pedido, a do jogador. */
    static ServerLevel level(MinecraftServer server, String dimension) {
        if (dimension == null) {
            return owner(server).map(ServerPlayer::serverLevel).orElseGet(server::overworld);
        }
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        ServerLevel level = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        if (level == null) {
            throw new IllegalArgumentException("Dimensão desconhecida: " + dimension);
        }
        return level;
    }

    static JsonObject describe(ServerPlayer player) {
        JsonObject json = new JsonObject();
        json.addProperty("dimension", player.level().dimension().location().toString());
        json.addProperty("x", player.getBlockX());
        json.addProperty("y", player.getBlockY());
        json.addProperty("z", player.getBlockZ());
        json.addProperty("facing", player.getDirection().getName());
        return json;
    }
}

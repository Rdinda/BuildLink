package dev.buildlink;

import dev.buildlink.http.LocalServer;
import dev.buildlink.http.Tickets;
import dev.buildlink.mcp.McpProtocol;
import dev.buildlink.world.ReadRegionTool;
import dev.buildlink.world.SearchBlocksTool;
import dev.buildlink.world.ViewerApi;
import dev.buildlink.world.WorldInfoTool;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/** Mantém a conexão da IA ligada enquanto houver um mundo singleplayer aberto. */
public final class BuildLinkServer {
    private static final String INSTRUCTIONS =
            "Conexão com o mundo de Minecraft que o jogador tem aberto. Nesta versão só é possível consultar: "
                    + "ainda não há ferramenta para alterar blocos.";

    private static volatile Connection connection;

    private BuildLinkServer() {}

    public record Connection(LocalServer server, String token) {}

    public static Optional<Connection> connection() {
        return Optional.ofNullable(connection);
    }

    static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (server.isDedicatedServer()) {
            return;
        }
        try {
            ConnectionSettings settings = ConnectionSettings.loadOrCreate(ConnectionSettings.defaultFile());
            String version = ModList.get().getModFileById(BuildLink.MOD_ID).versionString();
            McpProtocol protocol = new McpProtocol(version, INSTRUCTIONS,
                    List.of(new WorldInfoTool(server), new SearchBlocksTool(server), new ReadRegionTool(server)));
            int port = Integer.getInteger("buildlink.port", settings.port());
            LocalServer http = new LocalServer(port, settings.token(), protocol, new ViewerApi(server), new Tickets());
            connection = new Connection(http, settings.token());
            BuildLink.LOGGER.info("Conexão da IA disponível em {}", http.mcpUrl());
        } catch (IOException e) {
            // O mundo continua utilizável sem a conexão; /buildlink informa que ela está desligada.
            BuildLink.LOGGER.error("Não foi possível abrir a conexão da IA", e);
        }
    }

    static void onServerStopping(ServerStoppingEvent event) {
        Connection current = connection;
        connection = null;
        if (current != null) {
            current.server().close();
        }
    }
}

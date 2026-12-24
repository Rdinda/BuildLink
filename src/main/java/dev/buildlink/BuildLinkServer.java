package dev.buildlink;

import dev.buildlink.edit.History;
import dev.buildlink.edit.Proposals;
import dev.buildlink.http.LocalServer;
import dev.buildlink.http.Tickets;
import dev.buildlink.mcp.McpProtocol;
import dev.buildlink.world.ProposalStatusTool;
import dev.buildlink.world.ProposeEditTool;
import dev.buildlink.world.ReadRegionTool;
import dev.buildlink.world.SearchBlocksTool;
import dev.buildlink.world.ViewerApi;
import dev.buildlink.world.WorldInfoTool;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/** Mantém a conexão da IA ligada enquanto houver um mundo singleplayer aberto. */
public final class BuildLinkServer {
    private static final String INSTRUCTIONS =
            "Connection to the Minecraft world the player has open. You propose builds with propose_edit and the "
                    + "player decides: only they can approve, reject or undo. Use blocks that exist in this world, found "
                    + "with search_blocks, and check the terrain with read_region. Talk to the player and name builds in "
                    + "the player's own language.";

    /** Vale enquanto o jogo estiver aberto e nunca vai para o disco, onde a IA poderia lê-la. */
    private static final String VIEWER_TOKEN = ConnectionSettings.randomToken();

    private static volatile Connection connection;

    private BuildLinkServer() {}

    public record Connection(LocalServer server, Proposals proposals, String mcpToken, String viewerToken) {}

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
            Proposals proposals = new Proposals(server,
                    server.overworld().getDataStorage().computeIfAbsent(History.FACTORY, History.FILE), proposal -> BuildLinkCommand.announce(server, proposal));
            McpProtocol protocol = new McpProtocol(version, INSTRUCTIONS,
                    List.of(new WorldInfoTool(server), new SearchBlocksTool(server), new ReadRegionTool(server),
                            new ProposeEditTool(server, proposals), new ProposalStatusTool(server, proposals)));
            int port = Integer.getInteger("buildlink.port", settings.port());
            LocalServer http = new LocalServer(port, settings.token(), VIEWER_TOKEN, protocol,
                    new ViewerApi(server, proposals), new Tickets());
            connection = new Connection(http, proposals, settings.token(), VIEWER_TOKEN);
            BuildLink.LOGGER.info("AI connection available at {}", http.mcpUrl());
        } catch (IOException e) {
            // O mundo continua utilizável sem a conexão; /buildlink informa que ela está desligada.
            BuildLink.LOGGER.error("Could not open the AI connection", e);
        }
    }

    /** A prévia fica guardada com o mundo: ao voltar, o jogador recebe de novo os botões para decidir. */
    static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        MinecraftServer server = event.getEntity().getServer();
        if (server != null && server.isSingleplayerOwner(event.getEntity().getGameProfile())) {
            connection().flatMap(current -> current.proposals().pending())
                    .ifPresent(proposal -> BuildLinkCommand.announce(server, proposal));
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

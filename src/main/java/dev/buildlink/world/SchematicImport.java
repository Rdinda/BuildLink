package dev.buildlink.world;

import dev.buildlink.Problem;
import dev.buildlink.edit.Layout;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import dev.buildlink.schematic.Schematic;
import dev.buildlink.schematic.SchematicReader;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Transforma um arquivo de construção em uma prévia na frente do jogador. */
public final class SchematicImport {
    private static final int GAP = 3;
    private static final int MAX_NAMES = 3;

    private SchematicImport() {}

    /** @param ignored blocos que não existem neste jogo, por nome */
    public record Result(Proposal proposal, Map<String, Integer> ignored) {}

    /**
     * Chame fora da thread do servidor, porque a leitura pode demorar.
     *
     * @throws IllegalArgumentException quando o arquivo não serve, com o motivo para o jogador
     */
    public static Result run(MinecraftServer server, Proposals proposals, String fileName, byte[] file) throws Exception {
        Schematic schematic = SchematicReader.read(file);
        return ServerThread.call(server, () -> {
            ServerPlayer player = Players.owner(server)
                    .orElseThrow(() -> Problem.unavailable("join_first"));
            Proposal proposal = propose(proposals, title(fileName), player.serverLevel(), schematic,
                    player.blockPosition(), player.getDirection());
            if (!schematic.ignored().isEmpty()) {
                player.sendSystemMessage(notice(schematic.ignored()));
            }
            return new Result(proposal, schematic.ignored());
        });
    }

    /** Na frente do jogador ou, se for grande demais para isso, em volta dele. */
    public static Proposal propose(Proposals proposals, String title, ServerLevel level, Schematic schematic,
                                   BlockPos feet, Direction facing) {
        Layout layout = Layout.of(schematic.blocks());
        int distance = layout.size().get(facing.getAxis()) / 2 + GAP;
        Layout inFront = placed(layout, level, feet.relative(facing, distance));
        return proposals.propose(title, level,
                Proposals.isLoaded(level, inFront) ? inFront : placed(layout, level, feet));
    }

    /** Com a base na altura do ponto, ou mais baixo quando o topo passaria do limite do mundo. */
    private static Layout placed(Layout layout, ServerLevel level, BlockPos center) {
        Vec3i size = layout.size();
        int y = Math.max(level.getMinBuildHeight(), Math.min(center.getY(), level.getMaxBuildHeight() - size.getY()));
        BlockPos corner = new BlockPos(center.getX() - size.getX() / 2, y, center.getZ() - size.getZ() / 2);
        BlockPos step = corner.subtract(layout.min());
        return layout.moved(step.getX(), step.getY(), step.getZ());
    }

    static String title(String fileName) {
        String name = fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1);
        int dot = name.lastIndexOf('.');
        String title = (dot > 0 ? name.substring(0, dot) : name).replaceAll("[\\p{Cntrl}§]", "").strip();
        if (title.isEmpty()) {
            return Component.translatable("buildlink.import.untitled").getString();
        }
        return title.length() <= Proposal.MAX_TITLE ? title : title.substring(0, Proposal.MAX_TITLE).strip();
    }

    private static Component notice(Map<String, Integer> ignored) {
        int total = ignored.values().stream().mapToInt(Integer::intValue).sum();
        String names = String.join(", ", ignored.keySet().stream().limit(MAX_NAMES).toList())
                + (ignored.size() > MAX_NAMES ? "…" : "");
        return Component.translatable("buildlink.import.ignored", total, names).withStyle(ChatFormatting.GOLD);
    }
}

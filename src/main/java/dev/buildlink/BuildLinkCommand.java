package dev.buildlink;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /buildlink}: mostra a conexão, abre o visualizador e copia o comando que configura a IA. Os subcomandos decidem
 * propostas e são chamados pelos botões do chat. Só para o dono do mundo.
 */
final class BuildLinkCommand {
    private BuildLinkCommand() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(BuildLink.MOD_ID)
                .requires(source -> source.getPlayer() != null
                        && source.getServer().isSingleplayerOwner(source.getPlayer().getGameProfile()))
                .executes(BuildLinkCommand::showConnection)
                .then(decision("approve", (proposals, id) -> {
                    Proposal proposal = proposals.approve(id);
                    return Component.translatable("buildlink.proposal.applied", proposal.title())
                            .append(" ").append(action("undo", id, ChatFormatting.YELLOW))
                            .append(" ").append(action("adjust", id, ChatFormatting.AQUA));
                }))
                .then(decision("reject", (proposals, id) ->
                        Component.translatable("buildlink.proposal.rejected", proposals.reject(id).title())))
                .then(decision("adjust", (proposals, id) ->
                        Component.translatable("buildlink.proposal.adjusting", proposals.reopen(id).title())))
                .then(decision("undo", (proposals, id) -> {
                    Proposals.UndoResult result = proposals.undo(id);
                    return result.kept() == 0
                            ? Component.translatable("buildlink.proposal.undone", result.proposal().title())
                            : Component.translatable("buildlink.proposal.undone.kept", result.proposal().title(), result.kept());
                })));
    }

    /** Avisa no chat que há uma proposta esperando decisão. */
    static void announce(MinecraftServer server, Proposal proposal) {
        MutableComponent message = Component.translatable("buildlink.proposal.new",
                proposal.title(), proposal.placed(), proposal.replaced(), proposal.removed());
        if (proposal.containers() > 0) {
            message.append("\n").append(Component.translatable("buildlink.proposal.containers", proposal.containers())
                    .withStyle(ChatFormatting.GOLD));
        }
        message.append("\n").append(action("approve", proposal.id(), ChatFormatting.GREEN))
                .append(" ").append(action("reject", proposal.id(), ChatFormatting.RED));
        server.getPlayerList().getPlayers().stream()
                .filter(player -> server.isSingleplayerOwner(player.getGameProfile()))
                .forEach(player -> player.sendSystemMessage(message));
    }

    private interface Decision {
        Component run(Proposals proposals, int id);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> decision(String name, Decision decision) {
        return Commands.literal(name).then(Commands.argument("id", IntegerArgumentType.integer(1)).executes(context -> {
            CommandSourceStack source = context.getSource();
            var connection = BuildLinkServer.connection();
            if (connection.isEmpty()) {
                source.sendFailure(Component.translatable("buildlink.connection.off"));
                return 0;
            }
            try {
                Component message = decision.run(connection.get().proposals(), IntegerArgumentType.getInteger(context, "id"));
                source.sendSuccess(() -> message, false);
                return Command.SINGLE_SUCCESS;
            } catch (IllegalStateException | IllegalArgumentException e) {
                source.sendFailure(Component.literal(e.getMessage()));
                return 0;
            }
        }));
    }

    private static Component action(String name, int id, ChatFormatting color) {
        return button("buildlink.proposal." + name, color,
                new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/buildlink " + name + " " + id));
    }

    private static MutableComponent button(String key, ChatFormatting color, ClickEvent click) {
        return Component.translatable(key).withStyle(style -> style.withColor(color).withUnderlined(true).withClickEvent(click));
    }

    private static MutableComponent withHint(MutableComponent button, String key) {
        return button.withStyle(style -> style.withHoverEvent(
                new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable(key))));
    }

    private static int showConnection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        BuildLinkServer.connection().ifPresentOrElse(connection -> {
            String url = connection.server().mcpUrl();
            // O token vai só para a área de transferência, para não aparecer em telas gravadas.
            String setup = "claude mcp add --scope user --transport http buildlink " + url
                    + " --header \"Authorization: Bearer " + connection.mcpToken() + "\"";
            Component open = withHint(button("buildlink.viewer.open", ChatFormatting.AQUA,
                    new ClickEvent(ClickEvent.Action.OPEN_URL, connection.server().viewerUrl())), "buildlink.viewer.open.hint");
            Component copy = withHint(button("buildlink.connection.copy", ChatFormatting.AQUA,
                    new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, setup)), "buildlink.connection.copy.hint");
            source.sendSuccess(() -> Component.translatable("buildlink.connection.on", url)
                    .append("\n").append(open).append("\n").append(copy), false);
        }, () -> source.sendFailure(Component.translatable("buildlink.connection.off")));
        return Command.SINGLE_SUCCESS;
    }
}

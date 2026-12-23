package dev.buildlink;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** {@code /buildlink}: mostra a conexão, abre o visualizador e copia o comando que configura a IA. Só para o dono do mundo. */
final class BuildLinkCommand {
    private BuildLinkCommand() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(BuildLink.MOD_ID)
                .requires(source -> source.getPlayer() != null
                        && source.getServer().isSingleplayerOwner(source.getPlayer().getGameProfile()))
                .executes(BuildLinkCommand::showConnection));
    }

    private static int showConnection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        BuildLinkServer.connection().ifPresentOrElse(connection -> {
            String url = connection.server().mcpUrl();
            // O token vai só para a área de transferência, para não aparecer em telas gravadas.
            String setup = "claude mcp add --scope user --transport http buildlink " + url
                    + " --header \"Authorization: Bearer " + connection.token() + "\"";
            Component copy = Component.translatable("buildlink.connection.copy").withStyle(style -> style
                    .withColor(ChatFormatting.AQUA)
                    .withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, setup))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            Component.translatable("buildlink.connection.copy.hint"))));
            String viewer = connection.server().viewerUrl();
            Component open = Component.translatable("buildlink.viewer.open").withStyle(style -> style
                    .withColor(ChatFormatting.AQUA)
                    .withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, viewer))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            Component.translatable("buildlink.viewer.open.hint"))));
            source.sendSuccess(() -> Component.translatable("buildlink.connection.on", url)
                    .append("\n").append(open).append("\n").append(copy), false);
        }, () -> source.sendFailure(Component.translatable("buildlink.connection.off")));
        return Command.SINGLE_SUCCESS;
    }
}

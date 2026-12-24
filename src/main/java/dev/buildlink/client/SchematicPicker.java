package dev.buildlink.client;

import dev.buildlink.BuildLink;
import dev.buildlink.edit.Proposals;
import dev.buildlink.schematic.SchematicReader;
import dev.buildlink.world.SchematicImport;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.fml.loading.FMLPaths;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/** Escolhe um arquivo de construção no computador e o leva à prévia, sem travar o jogo. */
final class SchematicPicker {
    private static final AtomicBoolean OPEN = new AtomicBoolean();

    private SchematicPicker() {}

    static void open() {
        if (!OPEN.compareAndSet(false, true)) {
            return;
        }
        String title = Component.translatable("buildlink.import.title").getString();
        String filter = Component.translatable("buildlink.import.filter").getString();
        // Uma thread própria: a janela fica aberta por tempo indeterminado.
        Thread.ofPlatform().daemon().name("BuildLink-Import").start(() -> {
            try {
                String chosen = choose(title, filter);
                if (chosen != null) {
                    load(Path.of(chosen));
                }
            } finally {
                OPEN.set(false);
            }
        });
    }

    private static String choose(String title, String filter) {
        // A pasta que a Litematica e o Create usam.
        Path folder = FMLPaths.GAMEDIR.get().resolve("schematics");
        String start = (Files.isDirectory(folder) ? folder : FMLPaths.GAMEDIR.get()).toAbsolutePath() + File.separator;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer patterns = stack.mallocPointer(SchematicReader.EXTENSIONS.size());
            SchematicReader.EXTENSIONS.forEach(extension -> patterns.put(stack.UTF8("*." + extension)));
            patterns.flip();
            return TinyFileDialogs.tinyfd_openFileDialog(title, start, patterns, filter, false);
        }
    }

    static void load(Path path) {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        Proposals proposals = Wrench.proposals().orElse(null);
        if (server == null || proposals == null) {
            return;
        }
        Wrench.tell(Component.translatable("buildlink.import.reading", path.getFileName().toString()));
        Util.ioPool().execute(() -> {
            try {
                if (Files.size(path) > SchematicReader.MAX_FILE_BYTES) {
                    fail(Component.translatable("buildlink.import.too_large", SchematicReader.MAX_FILE_BYTES / 1024 / 1024));
                    return;
                }
                SchematicImport.run(server, proposals, path.getFileName().toString(), Files.readAllBytes(path));
                Wrench.tell(Component.empty());
            } catch (IOException e) {
                BuildLink.LOGGER.warn("Não foi possível abrir {}", path, e);
                fail(Component.translatable("buildlink.import.failed"));
            } catch (Exception e) {
                fail(Component.literal(String.valueOf(e.getMessage())));
            }
        });
    }

    /** No chat, porque o aviso acima da barra de itens some logo e fica atrás do menu. */
    private static void fail(MutableComponent message) {
        Minecraft minecraft = Minecraft.getInstance();
        Wrench.tell(Component.empty());
        minecraft.execute(() -> minecraft.gui.getChat().addMessage(message.withStyle(ChatFormatting.RED)));
    }
}

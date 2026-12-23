package dev.buildlink.world;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;

/** Executa leituras na thread do jogo, a única que pode acessar o mundo com segurança. */
final class ServerThread {
    private static final int TIMEOUT_SECONDS = 10;

    private ServerThread() {}

    static <T> T call(MinecraftServer server, Supplier<T> task) throws Exception {
        try {
            return server.submit(task).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new IllegalStateException("O jogo não respondeu em " + TIMEOUT_SECONDS + " segundos", e);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }
}

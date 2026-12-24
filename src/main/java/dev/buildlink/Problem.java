package dev.buildlink;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeoutException;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/**
 * Um erro com motivo para o jogador. Ele o lê no idioma do jogo; a mensagem da exceção, que vai para a IA e para o log,
 * fica sempre em inglês. Os textos são as chaves {@code buildlink.problem.*} dos arquivos de idioma.
 */
public interface Problem {
    /** No idioma do jogo. */
    Component reason();

    /** O pedido não serve. */
    static IllegalArgumentException invalid(String name, Object... details) {
        return new Invalid(name, details);
    }

    /** O pedido serve, mas não agora. */
    static IllegalStateException unavailable(String name, Object... details) {
        return new Unavailable(null, name, details);
    }

    static IllegalStateException unavailable(Throwable cause, String name, Object... details) {
        return new Unavailable(cause, name, details);
    }

    static Component describe(Throwable error) {
        if (error instanceof Problem problem) {
            return problem.reason();
        }
        // O jogo fica parado, por exemplo, enquanto recarrega as texturas.
        return error instanceof TimeoutException ? translate("timeout")
                : Component.literal(Objects.requireNonNullElse(error.getMessage(), error.getClass().getSimpleName()));
    }

    static Component translate(String name, Object... details) {
        String key = "buildlink.problem." + name;
        return Component.translatableWithFallback(key, English.TEXTS.get(key), details);
    }

    static String english(String name, Object... details) {
        return String.format(English.TEXTS.get("buildlink.problem." + name), details);
    }

    final class English {
        private static final Map<String, String> TEXTS = new HashMap<>();

        static {
            try (InputStream file = Problem.class.getResourceAsStream("/assets/buildlink/lang/en_us.json")) {
                Language.loadFromJson(file, TEXTS::put);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private English() {}
    }

    final class Invalid extends IllegalArgumentException implements Problem {
        private final transient Component reason;

        private Invalid(String name, Object... details) {
            super(english(name, details));
            this.reason = translate(name, details);
        }

        @Override
        public Component reason() {
            return reason;
        }
    }

    final class Unavailable extends IllegalStateException implements Problem {
        private final transient Component reason;

        private Unavailable(Throwable cause, String name, Object... details) {
            super(english(name, details), cause);
            this.reason = translate(name, details);
        }

        @Override
        public Component reason() {
            return reason;
        }
    }
}

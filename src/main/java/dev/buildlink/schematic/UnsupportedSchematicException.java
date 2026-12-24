package dev.buildlink.schematic;

import dev.buildlink.Problem;
import net.minecraft.network.chat.Component;

/** O arquivo não pode ser importado, com o motivo para o jogador. Qualquer outro erro significa arquivo corrompido. */
public final class UnsupportedSchematicException extends IllegalArgumentException implements Problem {
    private final transient Component reason;

    /** @param name o texto, como em {@link Problem} */
    UnsupportedSchematicException(String name, Object... details) {
        super(Problem.english(name, details));
        this.reason = Problem.translate(name, details);
    }

    @Override
    public Component reason() {
        return reason;
    }
}

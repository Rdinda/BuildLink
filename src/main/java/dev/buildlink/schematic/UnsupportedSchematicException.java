package dev.buildlink.schematic;

/** O arquivo não pode ser importado. A mensagem é para o jogador; qualquer outro erro significa arquivo corrompido. */
public final class UnsupportedSchematicException extends IllegalArgumentException {
    UnsupportedSchematicException(String message) {
        super(message);
    }
}

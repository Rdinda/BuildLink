package dev.buildlink.edit;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Mudanças que a IA sugeriu ou que vieram de um arquivo, com os ajustes do jogador. É imutável, então a thread de renderização pode lê-la.
 *
 * @param revision muda a cada ajuste
 * @param changes só as posições que mudam de fato
 * @param placed blocos novos onde havia ar
 * @param replaced blocos trocados por outros
 * @param removed blocos que viram ar
 * @param containers blocos com dados, como baús, que serão trocados ou removidos
 */
public record Proposal(int id, int revision, String title, ResourceKey<Level> dimension, Layout layout,
                       Map<BlockPos, BlockState> changes, int placed, int replaced, int removed, int containers) {
    public static final int MAX_TITLE = 60;

    /** Vale para todos os mundos abertos nesta execução, para a página nunca confundir duas prévias. */
    private static final AtomicInteger LAST_REVISION = new AtomicInteger();

    static int nextRevision() {
        return LAST_REVISION.incrementAndGet();
    }

    public enum State {
        PENDING, APPLIED, REJECTED, SUPERSEDED, UNDONE
    }
}

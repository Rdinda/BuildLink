package dev.buildlink.edit;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Mudanças que a IA sugeriu, com os ajustes do jogador. É imutável, então a thread de renderização pode lê-la.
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
    public enum State {
        PENDING, APPLIED, REJECTED, SUPERSEDED, UNDONE
    }
}

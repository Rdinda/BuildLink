package dev.buildlink.schematic;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Uma construção lida de arquivo.
 *
 * @param blocks só blocos de fato, sem ar, para o terreno em volta ficar como está
 * @param ignored quantos blocos ficaram de fora por não existirem neste jogo, por nome
 */
public record Schematic(Map<BlockPos, BlockState> blocks, Map<String, Integer> ignored) {}

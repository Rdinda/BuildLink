package dev.buildlink.world;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Cópia dos blocos de uma caixa do mundo.
 *
 * @param palette estados distintos; o índice 0 é sempre ar
 * @param samples uma posição onde cada estado da paleta aparece
 * @param blocks índices da paleta, com x variando mais rápido, depois z, depois y
 * @param unloadedColumns colunas fora da área carregada, lidas como ar
 */
record Region(BlockPos min, int sizeX, int sizeY, int sizeZ,
              List<BlockState> palette, List<BlockPos> samples, int[] blocks, int unloadedColumns) {

    /** Deve rodar na thread do servidor. Nunca carrega nem gera terreno. */
    static Region read(ServerLevel level, BlockPos from, BlockPos to) {
        int minX = Math.min(from.getX(), to.getX());
        int minZ = Math.min(from.getZ(), to.getZ());
        int minY = Math.max(Math.min(from.getY(), to.getY()), level.getMinBuildHeight());
        int maxY = Math.min(Math.max(from.getY(), to.getY()), level.getMaxBuildHeight() - 1);
        int sizeX = Math.abs(from.getX() - to.getX()) + 1;
        int sizeZ = Math.abs(from.getZ() - to.getZ()) + 1;
        int sizeY = maxY - minY + 1;
        if (sizeY < 1) {
            throw new IllegalArgumentException("A região fica fora dos limites de altura, de "
                    + level.getMinBuildHeight() + " a " + (level.getMaxBuildHeight() - 1));
        }

        List<BlockState> palette = new ArrayList<>(List.of(Blocks.AIR.defaultBlockState()));
        List<BlockPos> samples = new ArrayList<>(List.of(BlockPos.ZERO));
        Reference2IntOpenHashMap<BlockState> indexes = new Reference2IntOpenHashMap<>();
        indexes.defaultReturnValue(-1);
        int[] blocks = new int[sizeX * sizeY * sizeZ];
        int unloaded = 0;

        for (int dz = 0; dz < sizeZ; dz++) {
            for (int dx = 0; dx < sizeX; dx++) {
                int x = minX + dx;
                int z = minZ + dz;
                LevelChunk chunk = level.getChunkSource().getChunkNow(
                        SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
                if (chunk == null) {
                    unloaded++;
                    continue;
                }
                for (int dy = 0; dy < sizeY; dy++) {
                    int y = minY + dy;
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
                    if (section.hasOnlyAir()) {
                        dy += 15 - (y & 15);
                        continue;
                    }
                    BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                    if (state.isAir()) {
                        continue;
                    }
                    int index = indexes.getInt(state);
                    if (index < 0) {
                        index = palette.size();
                        palette.add(state);
                        samples.add(new BlockPos(x, y, z));
                        indexes.put(state, index);
                    }
                    blocks[(dy * sizeZ + dz) * sizeX + dx] = index;
                }
            }
        }
        return new Region(new BlockPos(minX, minY, minZ), sizeX, sizeY, sizeZ, palette, samples, blocks, unloaded);
    }
}

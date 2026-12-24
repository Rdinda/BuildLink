package dev.buildlink.world;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/**
 * Cópia parada de uma parte do mundo, para montar a malha fora da thread do servidor. Tudo é bem iluminado, para a
 * página mostrar também o que está no escuro. Cada malha usa a sua: não aceita duas threads ao mesmo tempo.
 */
public final class SceneLevel implements BlockAndTintGetter {
    private static final int FULL_LIGHT = 15;
    /** Suaviza a divisa entre biomas, como a opção padrão do jogo. */
    private static final int BLEND_RADIUS = 2;

    private final Function<BlockPos, BlockState> blocks;
    private final BiomeManager biomes;
    private final LevelLightEngine light;
    private final int minY;
    private final int height;
    private final Map<ColorResolver, Long2IntOpenHashMap> tints = new IdentityHashMap<>();

    private SceneLevel(Function<BlockPos, BlockState> blocks, BiomeManager biomes, LevelLightEngine light, int minY, int height) {
        this.blocks = blocks;
        this.biomes = biomes;
        this.light = light;
        this.minY = minY;
        this.height = height;
    }

    /**
     * Deve rodar na thread do servidor. Copia os biomas da caixa.
     *
     * @param blocks uma cópia dos blocos, com null fora dela
     */
    static SceneLevel of(ServerLevel level, BlockPos min, BlockPos max, Function<BlockPos, BlockState> blocks) {
        // O jogo sorteia o bioma de cada bloco entre os vizinhos, então a cópia tem uma borda.
        int margin = BLEND_RADIUS + QuartPos.SIZE;
        int minX = QuartPos.fromBlock(min.getX() - margin);
        int minY = QuartPos.fromBlock(min.getY() - margin);
        int minZ = QuartPos.fromBlock(min.getZ() - margin);
        int sizeX = QuartPos.fromBlock(max.getX() + margin) - minX + 1;
        int sizeY = QuartPos.fromBlock(max.getY() + margin) - minY + 1;
        int sizeZ = QuartPos.fromBlock(max.getZ() + margin) - minZ + 1;
        Holder<Biome> unloaded = level.getUncachedNoiseBiome(minX, minY, minZ);
        @SuppressWarnings("unchecked")
        Holder<Biome>[] copy = new Holder[sizeX * sizeY * sizeZ];
        for (int z = 0; z < sizeZ; z++) {
            for (int x = 0; x < sizeX; x++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(
                        SectionPos.blockToSectionCoord(QuartPos.toBlock(minX + x)),
                        SectionPos.blockToSectionCoord(QuartPos.toBlock(minZ + z)));
                for (int y = 0; y < sizeY; y++) {
                    copy[(y * sizeZ + z) * sizeX + x] = chunk == null ? unloaded
                            : chunk.getNoiseBiome(minX + x, minY + y, minZ + z);
                }
            }
        }
        BiomeManager biomes = level.getBiomeManager().withDifferentSource((x, y, z) ->
                copy[(Math.clamp(y - minY, 0, sizeY - 1) * sizeZ + Math.clamp(z - minZ, 0, sizeZ - 1)) * sizeX
                        + Math.clamp(x - minX, 0, sizeX - 1)]);
        return new SceneLevel(blocks, biomes, level.getLightEngine(), level.getMinBuildHeight(), level.getHeight());
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        BlockState state = blocks.apply(pos);
        return state == null ? Blocks.AIR.defaultBlockState() : state;
    }

    /** Se a cópia tem ar aqui. Em uma proposta, é um bloco a remover. */
    public boolean isRemoved(BlockPos pos) {
        BlockState state = blocks.apply(pos);
        return state != null && state.isAir();
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return tints.computeIfAbsent(resolver, key -> new Long2IntOpenHashMap())
                .computeIfAbsent(pos.asLong(), key -> blend(pos, resolver));
    }

    private int blend(BlockPos center, ColorResolver resolver) {
        int red = 0;
        int green = 0;
        int blue = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dz = -BLEND_RADIUS; dz <= BLEND_RADIUS; dz++) {
            for (int dx = -BLEND_RADIUS; dx <= BLEND_RADIUS; dx++) {
                pos.setWithOffset(center, dx, 0, dz);
                int color = resolver.getColor(biomes.getBiome(pos).value(), pos.getX(), pos.getZ());
                red += color >> 16 & 0xFF;
                green += color >> 8 & 0xFF;
                blue += color & 0xFF;
            }
        }
        int count = (2 * BLEND_RADIUS + 1) * (2 * BLEND_RADIUS + 1);
        return red / count << 16 | green / count << 8 | blue / count;
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        if (!shade) {
            return 1;
        }
        return switch (direction) {
            case DOWN -> 0.5f;
            case UP -> 1;
            case NORTH, SOUTH -> 0.8f;
            case WEST, EAST -> 0.6f;
        };
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return light;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return FULL_LIGHT;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int amount) {
        return FULL_LIGHT;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public int getMinBuildHeight() {
        return minY;
    }
}

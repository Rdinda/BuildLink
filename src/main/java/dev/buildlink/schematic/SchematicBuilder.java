package dev.buildlink.schematic;

import com.mojang.serialization.Dynamic;
import dev.buildlink.edit.Layout;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Junta os blocos de um arquivo, já convertidos para esta versão do jogo. */
final class SchematicBuilder {
    /** Marca que o conversor do jogo usa para blocos sem equivalente. */
    private static final String FILTERED = "%%FILTER_ME%%";
    /** Bem maior que qualquer construção, para as contas de posição nunca estourarem. */
    private static final int MAX_COORDINATE = 1_000_000;

    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private final Map<String, Integer> ignored = new LinkedHashMap<>();
    /** Continua contando depois do limite, para o erro dizer o tamanho do arquivo. */
    private int found;

    /** Um item da paleta: o bloco ou, quando ele não existe neste jogo, o nome. */
    record Entry(BlockState state, String missing) {
        boolean isEmpty() {
            return state != null && (state.isAir() || state.is(Blocks.STRUCTURE_VOID));
        }
    }

    /** @param version a versão de dados do jogo que gravou o bloco */
    static Entry entry(CompoundTag tag, int version) {
        String original = tag.getString("Name");
        if (original.equals(FILTERED)) {
            return new Entry(Blocks.AIR.defaultBlockState(), null);
        }
        int current = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        CompoundTag updated = version >= current ? tag : (CompoundTag) DataFixers.getDataFixer()
                .update(References.BLOCK_STATE, new Dynamic<>(NbtOps.INSTANCE, tag), version, current).getValue();
        ResourceLocation name = ResourceLocation.tryParse(updated.getString("Name"));
        // O jogo leria um bloco desconhecido como ar, sem avisar.
        return name == null || !BuiltInRegistries.BLOCK.containsKey(name)
                ? new Entry(null, original)
                : new Entry(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), updated), null);
    }

    void put(int x, int y, int z, Entry entry) {
        if (entry == null) {
            throw new IllegalArgumentException("block outside the palette");
        }
        if (entry.isEmpty()) {
            return;
        }
        if (Math.abs(x) > MAX_COORDINATE || Math.abs(y) > MAX_COORDINATE || Math.abs(z) > MAX_COORDINATE) {
            throw new IllegalArgumentException("position out of bounds");
        }
        if (entry.state() == null) {
            ignore(entry.missing());
        } else if (++found <= Layout.MAX_BLOCKS) {
            blocks.put(new BlockPos(x, y, z), entry.state());
        }
    }

    void ignore(String name) {
        ignored.merge(name, 1, Integer::sum);
    }

    Schematic build() {
        if (found > Layout.MAX_BLOCKS) {
            throw new UnsupportedSchematicException("file_too_many_blocks",
                    String.format("%,d", found), String.format("%,d", Layout.MAX_BLOCKS));
        }
        if (blocks.isEmpty()) {
            throw ignored.isEmpty() ? new UnsupportedSchematicException("file_empty")
                    : new UnsupportedSchematicException("file_missing_mod", ignored.keySet().iterator().next());
        }
        return new Schematic(blocks, ignored);
    }
}

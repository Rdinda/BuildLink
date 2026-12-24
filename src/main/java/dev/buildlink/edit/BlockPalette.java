package dev.buildlink.edit;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/** Guarda cada estado de bloco uma vez só e o resto como números, para o histórico ficar pequeno. */
final class BlockPalette {
    private final Reference2IntOpenHashMap<BlockState> indexes = new Reference2IntOpenHashMap<>();
    private final List<BlockState> states = new ArrayList<>();

    int index(BlockState state) {
        return indexes.computeIfAbsent(state, key -> {
            states.add(state);
            return states.size() - 1;
        });
    }

    BlockState state(int index) {
        return states.get(index);
    }

    ListTag save() {
        ListTag list = new ListTag();
        states.forEach(state -> list.add(NbtUtils.writeBlockState(state)));
        return list;
    }

    static BlockPalette load(ListTag list) {
        BlockPalette palette = new BlockPalette();
        for (int i = 0; i < list.size(); i++) {
            BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), list.getCompound(i));
            // Direto na lista: dois estados que hoje são iguais ainda precisam de índices diferentes.
            palette.states.add(state);
        }
        return palette;
    }

    /** Sem o mod de um bloco, o jogo o leria como ar, e desfazer apagaria o que estava ali. */
    static boolean isKnown(ListTag list) {
        return list.stream().allMatch(entry -> {
            ResourceLocation name = ResourceLocation.tryParse(((CompoundTag) entry).getString("Name"));
            return name != null && BuiltInRegistries.BLOCK.containsKey(name);
        });
    }

    CompoundTag saveBlocks(Map<BlockPos, BlockState> blocks) {
        CompoundTag tag = new CompoundTag();
        tag.putLongArray("positions", blocks.keySet().stream().mapToLong(BlockPos::asLong).toArray());
        tag.putIntArray("states", blocks.values().stream().mapToInt(this::index).toArray());
        return tag;
    }

    /** Na mesma ordem em que foram guardados. */
    Map<BlockPos, BlockState> loadBlocks(CompoundTag tag) {
        long[] positions = tag.getLongArray("positions");
        int[] indexes = tag.getIntArray("states");
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        for (int i = 0; i < positions.length; i++) {
            blocks.put(BlockPos.of(positions[i]), state(indexes[i]));
        }
        return blocks;
    }

    static ListTag list(CompoundTag tag) {
        return tag.getList("palette", Tag.TAG_COMPOUND);
    }
}

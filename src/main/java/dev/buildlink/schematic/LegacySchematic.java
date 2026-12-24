package dev.buildlink.schematic;

import com.mojang.serialization.Dynamic;
import dev.buildlink.schematic.SchematicBuilder.Entry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.BlockStateData;
import net.minecraft.util.datafix.fixes.References;

/**
 * .schematic do MCEdit e do WorldEdit até a 1.12, com blocos por número. O arquivo é cortado em chunks daquela época e
 * passa pelo conversor do próprio jogo, que também junta as metades de portas e plantas e busca a cor de camas e vasos.
 */
final class LegacySchematic {
    private static final int FROM_VERSION = 1343;
    /** Logo depois da troca dos números por nomes. As conversões seguintes mudam a estrutura do chunk. */
    private static final int TO_VERSION = 1452;
    private static final int MAX_HEIGHT = 256;
    /** O que o conversor consulta: vasos, camas, caveiras, blocos musicais e estandartes. */
    private static final List<String> USED_DATA =
            List.of("Item", "Data", "color", "SkullType", "Rot", "note", "powered", "Base");

    private final int width;
    private final int height;
    private final int length;
    private final byte[] blocks;
    private final byte[] data;
    private final byte[] high;
    private final Map<Long, ListTag> contents = new HashMap<>();

    private LegacySchematic(CompoundTag root) {
        width = root.getShort("Width") & 0xFFFF;
        height = root.getShort("Height") & 0xFFFF;
        length = root.getShort("Length") & 0xFFFF;
        SchematicReader.requireVolume(width, height, length);
        if (height > MAX_HEIGHT) {
            throw new UnsupportedSchematicException("A construção passa de " + MAX_HEIGHT + " blocos de altura");
        }
        blocks = root.getByteArray("Blocks");
        data = root.getByteArray("Data");
        high = root.getByteArray("AddBlocks");
        if (blocks.length < width * height * length || data.length < blocks.length) {
            throw new IllegalArgumentException("faltam blocos no arquivo");
        }
        ListTag list = root.getList("TileEntities", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            addContent(list.getCompound(i));
        }
    }

    static void read(CompoundTag root, SchematicBuilder builder) {
        if (root.getString("Materials").equals("Pocket")) {
            throw new UnsupportedSchematicException("Arquivos do Minecraft Bedrock não são aceitos");
        }
        LegacySchematic schematic = new LegacySchematic(root);
        schematic.reportUnknown(root.getCompound("SchematicaMapping"), builder);
        for (int x = 0; x < schematic.width; x += 16) {
            for (int z = 0; z < schematic.length; z += 16) {
                schematic.readChunk(x, z, builder);
            }
        }
    }

    private void addContent(CompoundTag original) {
        CompoundTag kept = new CompoundTag();
        for (String key : USED_DATA) {
            if (original.contains(key)) {
                kept.put(key, original.get(key));
            }
        }
        if (kept.isEmpty()) {
            return;
        }
        int x = original.getInt("x");
        int z = original.getInt("z");
        kept.putString("id", original.getString("id"));
        kept.putInt("x", x);
        kept.putInt("y", original.getInt("y"));
        kept.putInt("z", z);
        contents.computeIfAbsent(chunkKey(x, z), key -> new ListTag()).add(kept);
    }

    private static long chunkKey(int x, int z) {
        return (long) (x >> 4) << 32 | (z >> 4) & 0xFFFFFFFFL;
    }

    private int index(int x, int y, int z) {
        return (y * length + z) * width + x;
    }

    private int id(int index) {
        int half = index >> 1;
        int extra = half >= high.length ? 0 : (index & 1) == 0 ? high[half] & 0xF : high[half] >> 4 & 0xF;
        return extra << 8 | blocks[index] & 0xFF;
    }

    /** O conversor troca números desconhecidos por ar, sem avisar. */
    private void reportUnknown(CompoundTag names, SchematicBuilder builder) {
        Map<Integer, String> unknown = new HashMap<>();
        for (int id = 1; id < 4096; id++) {
            if (BlockStateData.upgradeBlock(id << 4).equals("minecraft:air")) {
                unknown.put(id, "bloco número " + id);
            }
        }
        for (String name : names.getAllKeys()) {
            unknown.computeIfPresent(names.getInt(name), (id, unnamed) -> name);
        }
        for (int i = 0; i < width * height * length; i++) {
            String name = unknown.get(id(i));
            if (name != null) {
                builder.ignore(name);
            }
        }
    }

    private void readChunk(int startX, int startZ, SchematicBuilder builder) {
        ListTag sections = new ListTag();
        for (int startY = 0; startY < height; startY += 16) {
            sections.add(section(startX, startY, startZ));
        }
        CompoundTag level = new CompoundTag();
        level.putInt("xPos", startX >> 4);
        level.putInt("zPos", startZ >> 4);
        level.put("Sections", sections);
        level.put("TileEntities", contents.getOrDefault(chunkKey(startX, startZ), new ListTag()));
        CompoundTag chunk = new CompoundTag();
        chunk.putInt("DataVersion", FROM_VERSION);
        chunk.put("Level", level);

        CompoundTag converted = (CompoundTag) DataFixers.getDataFixer()
                .update(References.CHUNK, new Dynamic<>(NbtOps.INSTANCE, chunk), FROM_VERSION, TO_VERSION).getValue();
        ListTag result = converted.getCompound("Level").getList("Sections", Tag.TAG_COMPOUND);
        if (result.size() != sections.size()) {
            throw new IllegalStateException("O conversor do jogo recusou um trecho do arquivo");
        }
        for (int i = 0; i < result.size(); i++) {
            CompoundTag section = result.getCompound(i);
            int startY = section.getByte("Y") << 4;
            Entry[] palette = SchematicReader.palette(section.getList("Palette", Tag.TAG_COMPOUND), TO_VERSION);
            PackedIndexes indexes = PackedIndexes.forPalette(section.getLongArray("BlockStates"), palette.length, 4);
            for (int cell = 0; cell < 4096; cell++) {
                builder.put(startX + (cell & 15), startY + (cell >> 8), startZ + (cell >> 4 & 15), palette[indexes.get(cell)]);
            }
        }
    }

    private CompoundTag section(int startX, int startY, int startZ) {
        byte[] low = new byte[4096];
        byte[] add = new byte[2048];
        byte[] meta = new byte[2048];
        for (int y = 0; y < Math.min(16, height - startY); y++) {
            for (int z = 0; z < Math.min(16, length - startZ); z++) {
                for (int x = 0; x < Math.min(16, width - startX); x++) {
                    int source = index(startX + x, startY + y, startZ + z);
                    int target = y << 8 | z << 4 | x;
                    int shift = (target & 1) * 4;
                    low[target] = blocks[source];
                    add[target >> 1] |= (byte) (id(source) >> 8 << shift);
                    meta[target >> 1] |= (byte) ((data[source] & 0xF) << shift);
                }
            }
        }
        CompoundTag section = new CompoundTag();
        section.putByte("Y", (byte) (startY >> 4));
        section.putByteArray("Blocks", low);
        section.putByteArray("Add", add);
        section.putByteArray("Data", meta);
        return section;
    }
}

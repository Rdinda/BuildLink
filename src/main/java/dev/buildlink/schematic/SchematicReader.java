package dev.buildlink.schematic;

import dev.buildlink.BuildLink;
import dev.buildlink.schematic.SchematicBuilder.Entry;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/**
 * Lê construções nos formatos usados por outros mods. O formato vem do conteúdo, não da extensão. Só os blocos são
 * lidos: conteúdo de baús, textos de placas e entidades ficam de fora.
 */
public final class SchematicReader {
    public static final int MAX_FILE_BYTES = 32 * 1024 * 1024;
    public static final List<String> EXTENSIONS = List.of("schem", "schematic", "litematic", "nbt");

    /** Um arquivo pequeno pode se expandir até ocupar toda a memória do jogo. */
    private static final long MAX_MEMORY_BYTES = 512L * 1024 * 1024;
    private static final long MAX_CELLS = 1L << 26;
    /** A primeira versão do formato Sponge não diz a do jogo; é da época da 1.13. */
    private static final int VERSION_1_13_2 = 1631;
    private static final int VERSION_1_12_2 = 1343;

    private SchematicReader() {}

    /** Pode demorar; chame fora da thread do jogo. */
    public static Schematic read(byte[] file) {
        try {
            CompoundTag root = decode(file);
            // O formato Sponge 3 tem um nível a mais.
            CompoundTag content = root.contains("Schematic", Tag.TAG_COMPOUND) ? root.getCompound("Schematic") : root;
            SchematicBuilder builder = new SchematicBuilder();
            if (content.contains("Regions", Tag.TAG_COMPOUND)) {
                readLitematica(content, builder);
            } else if (content.contains("Blocks", Tag.TAG_COMPOUND)) {
                readSponge(content, content.getCompound("Blocks"), "Data", builder);
            } else if (content.contains("BlockData", Tag.TAG_BYTE_ARRAY)) {
                readSponge(content, content, "BlockData", builder);
            } else if (content.contains("Blocks", Tag.TAG_BYTE_ARRAY)) {
                LegacySchematic.read(content, builder);
            } else if (content.contains("blocks", Tag.TAG_LIST) && content.contains("size", Tag.TAG_LIST)) {
                readStructure(content, builder);
            } else {
                throw new UnsupportedSchematicException("Formato não reconhecido. Use .schem, .schematic, .litematic ou .nbt");
            }
            return builder.build();
        } catch (UnsupportedSchematicException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            BuildLink.LOGGER.warn("Arquivo de construção ilegível", e);
            throw new UnsupportedSchematicException("O arquivo está corrompido ou não é uma construção");
        }
    }

    private static CompoundTag decode(byte[] file) throws IOException {
        boolean compressed = file.length > 1 && file[0] == (byte) 0x1f && file[1] == (byte) 0x8b;
        NbtAccounter limit = NbtAccounter.create(MAX_MEMORY_BYTES);
        ByteArrayInputStream input = new ByteArrayInputStream(file);
        return compressed ? NbtIo.readCompressed(input, limit) : NbtIo.read(new DataInputStream(input), limit);
    }

    /** Recusa áreas absurdas antes de percorrê-las. */
    static void requireVolume(long x, long y, long z) {
        if (x <= 0 || y <= 0 || z <= 0) {
            throw new IllegalArgumentException("tamanho inválido");
        }
        if (x > MAX_CELLS || y > MAX_CELLS || z > MAX_CELLS || x * y > MAX_CELLS || x * y * z > MAX_CELLS) {
            throw new UnsupportedSchematicException("A área do arquivo é grande demais");
        }
    }

    private static int version(CompoundTag tag, String key, int missing) {
        return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getInt(key) : missing;
    }

    /** .schem, do WorldEdit e do FAWE. */
    private static void readSponge(CompoundTag root, CompoundTag blocks, String dataKey, SchematicBuilder builder) {
        int width = root.getShort("Width") & 0xFFFF;
        int height = root.getShort("Height") & 0xFFFF;
        int length = root.getShort("Length") & 0xFFFF;
        requireVolume(width, height, length);
        int version = version(root, "DataVersion", VERSION_1_13_2);
        CompoundTag names = blocks.getCompound("Palette");
        Map<Integer, Entry> palette = new HashMap<>();
        names.getAllKeys().forEach(name -> palette.put(names.getInt(name), SchematicBuilder.entry(parseState(name), version)));

        byte[] data = blocks.getByteArray(dataKey);
        int next = 0;
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < length; z++) {
                for (int x = 0; x < width; x++) {
                    int index = 0;
                    int shift = 0;
                    byte part;
                    do {
                        part = data[next++];
                        index |= (part & 0x7F) << shift;
                        shift += 7;
                    } while (part < 0);
                    builder.put(x, y, z, palette.get(index));
                }
            }
        }
    }

    /** De {@code minecraft:oak_stairs[facing=east,half=top]} para o formato em que o jogo guarda blocos. */
    private static CompoundTag parseState(String text) {
        CompoundTag tag = new CompoundTag();
        int bracket = text.indexOf('[');
        tag.putString("Name", bracket < 0 ? text : text.substring(0, bracket));
        if (bracket >= 0) {
            CompoundTag properties = new CompoundTag();
            for (String pair : text.substring(bracket + 1, text.lastIndexOf(']')).split(",")) {
                int equals = pair.indexOf('=');
                if (equals > 0) {
                    properties.putString(pair.substring(0, equals).strip(), pair.substring(equals + 1).strip());
                }
            }
            tag.put("Properties", properties);
        }
        return tag;
    }

    /** .litematic, da Litematica. Pode ter várias regiões, e um tamanho negativo cresce para o outro lado. */
    private static void readLitematica(CompoundTag root, SchematicBuilder builder) {
        int version = version(root, "MinecraftDataVersion", VERSION_1_12_2);
        CompoundTag regions = root.getCompound("Regions");
        for (String name : regions.getAllKeys()) {
            CompoundTag region = regions.getCompound(name);
            CompoundTag position = region.getCompound("Position");
            CompoundTag size = region.getCompound("Size");
            int sizeX = Math.abs(size.getInt("x"));
            int sizeY = Math.abs(size.getInt("y"));
            int sizeZ = Math.abs(size.getInt("z"));
            requireVolume(sizeX, sizeY, sizeZ);
            int minX = position.getInt("x") + Math.min(size.getInt("x") + 1, 0);
            int minY = position.getInt("y") + Math.min(size.getInt("y") + 1, 0);
            int minZ = position.getInt("z") + Math.min(size.getInt("z") + 1, 0);

            Entry[] palette = palette(region.getList("BlockStatePalette", Tag.TAG_COMPOUND), version);
            PackedIndexes indexes = PackedIndexes.forPalette(region.getLongArray("BlockStates"), palette.length, 2);
            long index = 0;
            for (int y = 0; y < sizeY; y++) {
                for (int z = 0; z < sizeZ; z++) {
                    for (int x = 0; x < sizeX; x++) {
                        builder.put(minX + x, minY + y, minZ + z, palette[indexes.get(index++)]);
                    }
                }
            }
        }
    }

    /** .nbt, do bloco de estrutura do jogo e do mod Create. */
    private static void readStructure(CompoundTag root, SchematicBuilder builder) {
        int version = version(root, "DataVersion", VERSION_1_12_2);
        // Algumas estruturas do jogo têm variações sorteadas; vale a primeira.
        ListTag names = root.contains("palettes", Tag.TAG_LIST)
                ? root.getList("palettes", Tag.TAG_LIST).getList(0)
                : root.getList("palette", Tag.TAG_COMPOUND);
        Entry[] palette = palette(names, version);
        ListTag blocks = root.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompound(i);
            ListTag position = block.getList("pos", Tag.TAG_INT);
            builder.put(position.getInt(0), position.getInt(1), position.getInt(2), palette[block.getInt("state")]);
        }
    }

    static Entry[] palette(ListTag names, int version) {
        Entry[] palette = new Entry[names.size()];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = SchematicBuilder.entry(names.getCompound(i), version);
        }
        return palette;
    }
}

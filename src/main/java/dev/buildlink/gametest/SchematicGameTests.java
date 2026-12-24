package dev.buildlink.gametest;

import dev.buildlink.BuildLink;
import dev.buildlink.BuildLinkServer;
import dev.buildlink.edit.History;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import dev.buildlink.schematic.Schematic;
import dev.buildlink.schematic.SchematicReader;
import dev.buildlink.world.SchematicImport;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Os arquivos são montados aqui, com tamanhos diferentes em cada eixo para uma troca de eixos aparecer. */
@GameTestHolder(BuildLink.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SchematicGameTests {
    private static final String TEMPLATE = "gametest_empty";
    private static final int CURRENT = 3955;
    /** Largura 2, altura 3 e comprimento 4. */
    private static final int WIDTH = 2;
    private static final int HEIGHT = 3;
    private static final int LENGTH = 4;

    /** O jogo sorteia uma das variações da estrutura; o leitor usa a primeira. */
    private static final StructurePlaceSettings FIRST_VARIATION = new StructurePlaceSettings() {
        @Override
        public StructureTemplate.Palette getRandomPalette(List<StructureTemplate.Palette> palettes, BlockPos pos) {
            return palettes.getFirst();
        }
    };

    private SchematicGameTests() {}

    @GameTest(template = TEMPLATE)
    public static void readsSponge2(GameTestHelper helper) {
        // O índice 200 ocupa dois bytes.
        CompoundTag palette = palette(Map.of("minecraft:air", 0, "minecraft:oak_stairs[facing=east,half=top]", 200, "minecraft:stone", 1));
        CompoundTag root = area(WIDTH, HEIGHT, LENGTH);
        root.putInt("Version", 2);
        root.putInt("DataVersion", CURRENT);
        root.put("Palette", palette);
        root.putByteArray("BlockData", varints(cell -> cell == cell(1, 2, 3) ? 200 : cell == cell(0, 1, 2) ? 1 : 0));
        Schematic schematic = read(root);
        helper.assertValueEqual(describe(schematic), Map.of(
                new BlockPos(1, 2, 3), "Block{minecraft:oak_stairs}[facing=east,half=top,shape=straight,waterlogged=false]",
                new BlockPos(0, 1, 2), "Block{minecraft:stone}"), "blocos");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void readsSponge3AndReportsMissingMods(GameTestHelper helper) {
        CompoundTag blocks = new CompoundTag();
        blocks.put("Palette", palette(Map.of("minecraft:air", 0, "modinexistente:engrenagem[axis=x]", 1, "minecraft:gold_block", 2)));
        blocks.putByteArray("Data", varints(cell -> cell == cell(1, 0, 3) ? 2 : cell < 2 ? 1 : 0));
        CompoundTag content = area(WIDTH, HEIGHT, LENGTH);
        content.putInt("Version", 3);
        content.putInt("DataVersion", CURRENT);
        content.put("Blocks", blocks);
        CompoundTag root = new CompoundTag();
        root.put("Schematic", content);
        Schematic schematic = read(root);
        helper.assertValueEqual(describe(schematic), Map.of(new BlockPos(1, 0, 3), "Block{minecraft:gold_block}"), "blocos");
        helper.assertValueEqual(schematic.ignored(), Map.of("modinexistente:engrenagem", 2), "ausentes");
        helper.succeed();
    }

    /** Sem versão, com nomes que mudaram depois da 1.13. */
    @GameTest(template = TEMPLATE)
    public static void updatesOldNames(GameTestHelper helper) {
        CompoundTag root = area(WIDTH, HEIGHT, LENGTH);
        root.putInt("Version", 1);
        root.put("Palette", palette(Map.of("minecraft:air", 0, "minecraft:sign[rotation=4,waterlogged=false]", 1, "minecraft:grass", 2)));
        root.putByteArray("BlockData", varints(cell -> cell < 3 ? cell : 0));
        helper.assertValueEqual(describe(read(root)), Map.of(
                new BlockPos(1, 0, 0), "Block{minecraft:oak_sign}[rotation=4,waterlogged=false]",
                new BlockPos(0, 0, 1), "Block{minecraft:short_grass}"), "blocos");
        helper.succeed();
    }

    /** Com 17 itens, cada índice ocupa 5 bits e alguns ficam divididos entre dois longs. */
    @GameTest(template = TEMPLATE)
    public static void readsLitematica(GameTestHelper helper) {
        List<Block> blocks = BuiltInRegistries.BLOCK.stream().filter(block -> !block.defaultBlockState().isAir()).limit(16).toList();
        ListTag palette = new ListTag();
        palette.add(named("minecraft:air"));
        blocks.forEach(block -> palette.add(named(BuiltInRegistries.BLOCK.getKey(block).toString())));
        CompoundTag regions = new CompoundTag();
        regions.put("normal", region(new BlockPos(10, 0, 0), new BlockPos(WIDTH, HEIGHT, LENGTH), palette, cell -> cell % 17));
        // Cresce para o lado negativo: ocupa x de -1 a 0, y de -2 a 0 e z de 2 a 5.
        regions.put("invertida", region(new BlockPos(0, 0, 5), new BlockPos(-WIDTH, -HEIGHT, -LENGTH), palette, cell -> cell == 0 ? 16 : 0));
        CompoundTag root = new CompoundTag();
        root.putInt("MinecraftDataVersion", CURRENT);
        root.put("Regions", regions);
        Map<BlockPos, BlockState> result = read(root).blocks();
        for (int y = 0; y < HEIGHT; y++) {
            for (int z = 0; z < LENGTH; z++) {
                for (int x = 0; x < WIDTH; x++) {
                    int index = cell(x, y, z) % 17;
                    BlockState expected = index == 0 ? null : blocks.get(index - 1).defaultBlockState();
                    helper.assertTrue(result.get(new BlockPos(10 + x, y, z)) == expected, "bloco em " + x + " " + y + " " + z);
                }
            }
        }
        helper.assertTrue(result.get(new BlockPos(-1, -2, 2)) == blocks.get(15).defaultBlockState(), "canto da região invertida");
        helper.assertValueEqual(result.size(), WIDTH * HEIGHT * LENGTH - 2 + 1, "total");
        helper.succeed();
    }

    /** Uma estrutura real do jogo, comparada com o que o próprio jogo lê. */
    @GameTest(template = TEMPLATE)
    public static void readsStructuresLikeTheGame(GameTestHelper helper) throws IOException {
        for (String name : List.of("igloo/top", "trial_chambers/chamber/assembly", "shipwreck/with_mast")) {
            byte[] file;
            ResourceLocation path = ResourceLocation.withDefaultNamespace("structure/" + name + ".nbt");
            try (InputStream input = helper.getLevel().getServer().getResourceManager().open(path)) {
                file = input.readAllBytes();
            }
            Schematic schematic = read(file);
            helper.assertValueEqual(schematic.ignored(), Map.of(), "ausentes");
            Map<BlockPos, BlockState> blocks = schematic.blocks();
            var template = helper.getLevel().getStructureManager().getOrCreate(ResourceLocation.withDefaultNamespace(name));
            Map<Block, Long> counts = new HashMap<>();
            blocks.values().forEach(state -> counts.merge(state.getBlock(), 1L, Long::sum));
            helper.assertTrue(blocks.size() > 50, name + " tem poucos blocos");
            counts.forEach((block, count) -> {
                var expected = template.filterBlocks(BlockPos.ZERO, FIRST_VARIATION, block);
                helper.assertValueEqual((long) expected.size(), count, name + ": " + block);
                expected.forEach(info -> helper.assertTrue(blocks.get(info.pos()) == info.state(), name + " em " + info.pos()));
            });
        }
        helper.succeed();
    }

    /** Blocos por número: portas, camas e plantas altas dividem as informações entre as metades e os dados do bloco. */
    @GameTest(template = TEMPLATE)
    public static void readsOldNumericFiles(GameTestHelper helper) {
        int width = 18;
        int length = 3;
        byte[] blocks = new byte[width * HEIGHT * length];
        byte[] data = new byte[blocks.length];
        byte[] high = new byte[blocks.length / 2];
        LegacyWriter writer = (x, y, z, id, meta) -> {
            int index = (y * length + z) * width + x;
            blocks[index] = (byte) id;
            data[index] = (byte) meta;
            high[index >> 1] |= (byte) (id >> 8 << (index & 1) * 4);
        };
        writer.put(17, 0, 1, 64, 1);
        writer.put(17, 1, 1, 64, 9);
        writer.put(0, 0, 0, 26, 8);
        writer.put(1, 0, 0, 175, 5);
        writer.put(1, 1, 0, 175, 8);
        writer.put(2, 2, 2, 53, 4);
        writer.put(3, 0, 2, 35, 14);
        writer.put(4, 0, 2, 300, 0);
        CompoundTag bed = new CompoundTag();
        bed.putString("id", "minecraft:bed");
        bed.putInt("color", 11);
        ListTag contents = new ListTag();
        contents.add(bed);
        CompoundTag names = new CompoundTag();
        names.putShort("modantigo:maquina", (short) 300);
        CompoundTag root = area(width, HEIGHT, length);
        root.putString("Materials", "Alpha");
        root.putByteArray("Blocks", blocks);
        root.putByteArray("Data", data);
        root.putByteArray("AddBlocks", high);
        root.put("TileEntities", contents);
        root.put("SchematicaMapping", names);

        Schematic schematic = read(root);
        helper.assertValueEqual(describe(schematic), Map.of(
                new BlockPos(17, 0, 1), "Block{minecraft:oak_door}[facing=south,half=lower,hinge=right,open=false,powered=false]",
                new BlockPos(17, 1, 1), "Block{minecraft:oak_door}[facing=south,half=upper,hinge=right,open=false,powered=false]",
                new BlockPos(0, 0, 0), "Block{minecraft:blue_bed}[facing=south,occupied=false,part=head]",
                new BlockPos(1, 0, 0), "Block{minecraft:peony}[half=lower]",
                new BlockPos(1, 1, 0), "Block{minecraft:peony}[half=upper]",
                new BlockPos(2, 2, 2), "Block{minecraft:oak_stairs}[facing=east,half=top,shape=straight,waterlogged=false]",
                new BlockPos(3, 0, 2), "Block{minecraft:red_wool}"), "blocos");
        helper.assertValueEqual(schematic.ignored(), Map.of("modantigo:maquina", 1), "ausentes");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void refusesBadFiles(GameTestHelper helper) {
        CompoundTag root = area(WIDTH, HEIGHT, LENGTH);
        root.put("Palette", palette(Map.of("minecraft:stone", 0)));
        root.putByteArray("BlockData", new byte[] {0, 0});
        byte[] tooShort = bytes(root);
        root.putByteArray("BlockData", varints(cell -> 7));
        byte[] outsidePalette = bytes(root);
        root.putByteArray("BlockData", varints(cell -> 0));
        byte[] good = bytes(root);
        CompoundTag huge = area(65535, 65535, 65535);
        huge.put("Palette", palette(Map.of("minecraft:stone", 0)));
        huge.putByteArray("BlockData", new byte[0]);
        CompoundTag empty = new CompoundTag();
        for (byte[] file : List.of(new byte[0], "isto não é uma construção".getBytes(), tooShort, outsidePalette,
                Arrays.copyOf(good, good.length / 2), bytes(huge), bytes(empty))) {
            try {
                SchematicReader.read(file);
                helper.fail("deveria recusar");
            } catch (IllegalArgumentException e) {
                helper.assertTrue(e.getMessage() != null, "sem motivo");
            }
        }
        helper.assertValueEqual(read(good).blocks().size(), WIDTH * HEIGHT * LENGTH, "arquivo bom");
        helper.succeed();
    }

    /** A prévia fica na frente, com a base na altura dos pés, sem mudar o mundo antes da aprovação. */
    @GameTest(template = TEMPLATE)
    public static void previewsInFrontOfThePlayer(GameTestHelper helper) {
        BlockPos feet = helper.absolutePos(new BlockPos(0, 1, 0)).above(60);
        Schematic schematic = new Schematic(Map.of(new BlockPos(500, 70, -900), Blocks.STONE.defaultBlockState(),
                new BlockPos(502, 71, -900), Blocks.STONE.defaultBlockState()), Map.of());
        Proposals proposals = new Proposals(helper.getLevel().getServer(), new History(), proposal -> {});
        Proposal proposal = SchematicImport.propose(proposals, "Teste", helper.getLevel(), schematic, feet, Direction.EAST);
        helper.assertValueEqual(proposal.layout().min(), feet.offset(3, 0, 0), "canto");
        helper.assertTrue(helper.getLevel().getBlockState(feet.offset(3, 0, 0)).isAir(), "ainda é só prévia");
        proposals.approve(proposal.id());
        helper.assertTrue(helper.getLevel().getBlockState(feet.offset(5, 1, 0)).is(Blocks.STONE), "construída");
        proposals.undo(proposal.id());
        helper.assertTrue(helper.getLevel().getBlockState(feet.offset(5, 1, 0)).isAir(), "desfeita");
        helper.succeed();
    }

    /** Só a página, que é do jogador, pode enviar arquivos. */
    // O servidor de testes não espera entre os ciclos, então 400 deles passariam antes da resposta.
    @GameTest(template = TEMPLATE, timeoutTicks = 100_000)
    public static void uploadsNeedTheViewerKey(GameTestHelper helper) {
        var connection = BuildLinkServer.connection().orElseThrow();
        CompletableFuture<Integer> refused = upload(connection.mcpToken());
        CompletableFuture<Integer> read = upload(connection.viewerToken());
        helper.succeedWhen(() -> {
            helper.assertTrue(refused.isDone() && read.isDone(), "sem resposta");
            helper.assertValueEqual(List.of(refused.join(), read.join()), List.of(401, 400), "respostas");
        });
    }

    private static CompletableFuture<Integer> upload(String token) {
        URI uri = URI.create("http://127.0.0.1:" + BuildLinkServer.connection().orElseThrow().server().port()
                + "/api/upload/schematic?name=casa.schem");
        return HttpClient.newHttpClient().sendAsync(HttpRequest.newBuilder(uri).header("Authorization", "Bearer " + token)
                .POST(BodyPublishers.ofString("não é uma construção")).build(), BodyHandlers.discarding())
                .thenApply(HttpResponse::statusCode);
    }

    private interface LegacyWriter {
        void put(int x, int y, int z, int id, int meta);
    }

    private static Map<BlockPos, String> describe(Schematic schematic) {
        Map<BlockPos, String> result = new HashMap<>();
        schematic.blocks().forEach((pos, state) -> result.put(pos, state.toString()));
        return result;
    }

    private static Schematic read(CompoundTag root) {
        return read(bytes(root));
    }

    private static Schematic read(byte[] file) {
        return SchematicReader.read(file);
    }

    private static byte[] bytes(CompoundTag root) {
        try {
            ByteArrayOutputStream file = new ByteArrayOutputStream();
            NbtIo.writeCompressed(root, file);
            return file.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static CompoundTag area(int width, int height, int length) {
        CompoundTag tag = new CompoundTag();
        tag.putShort("Width", (short) width);
        tag.putShort("Height", (short) height);
        tag.putShort("Length", (short) length);
        return tag;
    }

    private static CompoundTag palette(Map<String, Integer> names) {
        CompoundTag tag = new CompoundTag();
        names.forEach(tag::putInt);
        return tag;
    }

    private static CompoundTag named(String name) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Name", name);
        return tag;
    }

    private static int cell(int x, int y, int z) {
        return x + z * WIDTH + y * WIDTH * LENGTH;
    }

    private static byte[] varints(IntUnaryOperator index) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int cell = 0; cell < WIDTH * HEIGHT * LENGTH; cell++) {
            int value = index.applyAsInt(cell);
            while (value > 127) {
                bytes.write(value & 127 | 128);
                value >>>= 7;
            }
            bytes.write(value);
        }
        return bytes.toByteArray();
    }

    private static CompoundTag region(BlockPos position, BlockPos size, ListTag palette, IntUnaryOperator index) {
        // Bit a bit, para não repetir a conta do leitor.
        long[] states = new long[(WIDTH * HEIGHT * LENGTH * 5 + 63) / 64];
        for (int bit = 0; bit < WIDTH * HEIGHT * LENGTH * 5; bit++) {
            if ((index.applyAsInt(bit / 5) >> bit % 5 & 1) == 1) {
                states[bit / 64] |= 1L << bit % 64;
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.put("Position", vector(position));
        tag.put("Size", vector(size));
        tag.put("BlockStatePalette", palette);
        tag.putLongArray("BlockStates", states);
        return tag;
    }

    private static CompoundTag vector(BlockPos pos) {
        CompoundTag tag = new CompoundTag();
        tag.put("x", IntTag.valueOf(pos.getX()));
        tag.put("y", IntTag.valueOf(pos.getY()));
        tag.put("z", IntTag.valueOf(pos.getZ()));
        return tag;
    }
}

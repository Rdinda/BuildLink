package dev.buildlink.gametest;

import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.buildlink.BuildLink;
import dev.buildlink.edit.EditParser;
import dev.buildlink.edit.History;
import dev.buildlink.edit.Layout;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Cada teste usa as próprias propostas e roda inteiro em um tick, sem interferir nos outros. */
@GameTestHolder(BuildLink.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ProposalGameTests {
    private static final String TEMPLATE = "gametest_empty";
    private static final BlockPos A = new BlockPos(0, 1, 0);
    private static final BlockPos B = new BlockPos(1, 1, 0);
    private static final BlockPos C = new BlockPos(2, 1, 0);

    private ProposalGameTests() {}

    @GameTest(template = TEMPLATE)
    public static void changesTheWorldOnlyAfterApproval(GameTestHelper helper) {
        helper.setBlock(B, Blocks.DIRT);
        helper.setBlock(C, Blocks.DIRT);
        Proposals proposals = proposals(helper);
        Proposal proposal = propose(helper, proposals, Map.of(A, Blocks.STONE, B, Blocks.STONE, C, Blocks.AIR));
        helper.assertValueEqual(List.of(proposal.placed(), proposal.replaced(), proposal.removed()), List.of(1, 1, 1), "contagem");
        helper.assertBlockPresent(Blocks.AIR, A);

        proposals.approve(proposal.id());
        helper.assertBlockPresent(Blocks.STONE, A);
        helper.assertBlockPresent(Blocks.STONE, B);
        helper.assertBlockPresent(Blocks.AIR, C);
        helper.assertTrue(proposals.pending().isEmpty(), "não deve sobrar pendência");

        helper.assertValueEqual(proposals.undo(proposal.id()).kept(), 0, "mantidos");
        helper.assertBlockPresent(Blocks.AIR, A);
        helper.assertBlockPresent(Blocks.DIRT, B);
        helper.assertBlockPresent(Blocks.DIRT, C);
        helper.assertValueEqual(proposals.state(proposal.id()).orElseThrow(), Proposal.State.UNDONE, "estado");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void approvesOnlyTheCurrentProposal(GameTestHelper helper) {
        Proposals proposals = proposals(helper);
        Proposal old = propose(helper, proposals, Map.of(A, Blocks.STONE));
        Proposal current = propose(helper, proposals, Map.of(B, Blocks.STONE));
        assertFails(helper, () -> proposals.approve(old.id()));
        helper.assertValueEqual(proposals.state(old.id()).orElseThrow(), Proposal.State.SUPERSEDED, "estado");
        proposals.reject(current.id());
        assertFails(helper, () -> proposals.approve(current.id()));
        helper.assertBlockPresent(Blocks.AIR, A);
        helper.assertBlockPresent(Blocks.AIR, B);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void restoresChestContents(GameTestHelper helper) {
        helper.setBlock(A, Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(A);
        chest.setItem(5, new ItemStack(Items.DIAMOND, 3));
        Proposals proposals = proposals(helper);
        Proposal proposal = propose(helper, proposals, Map.of(A, Blocks.STONE));
        helper.assertValueEqual(proposal.containers(), 1, "aviso de conteúdo");
        proposals.approve(proposal.id());
        helper.assertEntityNotPresent(EntityType.ITEM);
        proposals.undo(proposal.id());
        ChestBlockEntity restored = helper.getBlockEntity(A);
        helper.assertTrue(ItemStack.matches(restored.getItem(5), new ItemStack(Items.DIAMOND, 3)), "faltam os itens");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void turningAChestKeepsItsContents(GameTestHelper helper) {
        helper.setBlock(A, Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(A);
        chest.setItem(5, new ItemStack(Items.DIAMOND, 3));
        Proposals proposals = proposals(helper);
        Proposal proposal = proposals.propose("Teste", helper.getLevel(), Map.of(helper.absolutePos(A),
                Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.EAST)));
        helper.assertValueEqual(proposal.containers(), 0, "aviso de conteúdo");
        proposals.approve(proposal.id());
        chest = helper.getBlockEntity(A);
        helper.assertTrue(chest.getItem(5).is(Items.DIAMOND), "o conteúdo deve continuar no baú");
        // O que o jogador guardou depois também continua.
        chest.setItem(6, new ItemStack(Items.EMERALD));
        proposals.undo(proposal.id());
        chest = helper.getBlockEntity(A);
        helper.assertTrue(chest.getItem(5).is(Items.DIAMOND) && chest.getItem(6).is(Items.EMERALD), "faltam os itens");
        helper.assertBlockProperty(A, ChestBlock.FACING, Direction.NORTH);
        helper.succeed();
    }

    /** Uma canaleta no alto, longe dos outros testes, para a água não os alcançar. */
    @GameTest(template = TEMPLATE, batch = "water", timeoutTicks = 200)
    public static void undoDrainsTheWaterThatSpread(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos source = helper.absolutePos(A).above(60);
        BlockPos stream = source.east();
        for (BlockPos pos : BlockPos.betweenClosed(source.offset(-1, -1, -1), source.offset(2, 0, 1))) {
            if (!pos.equals(source) && !pos.equals(stream)) {
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
        }
        Proposals proposals = proposals(helper);
        Proposal proposal = proposals.propose("Teste", level, Map.of(source, Blocks.WATER.defaultBlockState()));
        proposals.approve(proposal.id());
        helper.runAfterDelay(20, () -> {
            helper.assertFalse(level.getFluidState(stream).isEmpty(), "a água deveria ter escorrido");
            proposals.undo(proposal.id());
            helper.succeedWhen(() -> helper.assertTrue(level.getBlockState(stream).isAir(), "sobrou água"));
        });
    }

    @GameTest(template = TEMPLATE)
    public static void undoKeepsWhatThePlayerChangedLater(GameTestHelper helper) {
        Proposals proposals = proposals(helper);
        Proposal first = propose(helper, proposals, Map.of(A, Blocks.STONE, B, Blocks.STONE));
        proposals.approve(first.id());
        Proposal second = propose(helper, proposals, Map.of(B, Blocks.DIRT));
        proposals.approve(second.id());
        assertFails(helper, () -> proposals.undo(first.id()));
        proposals.undo(second.id());

        helper.setBlock(B, Blocks.GOLD_BLOCK);
        helper.assertValueEqual(proposals.undo(first.id()).kept(), 1, "mantidos");
        helper.assertBlockPresent(Blocks.AIR, A);
        helper.assertBlockPresent(Blocks.GOLD_BLOCK, B);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void connectsFencesAndUndoesTheNeighborToo(GameTestHelper helper) {
        helper.setBlock(A, Blocks.OAK_FENCE);
        BlockState alone = helper.getBlockState(A);
        Proposals proposals = proposals(helper);
        Proposal proposal = propose(helper, proposals, Map.of(B, Blocks.OAK_FENCE, C, Blocks.TORCH));
        proposals.approve(proposal.id());
        helper.assertTrue(helper.getBlockState(A).getValue(FenceBlock.EAST), "a cerca antiga deve se ligar à nova");
        helper.assertTrue(helper.getBlockState(B).getValue(FenceBlock.WEST), "a cerca nova deve se ligar à antiga");
        helper.assertTrue(helper.getBlockState(C).getBlock() instanceof TorchBlock, "conectar não pode remover blocos");
        proposals.undo(proposal.id());
        helper.assertTrue(helper.getBlockState(A) == alone, "a vizinha deve voltar ao que era");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void parsesEveryOperation(GameTestHelper helper) {
        var shell = parse(helper, "[{'op':'fill','from':[2,2,2],'to':[0,0,0],'block':'stone','mode':'shell'}]");
        helper.assertValueEqual(shell.size(), 26, "casca de 3x3x3");
        var walls = parse(helper, "[{'op':'fill','from':[0,0,0],'to':[2,2,2],'block':'stone','mode':'walls'}]");
        helper.assertValueEqual(walls.size(), 24, "paredes de 3x3x3");
        var mixed = parse(helper, "[{'op':'layers','min':{'x':5,'z':7},'legend':{'A':'oak_stairs[facing=east]'},"
                + "'layers':[{'y_from':1,'y_to':2,'rows':['A. ']}]},{'op':'set','block':'glass','positions':[[5,2,7]]}]");
        helper.assertValueEqual(mixed.size(), 4, "o espaço mantém o bloco atual");
        helper.assertTrue(mixed.get(new BlockPos(5, 1, 7)).getValue(net.minecraft.world.level.block.StairBlock.FACING)
                == Direction.EAST, "estado do bloco");
        helper.assertTrue(mixed.get(new BlockPos(5, 2, 7)).is(Blocks.GLASS), "a última operação prevalece");
        helper.assertTrue(mixed.get(new BlockPos(6, 1, 7)).isAir(), "ponto é ar");

        for (String invalid : List.of("[{'op':'nada'}]", "[3]", "[{'op':'fill','from':[0,0],'to':[1,1,1],'block':'stone'}]",
                "[{'op':'set','block':'mod:nao_existe','positions':[[0,0,0]]}]",
                "[{'op':'set','block':'chest{Items:[]}','positions':[[0,0,0]]}]",
                "[{'op':'fill','from':[0,0,0],'to':[99,99,99],'block':'stone'}]",
                "[{'op':'fill','from':[-30000000,0,0],'to':[30000000,300,30000000],'block':'stone','mode':'walls'}]",
                "[{'op':'layers','min':{'x':0,'z':0},'legend':{},'layers':[{'y_from':0,'rows':['A']}]}]")) {
            assertFails(helper, () -> parse(helper, invalid));
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void refusesUselessOrUnreachableProposals(GameTestHelper helper) {
        Proposals proposals = proposals(helper);
        assertFails(helper, () -> propose(helper, proposals, Map.of(A, Blocks.AIR)));
        assertFails(helper, () -> propose(helper, proposals, Map.of(new BlockPos(0, 5000, 0), Blocks.STONE)));
        assertFails(helper, () -> propose(helper, proposals, Map.of(new BlockPos(1_000_000, 1, 0), Blocks.STONE)));
        helper.assertTrue(proposals.pending().isEmpty(), "nada deve ficar pendente");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void adjustsAreReversible(GameTestHelper helper) {
        Layout layout = house();
        helper.assertValueEqual(layout.min(), new BlockPos(10, 70, 20), "canto");
        helper.assertValueEqual(layout.size(), new Vec3i(7, 5, 5), "tamanho");
        helper.assertValueEqual(layout.moved(3, -2, 1).min(), new BlockPos(13, 68, 21), "movida");

        Layout turned = layout.turned(1);
        helper.assertValueEqual(turned.size(), new Vec3i(5, 5, 7), "tamanho girado");
        // A porta estava no lado sul, virada para o norte.
        BlockState door = only(helper, turned, BlockStateProperties.DOUBLE_BLOCK_HALF);
        helper.assertValueEqual(door.getValue(DoorBlock.FACING), Direction.EAST, "a porta gira junto");
        Layout around = layout;
        for (int i = 0; i < 4; i++) {
            around = around.turned(1);
        }
        helper.assertValueEqual(around.blocks(), layout.blocks(), "volta completa");
        helper.assertValueEqual(layout.turned(-1).turned(1).blocks(), layout.blocks(), "ida e volta");
        helper.assertValueEqual(layout.resized(Axis.X, 5).resized(Axis.X, -5).blocks(), layout.blocks(), "tamanho de volta");
        helper.assertValueEqual(turned.resized(Axis.Z, 1).size(), new Vec3i(5, 5, 8), "o eixo é o do mundo, mesmo girada");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void resizingKeepsDoorsWhole(GameTestHelper helper) {
        Layout layout = house();
        for (Axis axis : Axis.values()) {
            for (int amount : new int[] {-1, 1, 4}) {
                Layout resized = layout.resized(axis, amount);
                helper.assertValueEqual(resized.size().get(axis), layout.size().get(axis) + amount, "tamanho em " + axis);
                only(helper, resized, BlockStateProperties.DOUBLE_BLOCK_HALF);
                helper.assertValueEqual(resized.blocks().values().stream().filter(state -> state.is(Blocks.TORCH)).count(),
                        1L, "tochas em " + axis);
                // As paredes continuam fechadas: só a porta fica no lugar de tábuas na segunda fileira.
                int y = resized.min().getY() + 1;
                long row = resized.blocks().keySet().stream().filter(pos -> pos.getY() == y).count();
                Vec3i size = resized.size();
                helper.assertValueEqual(row, 2L * (size.getX() + size.getZ()) - 4 + 1, "parede e tocha em " + axis);
            }
        }
        assertFails(helper, () -> layout.resized(Axis.X, -7));
        assertFails(helper, () -> layout.resized(Axis.Y, 65));
        Layout onlyDoor = Layout.of(Map.of(BlockPos.ZERO, Blocks.OAK_DOOR.defaultBlockState()));
        assertFails(helper, () -> onlyDoor.resized(Axis.X, 1));
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void movesThePreviewAndReopensWhatWasBuilt(GameTestHelper helper) {
        Proposals proposals = proposals(helper);
        Proposal proposal = propose(helper, proposals, Map.of(A, Blocks.STONE));
        Proposal moved = proposals.adjust(proposal.id(), layout -> layout.moved(1, 0, 0));
        helper.assertTrue(moved.id() == proposal.id() && moved.revision() != proposal.revision(), "mesma proposta, revisão nova");
        assertFails(helper, () -> proposals.adjust(proposal.id(), layout -> layout.moved(0, 9999, 0)));
        helper.assertTrue(proposals.pending().orElseThrow() == moved, "um ajuste recusado não muda a prévia");
        proposals.approve(proposal.id());
        helper.assertBlockPresent(Blocks.AIR, A);
        helper.assertBlockPresent(Blocks.STONE, B);

        proposals.reopen(proposal.id());
        helper.assertBlockPresent(Blocks.AIR, B);
        helper.assertTrue(proposals.undoable().isEmpty(), "nada mais a desfazer");
        proposals.adjust(proposal.id(), layout -> layout.moved(1, 0, 0));
        proposals.approve(proposal.id());
        helper.assertBlockPresent(Blocks.STONE, C);
        propose(helper, proposals, Map.of(A, Blocks.STONE));
        assertFails(helper, () -> proposals.reopen(proposal.id()));
        helper.assertBlockPresent(Blocks.STONE, C);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void undoSurvivesReopeningTheWorld(GameTestHelper helper) {
        helper.setBlock(A, Blocks.CHEST);
        helper.<ChestBlockEntity>getBlockEntity(A).setItem(5, new ItemStack(Items.DIAMOND, 3));
        helper.setBlock(C, Blocks.OAK_FENCE);
        BlockState alone = helper.getBlockState(C);
        History history = new History();
        Proposals before = proposals(helper, history);
        Proposal proposal = propose(helper, before, Map.of(A, Blocks.STONE, B, Blocks.OAK_FENCE));
        before.approve(proposal.id());
        helper.assertTrue(history.isDirty(), "o jogo precisa saber que há o que salvar");
        helper.assertTrue(helper.getBlockState(C) != alone, "a cerca vizinha deve se ligar");

        Proposals after = proposals(helper, reload(helper, history, UnaryOperator.identity()));
        helper.assertValueEqual(after.undoable().orElseThrow().title(), "Teste", "título");
        helper.assertValueEqual(after.undo(proposal.id()).kept(), 0, "mantidos");
        ChestBlockEntity chest = helper.getBlockEntity(A);
        helper.assertTrue(ItemStack.matches(chest.getItem(5), new ItemStack(Items.DIAMOND, 3)), "faltam os itens");
        helper.assertBlockPresent(Blocks.AIR, B);
        helper.assertTrue(helper.getBlockState(C) == alone, "a vizinha deve voltar ao que era");
        Proposal next = propose(helper, after, Map.of(B, Blocks.STONE));
        helper.assertTrue(next.id() > proposal.id(), "os números não podem se repetir");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void previewSurvivesReopeningTheWorld(GameTestHelper helper) {
        History history = new History();
        Proposals before = proposals(helper, history);
        BlockPos corner = helper.absolutePos(A);
        Map<BlockPos, BlockState> wall = new LinkedHashMap<>();
        for (int x = 0; x < 3; x++) {
            wall.put(corner.east(x), Blocks.OAK_PLANKS.defaultBlockState());
        }
        Proposal proposal = before.propose("Muro", helper.getLevel(), wall);
        Proposal adjusted = before.adjust(proposal.id(), layout -> layout.resized(Axis.X, -1).turned(1).moved(0, 1, 0));

        History reopened = reload(helper, history, UnaryOperator.identity());
        Proposals after = proposals(helper, reopened);
        Proposal restored = after.pending().orElseThrow();
        helper.assertValueEqual(restored.changes(), adjusted.changes(), "prévia");
        helper.assertTrue(restored.revision() != adjusted.revision(), "a página precisa recarregar a prévia");
        Proposal back = after.adjust(proposal.id(), layout -> layout.moved(0, -1, 0).turned(-1).resized(Axis.X, 1));
        helper.assertValueEqual(back.layout().blocks(), proposal.layout().blocks(), "os ajustes continuam reversíveis");
        after.reject(proposal.id());

        // Recusada, desfeita ou trocada, sempre dá para trazer de volta.
        Proposals last = proposals(helper, reload(helper, reopened, UnaryOperator.identity()));
        helper.assertValueEqual(last.state(proposal.id()).orElseThrow(), Proposal.State.REJECTED, "estado");
        helper.assertValueEqual(last.reopen(proposal.id()).layout().blocks(), proposal.layout().blocks(), "de volta");
        helper.assertTrue(last.history().isEmpty(), "a prévia não aparece também no histórico");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void undoesOutOfOrderOnlyWhenIndependent(GameTestHelper helper) {
        Proposals proposals = proposals(helper);
        Proposal first = propose(helper, proposals, Map.of(A, Blocks.STONE));
        proposals.approve(first.id());
        Proposal second = propose(helper, proposals, Map.of(C, Blocks.STONE));
        proposals.approve(second.id());
        Proposal third = propose(helper, proposals, Map.of(C, Blocks.DIRT));
        proposals.approve(third.id());
        assertFails(helper, () -> proposals.undo(second.id()));
        helper.assertBlockPresent(Blocks.DIRT, C);
        proposals.undo(first.id());
        helper.assertBlockPresent(Blocks.AIR, A);
        helper.assertBlockPresent(Blocks.DIRT, C);
        proposals.undo(third.id());
        proposals.undo(second.id());
        helper.assertBlockPresent(Blocks.AIR, C);
        assertFails(helper, () -> proposals.undo(second.id()));
        helper.succeed();
    }

    /** Desfazer sem o mod apagaria os blocos dele, porque o jogo os leria como ar. */
    @GameTest(template = TEMPLATE)
    public static void missingModDisablesOnlyItsBuilds(GameTestHelper helper) {
        History history = new History();
        Proposals before = proposals(helper, history);
        Proposal known = propose(helper, before, Map.of(A, Blocks.STONE));
        before.approve(known.id());
        Proposal modded = propose(helper, before, Map.of(B, Blocks.SPONGE));
        before.approve(modded.id());
        propose(helper, before, Map.of(C, Blocks.SPONGE));

        Proposals after = proposals(helper, reload(helper, history, text -> text.replace("minecraft:sponge", "removido:bloco")));
        helper.assertTrue(after.pending().isEmpty(), "a prévia sem o mod não pode ser aprovada");
        assertFails(helper, () -> after.undo(modded.id()));
        assertFails(helper, () -> after.reopen(modded.id()));
        helper.assertBlockPresent(Blocks.SPONGE, B);
        helper.assertValueEqual(after.undoable().orElseThrow().id(), known.id(), "a anterior continua disponível");
        after.undo(known.id());

        Proposals damaged = proposals(helper, reload(helper, history, text -> text.replaceFirst("state:\"APPLIED\"", "state:\"?\"")));
        helper.assertValueEqual(damaged.history().size(), 1, "um registro ilegível não leva os outros");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void manyProposalsDoNotPushBuildsOut(GameTestHelper helper) {
        Proposals proposals = proposals(helper);
        Proposal built = propose(helper, proposals, Map.of(A, Blocks.STONE));
        proposals.approve(built.id());
        for (int i = 0; i < 50; i++) {
            propose(helper, proposals, Map.of(B, Blocks.STONE));
        }
        helper.assertValueEqual(proposals.history().size(), 21, "tamanho do histórico");
        proposals.reject(proposals.pending().orElseThrow().id());
        proposals.undo(built.id());
        helper.assertBlockPresent(Blocks.AIR, A);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void craftsTheWrench(GameTestHelper helper) {
        ItemStack none = ItemStack.EMPTY;
        ItemStack iron = new ItemStack(Items.IRON_INGOT);
        ItemStack stick = new ItemStack(Items.STICK);
        CraftingInput grid = CraftingInput.of(3, 3, List.of(iron, none, iron, none, iron, none, none, stick, none));
        var level = helper.getLevel();
        ItemStack result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                .map(recipe -> recipe.value().assemble(grid, level.registryAccess())).orElse(none);
        helper.assertTrue(result.is(BuildLink.WRENCH.get()), "deveria fazer a chave");
        helper.assertTrue(level.getServer().getAdvancements().get(ResourceLocation.fromNamespaceAndPath(
                BuildLink.MOD_ID, "recipes/tools/wrench")) != null, "a receita deve aparecer no livro");
        helper.succeed();
    }

    /** Paredes de 7x5x5 com uma porta no meio do lado sul e uma tocha dentro. */
    private static Layout house() {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(10, 70, 20, 16, 74, 24)) {
            if (pos.getX() == 10 || pos.getX() == 16 || pos.getZ() == 20 || pos.getZ() == 24) {
                blocks.put(pos.immutable(), Blocks.OAK_PLANKS.defaultBlockState());
            }
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        blocks.put(new BlockPos(13, 70, 24), door);
        blocks.put(new BlockPos(13, 71, 24), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        blocks.put(new BlockPos(12, 71, 22), Blocks.TORCH.defaultBlockState());
        return Layout.of(blocks);
    }

    /** Confere que há uma só porta, com as duas metades juntas, e devolve a de baixo. */
    private static BlockState only(GameTestHelper helper, Layout layout, EnumProperty<DoubleBlockHalf> half) {
        var doors = layout.blocks().entrySet().stream().filter(entry -> entry.getValue().hasProperty(half)).toList();
        helper.assertValueEqual(doors.size(), 2, "metades da porta");
        var lower = doors.stream().filter(entry -> entry.getValue().getValue(half) == DoubleBlockHalf.LOWER).findFirst().orElseThrow();
        helper.assertTrue(layout.blocks().get(lower.getKey().above()).hasProperty(half), "as metades devem ficar juntas");
        return lower.getValue();
    }

    /** O maior tamanho permitido, para medir quanto o jogo para. Fica no alto, longe dos outros testes. */
    @GameTest(template = TEMPLATE, batch = "largest")
    public static void appliesTheLargestProposal(GameTestHelper helper) {
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        BlockPos corner = helper.absolutePos(A).above(60);
        for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(31, 255, 31))) {
            changes.put(pos.immutable(), Blocks.STONE_BRICKS.defaultBlockState());
        }
        History history = new History();
        Proposals proposals = proposals(helper, history);
        Proposal proposal = proposals.propose("Maior", helper.getLevel(), changes);
        long adjusting = System.nanoTime();
        proposals.adjust(proposal.id(), layout -> layout.turned(1));
        long start = System.nanoTime();
        proposals.approve(proposal.id());
        long applied = System.nanoTime();
        CompoundTag saved = history.save(new CompoundTag(), helper.getLevel().registryAccess()).copy();
        long encoded = System.nanoTime();
        proposals.undo(proposal.id());
        BuildLink.LOGGER.info("{} blocos: girar {} ms, aplicar {} ms, guardar {} ms e {} KB, desfazer {} ms", changes.size(),
                (start - adjusting) / 1_000_000, (applied - start) / 1_000_000, (encoded - applied) / 1_000_000, saved.sizeInBytes() / 1024,
                (System.nanoTime() - encoded) / 1_000_000);
        helper.assertTrue(helper.getLevel().getBlockState(corner).isAir(), "deve voltar a ser ar");
        helper.succeed();
    }

    private static Proposals proposals(GameTestHelper helper) {
        return proposals(helper, new History());
    }

    private static Proposals proposals(GameTestHelper helper, History history) {
        return new Proposals(helper.getLevel().getServer(), history, proposal -> {});
    }

    /** O mesmo caminho de fechar e reabrir o mundo: vira arquivo e é lido de novo. */
    private static History reload(GameTestHelper helper, History history, UnaryOperator<String> edit) {
        try {
            CompoundTag saved = history.save(new CompoundTag(), helper.getLevel().registryAccess());
            ByteArrayOutputStream file = new ByteArrayOutputStream();
            NbtIo.writeCompressed(TagParser.parseTag(edit.apply(saved.toString())), file);
            CompoundTag read = NbtIo.readCompressed(new ByteArrayInputStream(file.toByteArray()), NbtAccounter.unlimitedHeap());
            return History.FACTORY.deserializer().apply(read, helper.getLevel().registryAccess());
        } catch (IOException | CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Proposal propose(GameTestHelper helper, Proposals proposals, Map<BlockPos, Block> blocks) {
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        blocks.forEach((pos, block) -> changes.put(helper.absolutePos(pos), block.defaultBlockState()));
        return proposals.propose("Teste", helper.getLevel(), changes);
    }

    private static Map<BlockPos, BlockState> parse(GameTestHelper helper, String json) {
        return EditParser.parse(JsonParser.parseString(json.replace('\'', '"')).getAsJsonArray(),
                helper.getLevel().holderLookup(Registries.BLOCK));
    }

    private static void assertFails(GameTestHelper helper, Runnable action) {
        List<RuntimeException> failures = new ArrayList<>();
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException e) {
            failures.add(e);
        }
        helper.assertFalse(failures.isEmpty(), "deveria recusar");
    }
}

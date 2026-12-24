package dev.buildlink.client.mesh;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.buildlink.world.SceneLevel;
import it.unimi.dsi.fastutil.longs.Long2ObjectFunction;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.textures.FluidSpriteCache;
import org.slf4j.Logger;

/**
 * Monta uma área com os modelos e texturas que o jogo está usando, inclusive os de mods e pacotes de recursos. Quem
 * desenha cada bloco é o próprio jogo; aqui as faces são só recolhidas para a página. Só existe no cliente.
 */
public final class SceneMesh {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TIMEOUT_SECONDS = 20;
    /** Desenhar esses blocos para o jogo por um instante. Além disso, eles viram caixas. */
    private static final int MAX_ENTITIES = 2000;
    /** Cerca de 140 MB, para um caso extremo não esgotar a memória do jogo nem a da página. O que passar não aparece. */
    private static final int MAX_VERTICES = 6_000_000;
    /** Formatos mais detalhados que isso viram a caixa que os envolve. */
    private static final int MAX_BOXES = 16;
    /** Um pouco maior que o cubo, para envolver o bloco que ainda está no mundo. */
    private static final AABB REMOVAL_BOX = new AABB(0, 0, 0, 1, 1, 1).inflate(0.01);
    private static final int REMOVAL_COLOR = 0xFF5A4D;

    private final SceneLevel level;
    private final ResourceKey<Level> dimension;
    private final BlockPos origin;
    private final BlockRenderDispatcher renderer = Minecraft.getInstance().getBlockRenderer();
    private final Reference2IntOpenHashMap<Object> tileIndexes = new Reference2IntOpenHashMap<>();
    private final List<Tile> tiles = new ArrayList<>();
    private final Quads opaque = new Quads(this::index);
    private final Quads translucent = new Quads(this::index);
    /** Blocos com desenho próprio, que só podem ser desenhados na thread do jogo. */
    private final List<Special> special = new ArrayList<>();
    /** Blocos cuja falha já está no log. */
    private final Set<BlockState> broken = new HashSet<>();
    private final RandomSource random = RandomSource.create();

    /** O que mostrar se o desenho próprio do bloco for vazio. */
    private enum Fallback {
        /** Já tem um modelo na malha, ou é mesmo invisível. */
        NONE,
        /** Alguns mods esvaziam o modelo e desenham as peças, como engrenagens, direto na placa de vídeo. */
        ORIGINAL_MODEL,
        BOXES
    }

    private record Special(BlockPos pos, BlockState state, Fallback fallback) {}

    private SceneMesh(SceneLevel level, ResourceKey<Level> dimension, BlockPos origin) {
        this.level = level;
        this.dimension = dimension;
        this.origin = origin;
        tileIndexes.defaultReturnValue(-1);
    }

    /** Muda quando o jogo recarrega modelos e texturas, por exemplo ao trocar o pacote de recursos. */
    public static String version() {
        return Integer.toHexString(System.identityHashCode(Minecraft.getInstance().getModelManager().getMissingModel()));
    }

    /**
     * Monta a malha e descreve em {@code header} como lê-la. Não deve rodar na thread do jogo nem na do servidor.
     *
     * @param cells percorre os blocos a mostrar; ar é uma remoção, em vermelho
     * @param inWorld os blocos já estão no mundo, então vale o conteúdo deles, como o texto de uma placa
     */
    public static byte[] build(SceneLevel level, ResourceKey<Level> dimension, BlockPos min, BlockPos max, Cells cells,
                               boolean inWorld, JsonObject header) throws Exception {
        return new SceneMesh(level, dimension, min).build(min, max, cells, inWorld, header);
    }

    /** Percorre blocos. */
    @FunctionalInterface
    public interface Cells {
        void forEach(BiConsumer<BlockPos, BlockState> action);
    }

    private byte[] build(BlockPos min, BlockPos max, Cells cells, boolean inWorld, JsonObject header) throws Exception {
        Long2ObjectFunction<ModelData> data = inWorld ? onRenderThread(() -> modelData(min, max)) : pos -> ModelData.EMPTY;
        ModelBlockRenderer.enableCaching();
        try {
            cells.forEach((pos, state) -> {
                if (!isFull()) {
                    guard(state, () -> add(pos, state, data));
                }
            });
        } finally {
            ModelBlockRenderer.clearCache();
        }
        List<Tile.Pixels> images = onRenderThread(() -> {
            addSpecial(inWorld);
            return tiles.stream().map(SceneMesh::read).toList();
        });
        Atlas atlas = new Atlas(tiles, images);

        JsonArray vertices = new JsonArray();
        vertices.add(opaque.vertices());
        vertices.add(translucent.vertices());
        header.add("vertices", vertices);
        header.addProperty("truncated", isFull());
        header.addProperty("atlasSide", atlas.side());
        header.addProperty("atlasLevels", atlas.levels());
        ByteBuffer out = ByteBuffer.allocate(opaque.bytes() + translucent.bytes() + atlas.bytes())
                .order(ByteOrder.LITTLE_ENDIAN);
        opaque.write(out, atlas);
        translucent.write(out, atlas);
        atlas.write(out);
        return out.array();
    }

    private static Tile.Pixels read(Tile tile) {
        try {
            return tile.read();
        } catch (RuntimeException e) {
            LOGGER.warn("Uma textura não pôde ser lida para a página: {}", tile, e);
            return Tile.Blank.INSTANCE.read();
        }
    }

    private static <T> T onRenderThread(Supplier<T> task) throws Exception {
        return Minecraft.getInstance().submit(task).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private int index(Tile tile) {
        Object key = tile instanceof Tile.Sprite sprite ? sprite.sprite() : tile;
        int index = tileIndexes.getInt(key);
        if (index < 0) {
            index = tiles.size();
            tiles.add(tile);
            tileIndexes.put(key, index);
        }
        return index;
    }

    /** O que os mods guardam para seus modelos, como o disfarce de um bloco. */
    private Long2ObjectFunction<ModelData> modelData(BlockPos min, BlockPos max) {
        ClientLevel world = world();
        return world == null ? pos -> ModelData.EMPTY : world.getModelDataManager().snapshotSectionRegion(
                SectionPos.blockToSectionCoord(min.getX()), SectionPos.blockToSectionCoord(min.getY()),
                SectionPos.blockToSectionCoord(min.getZ()), SectionPos.blockToSectionCoord(max.getX()),
                SectionPos.blockToSectionCoord(max.getY()), SectionPos.blockToSectionCoord(max.getZ()));
    }

    /** O mundo que o jogo está mostrando, se for o da área. */
    private ClientLevel world() {
        ClientLevel world = Minecraft.getInstance().level;
        return world != null && world.dimension().equals(dimension) ? world : null;
    }

    private void add(BlockPos pos, BlockState state, Long2ObjectFunction<ModelData> data) {
        if (state.isAir()) {
            opaque.use(Tile.Blank.INSTANCE);
            moveTo(opaque, pos);
            for (Direction side : Direction.values()) {
                // Uma remoção ao lado de outra não precisa de parede entre elas.
                if (!level.isRemoved(pos.relative(side))) {
                    addFace(REMOVAL_BOX, side, Tile.Blank.INSTANCE, REMOVAL_COLOR);
                }
            }
            return;
        }
        if (isBuried(pos)) {
            return;
        }
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            guard(state, () -> addFluid(pos, state, fluid));
        }
        if (state.getRenderShape() == RenderShape.MODEL) {
            int before = opaque.size() + translucent.size();
            boolean drawn = guard(state, () -> addModel(renderer.getBlockModel(state), pos, state, data.get(pos.asLong())));
            if (!drawn || state.hasBlockEntity()) {
                boolean empty = opaque.size() + translucent.size() == before;
                special.add(new Special(pos.immutable(), state,
                        !drawn ? Fallback.BOXES : empty ? Fallback.ORIGINAL_MODEL : Fallback.NONE));
            }
        } else if (state.hasBlockEntity() || state.getRenderShape() == RenderShape.ENTITYBLOCK_ANIMATED) {
            // Placas e estandartes se dizem invisíveis, mas têm desenho próprio. Se não tiverem, continuam invisíveis.
            special.add(new Special(pos.immutable(), state,
                    state.getRenderShape() == RenderShape.INVISIBLE ? Fallback.NONE : Fallback.BOXES));
        }
    }

    private boolean isFull() {
        return opaque.vertices() + translucent.vertices() >= MAX_VERTICES;
    }

    private boolean isBuried(BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos neighbor = pos.relative(side);
            BlockState state = level.getBlockState(neighbor);
            // Um vizinho que falha conta como aberto, e o bloco aparece.
            boolean[] solid = new boolean[1];
            guard(state, () -> solid[0] = state.isSolidRender(level, neighbor));
            if (!solid[0]) {
                return false;
            }
        }
        return true;
    }

    private void addModel(BakedModel model, BlockPos pos, BlockState state, ModelData data) {
        ModelData full = model.getModelData(level, pos, state, data == null ? ModelData.EMPTY : data);
        long seed = state.getSeed(pos);
        random.setSeed(seed);
        for (RenderType type : model.getRenderTypes(state, random, full)) {
            Quads target = layer(type);
            moveTo(target, pos);
            renderer.getModelRenderer().tesselateBlock(level, model, state, pos, new PoseStack(), target, true, random, seed,
                    OverlayTexture.NO_OVERLAY, full, type);
        }
    }

    /** O modelo que um mod envolveu com o dele. */
    private static BakedModel originalModel(BakedModel model) {
        BakedModel original = model;
        while (original instanceof BakedModelWrapper<?> wrapper) {
            original = ObfuscationReflectionHelper.getPrivateValue(BakedModelWrapper.class, wrapper, "originalModel");
        }
        return original;
    }

    private void addFluid(BlockPos pos, BlockState state, FluidState fluid) {
        Quads target = layer(ItemBlockRenderTypes.getRenderLayer(fluid));
        // O jogo desenha líquidos em relação ao pedaço de 16 blocos do mundo.
        target.offset((pos.getX() & ~15) - origin.getX(), (pos.getY() & ~15) - origin.getY(), (pos.getZ() & ~15) - origin.getZ());
        var sprites = FluidSpriteCache.getFluidSprites(level, pos, fluid);
        target.use(new Tile.Sprite(sprites[0]));
        int first = target.size();
        renderer.renderLiquid(pos, level, target, state, fluid);
        target.match(first, sprites);
    }

    private Quads layer(RenderType type) {
        return type == RenderType.translucent() || type == RenderType.tripwire() ? translucent : opaque;
    }

    private void moveTo(Quads target, BlockPos pos) {
        target.offset(pos.getX() - origin.getX(), pos.getY() - origin.getY(), pos.getZ() - origin.getZ());
    }

    /**
     * Um mod com defeito não deve esconder o resto da área: registra a falha, uma vez por bloco, e tira o que ficou pela
     * metade. A falha pode vir de um vizinho, então o mesmo bloco em outro lugar é tentado de novo.
     *
     * @return se deu certo
     */
    private boolean guard(BlockState state, Runnable draw) {
        int opaqueSize = opaque.size();
        int translucentSize = translucent.size();
        try {
            draw.run();
            return true;
        } catch (RuntimeException | LinkageError e) {
            opaque.truncate(opaqueSize);
            translucent.truncate(translucentSize);
            if (broken.add(state)) {
                LOGGER.warn("O bloco {} falhou ao ser montado para a página", state, e);
            }
            return false;
        }
    }

    private void addSpecial(boolean inWorld) {
        ClientLevel world = world();
        int left = MAX_ENTITIES;
        try (TextureReader textures = new TextureReader()) {
            for (Special block : special) {
                if (isFull()) {
                    break;
                }
                BlockPos pos = block.pos;
                BlockState state = block.state;
                moveTo(opaque, pos);
                int before = opaque.size();
                if (world != null && left > 0) {
                    guard(state, () -> {
                        BlockEntity entity = entity(world, pos, state, inWorld);
                        if (entity != null && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity) != null) {
                            Capture.draw(entity, level, textures, opaque);
                        }
                    });
                    left--;
                }
                if (opaque.size() > before) {
                    continue;
                }
                boolean done = switch (block.fallback) {
                    case NONE -> true;
                    case ORIGINAL_MODEL -> guard(state, () ->
                            addModel(originalModel(renderer.getBlockModel(state)), pos, state, ModelData.EMPTY));
                    case BOXES -> false;
                };
                if (!done) {
                    moveTo(opaque, pos);
                    guard(state, () -> addBoxes(pos, state));
                }
            }
        }
    }

    private static BlockEntity entity(ClientLevel world, BlockPos pos, BlockState state, boolean inWorld) {
        BlockEntity entity = inWorld ? world.getBlockEntity(pos) : null;
        if (entity == null && state.getBlock() instanceof EntityBlock block) {
            entity = block.newBlockEntity(pos, state);
            if (entity != null) {
                entity.setLevel(world);
            }
        }
        return entity;
    }

    /** O formato do bloco com a textura das partículas dele, quando o jogo não diz como desenhá-lo. */
    private void addBoxes(BlockPos pos, BlockState state) {
        Tile tile = new Tile.Sprite(renderer.getBlockModel(state).getParticleIcon(ModelData.EMPTY));
        List<AABB> boxes = state.getShape(level, pos).toAabbs();
        if (boxes.size() > MAX_BOXES) {
            boxes = List.of(state.getShape(level, pos).bounds());
        }
        for (AABB box : boxes) {
            for (Direction side : Direction.values()) {
                addFace(box, side, tile, -1);
            }
        }
    }

    private void addFace(AABB box, Direction side, Tile tile, int color) {
        opaque.use(tile);
        float shade = level.getShade(side, true);
        float x0 = (float) box.minX;
        float y0 = (float) box.minY;
        float z0 = (float) box.minZ;
        float x1 = (float) box.maxX;
        float y1 = (float) box.maxY;
        float z1 = (float) box.maxZ;
        // Cantos em ordem anti-horária, vistos de fora.
        float[][] corners = switch (side) {
            case DOWN -> new float[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};
            case UP -> new float[][] {{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}};
            case NORTH -> new float[][] {{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}};
            case SOUTH -> new float[][] {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
            case WEST -> new float[][] {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
            case EAST -> new float[][] {{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}};
        };
        for (float[] corner : corners) {
            float u = side.getAxis() == Direction.Axis.X ? corner[2] : corner[0];
            float v = side.getAxis() == Direction.Axis.Y ? corner[2] : 1 - corner[1];
            opaque.addVertex(corner[0], corner[1], corner[2])
                    .setColor((int) ((color >> 16 & 0xFF) * shade), (int) ((color >> 8 & 0xFF) * shade), (int) ((color & 0xFF) * shade), 255)
                    .setUv(tile.u0() + (tile.u1() - tile.u0()) * u, tile.v0() + (tile.v1() - tile.v0()) * v);
        }
    }
}

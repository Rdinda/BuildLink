package dev.buildlink.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.buildlink.BuildLink;
import dev.buildlink.BuildLinkServer;
import dev.buildlink.edit.Proposal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Desenha a proposta pendente como blocos fantasmas. Em singleplayer, jogo e mundo dividem a mesma memória. */
@EventBusSubscriber(modid = BuildLink.MOD_ID, value = Dist.CLIENT)
public final class GhostRenderer {
    /** Maior que o cubo, para a marca de remoção envolver o bloco que ainda está no mundo. */
    private static final float REMOVAL_SCALE = 1.01f;

    /** A malha é montada uma vez por proposta. */
    private static Proposal shown;
    private static VertexBuffer mesh;
    private static BlockPos origin = BlockPos.ZERO;

    private GhostRenderer() {}

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        Proposal pending = BuildLinkServer.connection().flatMap(connection -> connection.proposals().pending()).orElse(null);
        if (level == null || pending != null && !pending.dimension().equals(level.dimension())) {
            pending = null;
        }
        if (pending != shown) {
            shown = pending;
            rebuild(level);
        }
        if (mesh == null) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        Matrix4f modelView = new Matrix4f(event.getModelViewMatrix()).translate(
                (float) (origin.getX() - camera.x), (float) (origin.getY() - camera.y), (float) (origin.getZ() - camera.z));
        RenderType type = RenderType.translucent();
        type.setupRenderState();
        // Puxa a prévia para a frente, para não piscar sobre o bloco que ela vai substituir.
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -1);
        mesh.bind();
        // Primeiro só a profundidade: assim aparece apenas a face mais próxima, sem manchas das que estão atrás.
        RenderSystem.colorMask(false, false, false, false);
        mesh.drawWithShader(modelView, event.getProjectionMatrix(), RenderSystem.getShader());
        RenderSystem.colorMask(true, true, true, true);
        mesh.drawWithShader(modelView, event.getProjectionMatrix(), RenderSystem.getShader());
        VertexBuffer.unbind();
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
        type.clearRenderState();
    }

    private static void rebuild(ClientLevel level) {
        if (mesh != null) {
            mesh.close();
            mesh = null;
        }
        if (shown == null) {
            return;
        }
        origin = shown.changes().keySet().iterator().next();
        try (ByteBufferBuilder memory = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE)) {
            BufferBuilder builder = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            GhostLevel ghosts = new GhostLevel(level, shown.changes());
            TranslucentConsumer consumer = new TranslucentConsumer(builder);
            shown.changes().forEach((pos, state) -> addBlock(ghosts, consumer, pos, state));
            MeshData data = builder.build();
            if (data != null) {
                mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
                mesh.bind();
                mesh.upload(data);
                VertexBuffer.unbind();
            }
        }
    }

    private static void addBlock(GhostLevel level, TranslucentConsumer consumer, BlockPos pos, BlockState state) {
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        BlockState look = appearance(state);
        PoseStack pose = new PoseStack();
        BlockPos offset = pos.subtract(origin);
        pose.translate(offset.getX(), offset.getY(), offset.getZ());
        if (state.isAir()) {
            pose.translate(0.5f, 0.5f, 0.5f);
            pose.scale(REMOVAL_SCALE, REMOVAL_SCALE, REMOVAL_SCALE);
            pose.translate(-0.5f, -0.5f, -0.5f);
        }
        dispatcher.getModelRenderer().tesselateBlock(level, dispatcher.getBlockModel(look), look, pos, pose, consumer,
                !state.isAir(), RandomSource.create(), look.getSeed(pos), OverlayTexture.NO_OVERLAY);
    }

    /** Remoções, líquidos e blocos sem modelo comum (baús, camas) viram um cubo de vidro colorido. */
    private static BlockState appearance(BlockState state) {
        if (state.isAir()) {
            return Blocks.RED_STAINED_GLASS.defaultBlockState();
        }
        if (!state.getFluidState().isEmpty() && state.getRenderShape() == RenderShape.INVISIBLE) {
            return Blocks.BLUE_STAINED_GLASS.defaultBlockState();
        }
        return state.getRenderShape() == RenderShape.MODEL ? state : Blocks.WHITE_STAINED_GLASS.defaultBlockState();
    }
}

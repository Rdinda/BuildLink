package dev.buildlink.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.buildlink.BuildLink;
import dev.buildlink.BuildLinkServer;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** A chave na mão: setas que movem a prévia e, com o botão direito, o menu. */
@EventBusSubscriber(modid = BuildLink.MOD_ID, value = Dist.CLIENT)
public final class Wrench {
    private static final int COLOR = 0x58C4DD;
    private static final int HOVER_COLOR = 0xFFD34D;
    private static final int SNEAKING_STEP = 5;
    /** O jogo repete o ataque a cada tick enquanto o botão fica apertado; só o primeiro conta. */
    private static final long HELD_MILLIS = 250;

    private static MoveArrow hovered;
    private static long lastAttack;

    private Wrench() {}

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        hovered = null;
        Minecraft minecraft = Minecraft.getInstance();
        Proposal pending = proposals().flatMap(Proposals::pending).orElse(null);
        if (pending == null || !isHeld() || !pending.dimension().equals(minecraft.level.dimension())) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        List<MoveArrow> arrows = MoveArrow.around(pending.layout(), camera);
        if (minecraft.screen == null) {
            hovered = MoveArrow.pick(arrows, camera, new Vec3(event.getCamera().getLookVector())).orElse(null);
        }

        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (MoveArrow arrow : arrows) {
            arrow.draw(builder, camera, arrow == hovered ? HOVER_COLOR : COLOR);
        }
        MeshData mesh = builder.build();
        if (mesh == null) {
            return;
        }
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
    }

    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isPickBlock() || !isHeld() || proposals().isEmpty()) {
            return;
        }
        // Com a chave na mão, os cliques não quebram nem usam blocos.
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.isAttack()) {
            long now = System.currentTimeMillis();
            boolean held = now - lastAttack < HELD_MILLIS;
            lastAttack = now;
            if (held) {
                return;
            }
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (hovered != null) {
            Direction direction = hovered.direction();
            int step = minecraft.player.isShiftKeyDown() ? SNEAKING_STEP : 1;
            adjust((proposals, id) -> proposals.adjust(id, layout -> layout.moved(
                    direction.getStepX() * step, direction.getStepY() * step, direction.getStepZ() * step)));
        } else if (event.isUseItem()) {
            minecraft.setScreen(new WrenchScreen());
        }
    }

    static Optional<Proposals> proposals() {
        return BuildLinkServer.connection().map(BuildLinkServer.Connection::proposals);
    }

    interface Action {
        void run(Proposals proposals, int id);
    }

    /** Age sobre a prévia que o jogador está vendo. */
    static void adjust(Action action) {
        run(proposals -> proposals.pending().ifPresent(proposal -> action.run(proposals, proposal.id())));
    }

    /** Executa na thread do servidor, que em singleplayer está neste mesmo programa. */
    static void run(Consumer<Proposals> action) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getSingleplayerServer() == null || proposals().isEmpty()) {
            return;
        }
        Proposals proposals = proposals().get();
        minecraft.getSingleplayerServer().submit(() -> action.accept(proposals)).exceptionally(error -> {
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            tell(Component.literal(String.valueOf(cause.getMessage())));
            return null;
        });
    }

    /** Aviso curto acima da barra de itens. */
    static void tell(Component message) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> {
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(message, true);
            }
        });
    }

    private static boolean isHeld() {
        var player = Minecraft.getInstance().player;
        return player != null && player.isHolding(BuildLink.WRENCH.get());
    }
}

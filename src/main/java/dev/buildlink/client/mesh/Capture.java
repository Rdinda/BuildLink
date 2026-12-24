package dev.buildlink.client.mesh;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.buildlink.world.SceneLevel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Recebe o que um bloco com desenho próprio, como baú, cama ou placa, desenharia na tela. */
final class Capture implements MultiBufferSource {
    /** Até onde o desenho pode passar do bloco. Corta efeitos como o raio do sinalizador. */
    private static final float REACH = 2;

    private final Map<RenderType, Vertices> buffers = new LinkedHashMap<>();
    private final TextureReader textures;

    private Capture(TextureReader textures) {
        this.textures = textures;
    }

    /** Desenha em {@code target}, com o canto do bloco na origem dele. */
    static void draw(BlockEntity entity, SceneLevel level, TextureReader textures, Quads target) {
        Capture capture = new Capture(textures);
        Minecraft.getInstance().getBlockEntityRenderDispatcher()
                .renderItem(entity, new PoseStack(), capture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        capture.buffers.forEach((type, vertices) -> {
            boolean known = type.format() == DefaultVertexFormat.NEW_ENTITY || type.format() == DefaultVertexFormat.BLOCK;
            // Textos, brilhos e linhas usam outros formatos.
            if (known && type.mode() == VertexFormat.Mode.QUADS) {
                capture.add(type, vertices.list, level, target);
            }
        });
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return buffers.computeIfAbsent(type, key -> new Vertices());
    }

    private void add(RenderType type, List<Vertex> vertices, SceneLevel level, Quads target) {
        for (int first = 0; first + Quads.VERTICES <= vertices.size(); first += Quads.VERTICES) {
            List<Vertex> quad = vertices.subList(first, first + Quads.VERTICES);
            if (!quad.stream().allMatch(Vertex::isNear)) {
                continue;
            }
            target.use(textures.read(textures.of(type),
                    (float) quad.stream().mapToDouble(vertex -> vertex.u).min().orElseThrow(),
                    (float) quad.stream().mapToDouble(vertex -> vertex.v).min().orElseThrow(),
                    (float) quad.stream().mapToDouble(vertex -> vertex.u).max().orElseThrow(),
                    (float) quad.stream().mapToDouble(vertex -> vertex.v).max().orElseThrow()));
            for (Vertex vertex : quad) {
                // Os blocos comuns já chegam com a sombra na cor.
                float shade = type.format() == DefaultVertexFormat.BLOCK ? 1
                        : level.getShade(vertex.normalX, vertex.normalY, vertex.normalZ, true);
                target.addVertex(vertex.x, vertex.y, vertex.z)
                        .setColor((int) (vertex.red * shade), (int) (vertex.green * shade), (int) (vertex.blue * shade), vertex.alpha)
                        .setUv(vertex.u, vertex.v);
            }
        }
    }

    private static final class Vertex {
        private final float x;
        private final float y;
        private final float z;
        private float u;
        private float v;
        private float normalX;
        private float normalY = 1;
        private float normalZ;
        private int red = 255;
        private int green = 255;
        private int blue = 255;
        private int alpha = 255;

        private Vertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        private boolean isNear() {
            return Math.min(x, Math.min(y, z)) >= -REACH && Math.max(x, Math.max(y, z)) <= 1 + REACH;
        }
    }

    private static final class Vertices implements VertexConsumer {
        private final List<Vertex> list = new ArrayList<>();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            list.add(new Vertex(x, y, z));
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            Vertex vertex = list.getLast();
            vertex.red = red;
            vertex.green = green;
            vertex.blue = blue;
            vertex.alpha = alpha;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            list.getLast().u = u;
            list.getLast().v = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            Vertex vertex = list.getLast();
            vertex.normalX = x;
            vertex.normalY = y;
            vertex.normalZ = z;
            return this;
        }
    }
}

package dev.buildlink.client.mesh;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/**
 * Lê pedaços de texturas da placa de vídeo, o único lugar onde está toda textura que um bloco animado pode usar. Copia
 * só o pedaço porque algumas ocupam centenas de megabytes. Deve ser usado e fechado na thread de desenho.
 */
final class TextureReader implements AutoCloseable {
    private final int framebuffer = GlStateManager.glGenFramebuffers();
    private final Map<RenderType, Texture> textures = new HashMap<>();
    private final Map<Part, Tile> parts = new HashMap<>();

    record Texture(int id, int width, int height) {}

    private record Part(int texture, int x, int y, int width, int height) {}

    private record Copy(float u0, float v0, float u1, float v1, Pixels read) implements Tile {}

    /** A textura que o jogo usaria com este tipo de desenho. */
    Texture of(RenderType type) {
        return textures.computeIfAbsent(type, key -> {
            type.setupRenderState();
            int id = RenderSystem.getShaderTexture(0);
            type.clearRenderState();
            int previous = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
            GlStateManager._bindTexture(id);
            Texture texture = new Texture(id,
                    GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH),
                    GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT));
            GlStateManager._bindTexture(previous);
            return texture;
        });
    }

    /** O pedaço que cobre estas coordenadas, de 0 a 1. */
    Tile read(Texture texture, float u0, float v0, float u1, float v1) {
        // Coordenadas quase inteiras não devem puxar mais um ponto.
        float slack = 0.05f;
        int x = Math.clamp(Mth.floor(u0 * texture.width + slack), 0, texture.width - 1);
        int y = Math.clamp(Mth.floor(v0 * texture.height + slack), 0, texture.height - 1);
        int endX = Math.clamp(Mth.ceil(u1 * texture.width - slack), x + 1, texture.width);
        int endY = Math.clamp(Mth.ceil(v1 * texture.height - slack), y + 1, texture.height);
        return parts.computeIfAbsent(new Part(texture.id, x, y, endX - x, endY - y), part -> new Copy(
                (float) x / texture.width, (float) y / texture.height,
                (float) endX / texture.width, (float) endY / texture.height, copy(part)));
    }

    private Tile.Pixels copy(Part part) {
        int previous = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousBuffer = GlStateManager._getInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        ByteBuffer pixels = BufferUtils.createByteBuffer(part.width * part.height * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        try {
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, part.texture, 0);
            GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, Integer.BYTES);
            GL11.glReadPixels(part.x, part.y, part.width, part.height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, previousBuffer);
        }
        int[] colors = new int[part.width * part.height];
        pixels.asIntBuffer().get(colors);
        return new Tile.Pixels(part.width, part.height, colors);
    }

    @Override
    public void close() {
        GlStateManager._glDeleteFramebuffers(framebuffer);
    }
}

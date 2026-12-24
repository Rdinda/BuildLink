package dev.buildlink.client.mesh;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.nio.ByteBuffer;
import java.util.function.ToIntFunction;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** Guarda as faces que o jogo desenharia, com a textura de cada uma. */
final class Quads implements VertexConsumer {
    static final int VERTICES = 4;

    private final ToIntFunction<Tile> tiles;
    private final FloatArrayList positions = new FloatArrayList();
    private final FloatArrayList uvs = new FloatArrayList();
    /** ABGR. */
    private final IntArrayList colors = new IntArrayList();
    /** Número da textura de cada face. */
    private final IntArrayList faces = new IntArrayList();
    private float offsetX;
    private float offsetY;
    private float offsetZ;
    private int tile;

    /** @param tiles dá um número a cada textura */
    Quads(ToIntFunction<Tile> tiles) {
        this.tiles = tiles;
    }

    /** Soma um deslocamento aos próximos vértices. */
    void offset(float x, float y, float z) {
        offsetX = x;
        offsetY = y;
        offsetZ = z;
    }

    /** Define a textura das próximas faces. */
    void use(Tile next) {
        tile = tiles.applyAsInt(next);
    }

    int size() {
        return faces.size();
    }

    int vertices() {
        return faces.size() * VERTICES;
    }

    /** Descarta as faces a partir desta, para desfazer um bloco que falhou no meio. */
    void truncate(int size) {
        faces.size(size);
        positions.size(size * VERTICES * 3);
        uvs.size(size * VERTICES * 2);
        colors.size(size * VERTICES);
    }

    /** Troca a textura das faces a partir de {@code from} pela que contém o meio de cada uma. */
    void match(int from, TextureAtlasSprite[] sprites) {
        for (int face = from; face < faces.size(); face++) {
            float u = 0;
            float v = 0;
            for (int vertex = face * VERTICES; vertex < (face + 1) * VERTICES; vertex++) {
                u += uvs.getFloat(vertex * 2) / VERTICES;
                v += uvs.getFloat(vertex * 2 + 1) / VERTICES;
            }
            for (TextureAtlasSprite sprite : sprites) {
                if (sprite != null && u >= sprite.getU0() && u <= sprite.getU1() && v >= sprite.getV0() && v <= sprite.getV1()) {
                    faces.set(face, tiles.applyAsInt(new Tile.Sprite(sprite)));
                    break;
                }
            }
        }
    }

    void write(ByteBuffer out, Atlas atlas) {
        positions.forEach(out::putFloat);
        for (int vertex = 0; vertex < vertices(); vertex++) {
            int face = faces.getInt(vertex / VERTICES);
            out.putFloat(atlas.u(face, uvs.getFloat(vertex * 2)));
            out.putFloat(atlas.v(face, uvs.getFloat(vertex * 2 + 1)));
        }
        colors.forEach(out::putInt);
    }

    int bytes() {
        return vertices() * (3 + 2 + 1) * Float.BYTES;
    }

    @Override
    public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float red, float green, float blue,
                            float alpha, int[] light, int overlay, boolean readColor) {
        use(new Tile.Sprite(quad.getSprite()));
        VertexConsumer.super.putBulkData(pose, quad, brightness, red, green, blue, alpha, light, overlay, readColor);
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (colors.size() % VERTICES == 0) {
            faces.add(tile);
        }
        positions.add(x + offsetX);
        positions.add(y + offsetY);
        positions.add(z + offsetZ);
        uvs.add(0);
        uvs.add(0);
        colors.add(-1);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        colors.set(colors.size() - 1, (alpha & 0xFF) << 24 | (blue & 0xFF) << 16 | (green & 0xFF) << 8 | red & 0xFF);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        uvs.set(uvs.size() - 2, u);
        uvs.set(uvs.size() - 1, v);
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
        return this;
    }
}

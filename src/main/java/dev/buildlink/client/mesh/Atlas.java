package dev.buildlink.client.mesh;

import dev.buildlink.Problem;
import java.nio.ByteBuffer;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.util.Mth;

/**
 * Junta em uma imagem só as texturas usadas. O atlas do jogo tem todas as do modpack e não caberia no navegador.
 *
 * <p>Cada textura ocupa um quadrado de lado potência de dois, alinhado ao próprio tamanho. Assim as versões reduzidas,
 * usadas à distância, nunca misturam duas texturas.
 */
final class Atlas {
    /** O menor quadrado. Também limita as reduções: a última deixa um ponto por textura desse tamanho. */
    private static final int MIN_CELL = 16;
    private static final int LEVELS = 5;
    private static final int MAX_SIDE = 4096;
    /** Folga nas bordas, em pontos, para o arredondamento não pegar a textura vizinha. */
    private static final float INSET = 0.01f;

    private final List<Tile> tiles;
    private final int side;
    private final int[] cellX;
    private final int[] cellY;
    private final int[] cells;
    private final int[] colors;

    Atlas(List<Tile> tiles, List<Tile.Pixels> images) {
        this.tiles = tiles;
        this.cells = new int[tiles.size()];
        this.cellX = new int[tiles.size()];
        this.cellY = new int[tiles.size()];
        long area;
        int limit = MAX_SIDE;
        do {
            area = 0;
            for (int i = 0; i < cells.length; i++) {
                Tile.Pixels image = images.get(i);
                cells[i] = Math.clamp(Mth.smallestEncompassingPowerOfTwo(Math.max(image.width(), image.height())), MIN_CELL, limit);
                area += (long) cells[i] * cells[i];
            }
            limit /= 2;
        } while (area > (long) MAX_SIDE * MAX_SIDE && limit >= MIN_CELL);
        if (area > (long) MAX_SIDE * MAX_SIDE) {
            throw Problem.unavailable("too_many_textures");
        }
        this.side = Mth.smallestEncompassingPowerOfTwo(Math.max(MIN_CELL, Mth.ceil(Math.sqrt(area))));
        this.colors = new int[side * side];

        // Dos maiores para os menores, seguindo uma curva em Z: cada quadrado cai alinhado, sem deixar buracos.
        int used = 0;
        for (int i : IntStream.range(0, cells.length).boxed().sorted(Comparator.comparing(i -> -cells[i])).toList()) {
            cellX[i] = evenBits(used);
            cellY[i] = evenBits(used >> 1);
            used += cells[i] * cells[i];
            draw(i, images.get(i));
        }
    }

    private void draw(int index, Tile.Pixels image) {
        int cell = cells[index];
        for (int y = 0; y < cell; y++) {
            for (int x = 0; x < cell; x++) {
                colors[(cellY[index] + y) * side + cellX[index] + x] =
                        image.colors()[y * image.height() / cell * image.width() + x * image.width() / cell];
            }
        }
    }

    private static int evenBits(int value) {
        int result = 0;
        for (int bit = 0; bit < 16; bit++) {
            result |= (value >> bit * 2 & 1) << bit;
        }
        return result;
    }

    float u(int tile, float u) {
        Tile source = tiles.get(tile);
        return place(cellX[tile], cells[tile], (u - source.u0()) / (source.u1() - source.u0()));
    }

    float v(int tile, float v) {
        Tile source = tiles.get(tile);
        return place(cellY[tile], cells[tile], (v - source.v0()) / (source.v1() - source.v0()));
    }

    private float place(int start, int cell, float fraction) {
        return (start + Math.clamp(fraction * cell, INSET, cell - INSET)) / side;
    }

    int side() {
        return side;
    }

    int levels() {
        return LEVELS;
    }

    int bytes() {
        return IntStream.range(0, LEVELS).map(level -> (side >> level) * (side >> level) * Integer.BYTES).sum();
    }

    /** Escreve a imagem inteira e depois cada redução pela metade, em RGBA. */
    void write(ByteBuffer out) {
        int[] level = colors;
        int size = side;
        for (int i = 0; i < LEVELS; i++) {
            for (int color : level) {
                out.putInt(color);
            }
            level = half(level, size);
            size /= 2;
        }
    }

    private static int[] half(int[] source, int size) {
        int[] result = new int[size / 2 * (size / 2)];
        for (int i = 0; i < result.length; i++) {
            int corner = i / (size / 2) * 2 * size + i % (size / 2) * 2;
            result[i] = average(source[corner], source[corner + 1], source[corner + size], source[corner + size + 1]);
        }
        return result;
    }

    /** Pontos transparentes não pesam na cor, para as folhas não escurecerem de longe. */
    private static int average(int... colors) {
        int red = 0;
        int green = 0;
        int blue = 0;
        int alpha = 0;
        for (int color : colors) {
            int weight = color >>> 24;
            alpha += weight;
            blue += (color >> 16 & 0xFF) * weight;
            green += (color >> 8 & 0xFF) * weight;
            red += (color & 0xFF) * weight;
        }
        return alpha == 0 ? 0 : alpha / colors.length << 24 | blue / alpha << 16 | green / alpha << 8 | red / alpha;
    }
}

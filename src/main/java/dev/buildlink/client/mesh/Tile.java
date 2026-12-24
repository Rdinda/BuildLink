package dev.buildlink.client.mesh;

import java.util.Arrays;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** Um pedaço de textura usado pela malha e onde ele fica na textura de origem, de 0 a 1. */
interface Tile {
    float u0();

    float v0();

    float u1();

    float v1();

    /** Deve rodar na thread de desenho. */
    Pixels read();

    /** Pontos de cima para baixo, em ABGR, o formato do jogo. */
    record Pixels(int width, int height, int[] colors) {}

    /** Uma textura de bloco. Das animadas, só o primeiro quadro. */
    record Sprite(TextureAtlasSprite sprite) implements Tile {
        @Override
        public float u0() {
            return sprite.getU0();
        }

        @Override
        public float v0() {
            return sprite.getV0();
        }

        @Override
        public float u1() {
            return sprite.getU1();
        }

        @Override
        public float v1() {
            return sprite.getV1();
        }

        @Override
        public Pixels read() {
            SpriteContents contents = sprite.contents();
            int frame = contents.getUniqueFrames().findFirst().orElse(0);
            int[] colors = new int[contents.width() * contents.height()];
            for (int i = 0; i < colors.length; i++) {
                colors[i] = sprite.getPixelRGBA(frame, i % contents.width(), i / contents.width());
            }
            return new Pixels(contents.width(), contents.height(), colors);
        }
    }

    /** Branco liso, para faces que só têm cor. */
    enum Blank implements Tile {
        INSTANCE;

        @Override
        public float u0() {
            return 0;
        }

        @Override
        public float v0() {
            return 0;
        }

        @Override
        public float u1() {
            return 1;
        }

        @Override
        public float v1() {
            return 1;
        }

        @Override
        public Pixels read() {
            int[] colors = new int[1];
            Arrays.fill(colors, -1);
            return new Pixels(1, 1, colors);
        }
    }
}

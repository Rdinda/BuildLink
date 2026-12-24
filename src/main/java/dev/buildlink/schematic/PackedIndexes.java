package dev.buildlink.schematic;

/**
 * Índices de paleta colados uns nos outros, em que um valor pode começar em um long e terminar no seguinte. É o formato
 * da Litematica e dos mundos anteriores à 1.16; o jogo atual não junta os valores assim.
 */
record PackedIndexes(long[] data, int bits) {
    static PackedIndexes forPalette(long[] data, int paletteSize, int minBits) {
        return new PackedIndexes(data, Math.max(minBits, Integer.SIZE - Integer.numberOfLeadingZeros(paletteSize - 1)));
    }

    int get(long index) {
        long start = index * bits;
        int word = (int) (start >> 6);
        int offset = (int) (start & 63);
        long value = data[word] >>> offset;
        if (offset + bits > 64) {
            value |= data[word + 1] << (64 - offset);
        }
        return (int) (value & (1L << bits) - 1);
    }
}

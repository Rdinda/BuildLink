package dev.buildlink.edit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * A construção proposta e os ajustes do jogador. É imutável e sempre recalculada a partir do original, então diminuir e
 * aumentar de novo, ou dar uma volta completa, devolve exatamente a proposta inicial.
 */
public final class Layout {
    /** Vale para arquivos importados e para o que o jogador aumenta. O limite da IA é menor, em {@link EditParser}. */
    public static final int MAX_BLOCKS = 262_144;
    private static final int MAX_GROWTH = 64;
    /** Peso que impede repetir ou cortar portas, camas, baús e outros blocos que só funcionam inteiros. */
    private static final int WHOLE = 1_000_000;

    private record Piece(Map<BlockPos, BlockState> blocks, Vec3i size) {}

    /** Posições a partir de zero. */
    private final Piece original;
    /** Quanto cada eixo do original cresceu, antes de girar. */
    private final Vec3i growth;
    /** Quartos de volta no sentido horário, vistos de cima. */
    private final int turns;
    /** O dobro do centro em x e z, para o centro não andar com tamanhos pares; em y, a base. */
    private final Vec3i pivot;

    private final Map<BlockPos, BlockState> blocks;
    private final BlockPos min;
    private final Vec3i size;

    public static Layout of(Map<BlockPos, BlockState> requested) {
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (BlockPos pos : requested.keySet()) {
            for (Axis axis : Axis.values()) {
                low[axis.ordinal()] = Math.min(low[axis.ordinal()], pos.get(axis));
                high[axis.ordinal()] = Math.max(high[axis.ordinal()], pos.get(axis));
            }
        }
        Map<BlockPos, BlockState> local = new LinkedHashMap<>();
        requested.forEach((pos, state) -> local.put(pos.offset(-low[0], -low[1], -low[2]), state));
        return new Layout(new Piece(local, new Vec3i(high[0] - low[0] + 1, high[1] - low[1] + 1, high[2] - low[2] + 1)),
                Vec3i.ZERO, 0, new Vec3i(low[0] + high[0], low[1], low[2] + high[2]));
    }

    private Layout(Piece original, Vec3i growth, int turns, Vec3i pivot) {
        this.original = original;
        this.growth = growth;
        this.turns = turns;
        this.pivot = pivot;

        Piece piece = original;
        for (Axis axis : Axis.values()) {
            piece = stretch(piece, axis, growth.get(axis));
        }
        Vec3i flat = piece.size();
        size = turns % 2 == 0 ? flat : new Vec3i(flat.getZ(), flat.getY(), flat.getX());
        min = new BlockPos(Math.floorDiv(pivot.getX() - size.getX() + 1, 2), pivot.getY(),
                Math.floorDiv(pivot.getZ() - size.getZ() + 1, 2));

        Rotation rotation = Rotation.values()[turns];
        Map<BlockPos, BlockState> result = new LinkedHashMap<>();
        piece.blocks().forEach((pos, state) -> {
            BlockPos turned = switch (rotation) {
                case NONE -> pos;
                case CLOCKWISE_90 -> new BlockPos(flat.getZ() - 1 - pos.getZ(), pos.getY(), pos.getX());
                case CLOCKWISE_180 -> new BlockPos(flat.getX() - 1 - pos.getX(), pos.getY(), flat.getZ() - 1 - pos.getZ());
                case COUNTERCLOCKWISE_90 -> new BlockPos(pos.getZ(), pos.getY(), flat.getX() - 1 - pos.getX());
            };
            result.put(turned.offset(min), state.rotate(rotation));
        });
        blocks = Collections.unmodifiableMap(result);
    }

    /** Guarda o original e os ajustes, não o resultado, para eles continuarem reversíveis. */
    CompoundTag save(BlockPalette palette) {
        CompoundTag tag = palette.saveBlocks(original.blocks());
        tag.putIntArray("size", numbers(original.size()));
        tag.putIntArray("growth", numbers(growth));
        tag.putInt("turns", turns);
        tag.putIntArray("pivot", numbers(pivot));
        return tag;
    }

    static Layout load(CompoundTag tag, BlockPalette palette) {
        return new Layout(new Piece(palette.loadBlocks(tag), vector(tag.getIntArray("size"))),
                vector(tag.getIntArray("growth")), tag.getInt("turns"), vector(tag.getIntArray("pivot")));
    }

    static int[] numbers(Vec3i vector) {
        return new int[] {vector.getX(), vector.getY(), vector.getZ()};
    }

    static Vec3i vector(int[] numbers) {
        return new Vec3i(numbers[0], numbers[1], numbers[2]);
    }

    public Map<BlockPos, BlockState> blocks() {
        return blocks;
    }

    public BlockPos min() {
        return min;
    }

    public Vec3i size() {
        return size;
    }

    public Layout moved(int x, int y, int z) {
        return new Layout(original, growth, turns, pivot.offset(x * 2, y, z * 2));
    }

    /** Positivo gira no sentido horário, visto de cima. */
    public Layout turned(int quarters) {
        return new Layout(original, growth, Math.floorMod(turns + quarters, 4), pivot);
    }

    /** Aumenta ou diminui no eixo do mundo, em blocos. */
    public Layout resized(Axis axis, int amount) {
        Axis local = axis == Axis.Y || turns % 2 == 0 ? axis : axis == Axis.X ? Axis.Z : Axis.X;
        Vec3i next = growth.relative(local, amount);
        if (original.size().get(local) + next.get(local) < 1) {
            throw new IllegalArgumentException("Não dá para diminuir mais");
        }
        if (next.get(local) > MAX_GROWTH) {
            throw new IllegalArgumentException("Não dá para aumentar mais");
        }
        return new Layout(original, next, turns, pivot);
    }

    /** Repete ou tira, uma a uma, as fatias mais parecidas com a vizinha, como um trecho liso de parede. */
    private static Piece stretch(Piece piece, Axis axis, int amount) {
        if (amount == 0) {
            return piece;
        }
        List<Map<BlockPos, BlockState>> slices = new ArrayList<>();
        for (int i = 0; i < piece.size().get(axis); i++) {
            slices.add(new LinkedHashMap<>());
        }
        piece.blocks().forEach((pos, state) -> slices.get(pos.get(axis)).put(pos.relative(axis, -pos.get(axis)), state));

        for (int step = 0; step < Math.abs(amount); step++) {
            int index = plainest(slices);
            if (amount < 0) {
                slices.remove(index);
                continue;
            }
            Map<BlockPos, BlockState> copy = new LinkedHashMap<>(slices.get(index));
            copy.values().removeIf(Layout::isAttachment);
            slices.add(index + 1, copy);
        }

        Map<BlockPos, BlockState> result = new LinkedHashMap<>();
        for (int i = 0; i < slices.size(); i++) {
            int offset = i;
            slices.get(i).forEach((pos, state) -> result.put(pos.relative(axis, offset), state));
        }
        if (result.size() > MAX_BLOCKS) {
            throw new IllegalArgumentException("Passaria do limite de " + MAX_BLOCKS + " blocos");
        }
        return new Piece(result, piece.size().relative(axis, amount));
    }

    private static int plainest(List<Map<BlockPos, BlockState>> slices) {
        int last = slices.size() - 1;
        // As pontas são as paredes: só servem quando não há meio.
        int from = last >= 2 ? 1 : 0;
        int to = last >= 2 ? last - 1 : last;
        int[] differences = new int[slices.size() + 1];
        for (int i = 1; i <= last; i++) {
            differences[i] = differences(slices.get(i - 1), slices.get(i));
        }
        int best = -1;
        long bestCost = WHOLE;
        for (int i = from; i <= to; i++) {
            int before = i == 0 ? Integer.MAX_VALUE : differences[i];
            int after = i == last ? Integer.MAX_VALUE : differences[i + 1];
            // Uma fatia só não tem vizinha com que comparar.
            long cost = last == 0 ? 0 : Math.min(before, after);
            // Entre fatias iguais, melhor a que não tem tocha nem flor.
            cost += slices.get(i).values().stream().filter(Layout::isAttachment).count();
            if (slices.get(i).values().stream().anyMatch(Layout::isWhole)) {
                cost += WHOLE;
            }
            boolean closerToCenter = best >= 0 && Math.abs(2 * i - last) < Math.abs(2 * best - last);
            if (cost < bestCost || cost == bestCost && closerToCenter) {
                best = i;
                bestCost = cost;
            }
        }
        if (best < 0) {
            throw new IllegalArgumentException("Não há um trecho liso para mudar o tamanho nesta direção");
        }
        return best;
    }

    private static int differences(Map<BlockPos, BlockState> first, Map<BlockPos, BlockState> second) {
        int shared = 0;
        int equal = 0;
        for (var entry : first.entrySet()) {
            BlockState other = second.get(entry.getKey());
            if (other != null) {
                shared++;
                if (other == entry.getValue()) {
                    equal++;
                }
            }
        }
        return first.size() + second.size() - shared - equal;
    }

    private static boolean isWhole(BlockState state) {
        return state.hasBlockEntity() || state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                || state.hasProperty(BlockStateProperties.BED_PART);
    }

    /** Tochas, flores e botões não se repetem junto com a parede. */
    private static boolean isAttachment(BlockState state) {
        return !state.isAir() && state.getFluidState().isEmpty()
                && state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }
}

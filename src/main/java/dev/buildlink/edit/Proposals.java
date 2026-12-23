package dev.buildlink.edit;

import dev.buildlink.BuildLink;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Ciclo de vida das propostas do mundo aberto. Só {@link #pending()} e {@link #undoable()} podem ser
 * chamados fora da thread do servidor.
 */
public final class Proposals {
    private static final int MAX_UNDO = 20;
    /** Sem reações em cadeia nos vizinhos: a construção entra exatamente como foi proposta. */
    private static final int PLACE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private final MinecraftServer server;
    private final Consumer<Proposal> onProposed;
    private final Map<Integer, Proposal.State> states = new HashMap<>();
    private final Deque<Applied> applied = new ArrayDeque<>();
    private volatile Proposal pending;
    private volatile Proposal undoable;
    private int lastId;
    private int lastRevision;

    /** O que havia em cada posição antes e o que a aplicação deixou nela. */
    private record Applied(Proposal proposal, Map<BlockPos, Change> changes) {}

    private record Change(BlockState before, CompoundTag data, BlockState after) {}

    public record UndoResult(Proposal proposal, int restored, int kept) {}

    public Proposals(MinecraftServer server, Consumer<Proposal> onProposed) {
        this.server = server;
        this.onProposed = onProposed;
    }

    public Optional<Proposal> pending() {
        return Optional.ofNullable(pending);
    }

    /** A última aplicada, a única que pode ser desfeita agora. */
    public Optional<Proposal> undoable() {
        return Optional.ofNullable(undoable);
    }

    public Optional<Proposal.State> state(int id) {
        return Optional.ofNullable(states.get(id));
    }

    public Proposal propose(String title, ServerLevel level, Map<BlockPos, BlockState> requested) {
        if (requested.isEmpty()) {
            throw new IllegalArgumentException("A proposta não tem blocos");
        }
        Proposal proposal = prepare(lastId + 1, title, level, Layout.of(requested));
        lastId = proposal.id();
        if (pending != null) {
            states.put(pending.id(), Proposal.State.SUPERSEDED);
        }
        states.put(proposal.id(), Proposal.State.PENDING);
        pending = proposal;
        onProposed.accept(proposal);
        return proposal;
    }

    /** Move, gira ou redimensiona a prévia. Se o resultado não couber no mundo, ela fica como estava. */
    public Proposal adjust(int id, UnaryOperator<Layout> change) {
        Proposal current = requirePending(id);
        Proposal adjusted = prepare(id, current.title(), level(current), change.apply(current.layout()));
        pending = adjusted;
        return adjusted;
    }

    /** Desfaz a última aplicada e a devolve à prévia, para ser ajustada. */
    public Proposal reopen(int id) {
        if (pending != null) {
            throw new IllegalStateException("Aprove ou recuse a prévia atual primeiro");
        }
        Proposal previous = undo(id).proposal();
        Proposal reopened = prepare(id, previous.title(), level(previous), previous.layout());
        states.put(id, Proposal.State.PENDING);
        pending = reopened;
        return reopened;
    }

    /** Compara a construção com o mundo. */
    private Proposal prepare(int id, String title, ServerLevel level, Layout layout) {
        Map<BlockPos, BlockState> requested = layout.blocks();
        for (BlockPos pos : requested.keySet()) {
            if (level.isOutsideBuildHeight(pos)) {
                throw new IllegalArgumentException("A posição " + pos.toShortString() + " fica fora dos limites de altura, de "
                        + level.getMinBuildHeight() + " a " + (level.getMaxBuildHeight() - 1));
            }
        }
        requireLoaded(level, requested.keySet());

        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        int placed = 0;
        int replaced = 0;
        int removed = 0;
        int containers = 0;
        for (var entry : requested.entrySet()) {
            BlockState before = level.getBlockState(entry.getKey());
            BlockState after = entry.getValue();
            if (before == after || before.isAir() && after.isAir()) {
                continue;
            }
            changes.put(entry.getKey(), after);
            if (before.isAir()) {
                placed++;
            } else if (after.isAir()) {
                removed++;
            } else {
                replaced++;
            }
            if (before.hasBlockEntity() && before.getBlock() != after.getBlock()) {
                containers++;
            }
        }
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("A proposta não muda nada: o mundo já está assim");
        }

        return new Proposal(id, ++lastRevision, title, level.dimension(), layout, Collections.unmodifiableMap(changes),
                placed, replaced, removed, containers);
    }

    public Proposal reject(int id) {
        Proposal proposal = requirePending(id);
        pending = null;
        states.put(id, Proposal.State.REJECTED);
        return proposal;
    }

    /** Aplica tudo ou nada. */
    public Proposal approve(int id) {
        Proposal proposal = requirePending(id);
        ServerLevel level = level(proposal);
        requireLoaded(level, proposal.changes().keySet());

        Map<BlockPos, Change> changes = new LinkedHashMap<>();
        try {
            proposal.changes().forEach((pos, state) -> place(level, pos, state, changes));
            connectShapes(level, proposal.changes().keySet(), changes);
        } catch (RuntimeException e) {
            BuildLink.LOGGER.error("Falha ao aplicar a proposta {}; restaurando o mundo", id, e);
            restore(level, changes, false);
            throw new IllegalStateException("O jogo recusou um dos blocos e nada foi alterado: " + e.getMessage(), e);
        }

        pending = null;
        states.put(id, Proposal.State.APPLIED);
        applied.push(new Applied(proposal, changes));
        undoable = proposal;
        if (applied.size() > MAX_UNDO) {
            applied.removeLast();
        }
        return proposal;
    }

    public UndoResult undo(int id) {
        Applied last = applied.peek();
        if (last == null || last.proposal().id() != id) {
            throw new IllegalStateException("Só a última construção aplicada pode ser desfeita");
        }
        ServerLevel level = level(last.proposal());
        requireLoaded(level, last.changes().keySet());
        int kept = restore(level, last.changes(), true);
        wakeFluids(level, last.changes().keySet());
        applied.pop();
        undoable = applied.isEmpty() ? null : applied.peek().proposal();
        states.put(id, Proposal.State.UNDONE);
        return new UndoResult(last.proposal(), last.changes().size() - kept, kept);
    }

    private static void place(ServerLevel level, BlockPos pos, BlockState state, Map<BlockPos, Change> changes) {
        BlockState before = level.getBlockState(pos);
        // Quando só o estado muda, como a direção de um baú, o conteúdo continua no lugar.
        BlockEntity entity = before.getBlock() == state.getBlock() ? null : level.getBlockEntity(pos);
        CompoundTag data = entity == null ? null : entity.saveWithFullMetadata(level.registryAccess());
        changes.put(pos, new Change(before, data, state));
        if (entity != null) {
            // Já está guardado: tirar antes evita que o conteúdo caia no chão e seja duplicado ao desfazer. Nem todo
            // contêiner de mod sabe se esvaziar, por isso o bloco também perde os dados.
            Clearable.tryClear(entity);
            level.removeBlockEntity(pos);
        }
        level.setBlock(pos, state, PLACE_FLAGS);
    }

    /** Liga cercas, escadas e vidraças entre si e às construções vizinhas. Nunca remove blocos. */
    private static void connectShapes(ServerLevel level, Iterable<BlockPos> placed, Map<BlockPos, Change> changes) {
        for (BlockPos pos : placed) {
            connectShape(level, pos, changes);
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = pos.relative(direction);
                if (!changes.containsKey(neighbor) && isLoaded(level, neighbor)) {
                    connectShape(level, neighbor, changes);
                }
            }
        }
    }

    private static void connectShape(ServerLevel level, BlockPos pos, Map<BlockPos, Change> changes) {
        BlockState current = level.getBlockState(pos);
        BlockState connected = Block.updateFromNeighbourShapes(current, level, pos);
        if (connected == current || connected.getBlock() != current.getBlock()) {
            return;
        }
        Change known = changes.get(pos);
        // Aqui o bloco continua o mesmo, então os dados dele (baú, por exemplo) permanecem no lugar.
        changes.put(pos, known == null
                ? new Change(current, null, connected)
                : new Change(known.before(), known.data(), connected));
        level.setBlock(pos, connected, PLACE_FLAGS);
    }

    /** Devolve quantas posições ficaram como estão, por terem sido mudadas depois da aplicação. */
    private static int restore(ServerLevel level, Map<BlockPos, Change> changes, boolean keepLaterChanges) {
        List<Map.Entry<BlockPos, Change>> reversed = new ArrayList<>(changes.entrySet());
        Collections.reverse(reversed);
        int kept = 0;
        for (var entry : reversed) {
            BlockPos pos = entry.getKey();
            Change change = entry.getValue();
            if (keepLaterChanges && level.getBlockState(pos).getBlock() != change.after().getBlock()) {
                kept++;
                continue;
            }
            level.setBlock(pos, change.before(), PLACE_FLAGS);
            BlockEntity entity = change.data() == null ? null : level.getBlockEntity(pos);
            if (entity != null) {
                entity.loadWithComponents(change.data(), level.registryAccess());
                entity.setChanged();
                level.sendBlockUpdated(pos, change.before(), change.before(), Block.UPDATE_CLIENTS);
            }
        }
        return kept;
    }

    /** Sem isto, a água que escorreu de uma fonte desfeita ficaria parada no mundo. */
    private static void wakeFluids(ServerLevel level, Iterable<BlockPos> restored) {
        for (BlockPos pos : restored) {
            wakeFluid(level, pos);
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = pos.relative(direction);
                if (isLoaded(level, neighbor)) {
                    wakeFluid(level, neighbor);
                }
            }
        }
    }

    private static void wakeFluid(ServerLevel level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        if (!fluid.isEmpty()) {
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        }
    }

    private Proposal requirePending(int id) {
        Proposal proposal = pending;
        if (proposal == null || proposal.id() != id) {
            throw new IllegalStateException("Esta proposta não está mais pendente");
        }
        return proposal;
    }

    private ServerLevel level(Proposal proposal) {
        ServerLevel level = server.getLevel(proposal.dimension());
        if (level == null) {
            throw new IllegalStateException("A dimensão " + proposal.dimension().location() + " não existe mais");
        }
        return level;
    }

    private static void requireLoaded(ServerLevel level, Iterable<BlockPos> positions) {
        for (BlockPos pos : positions) {
            if (!isLoaded(level, pos)) {
                throw new IllegalStateException("Parte da construção está longe demais, em " + pos.toShortString()
                        + ". O jogador precisa chegar mais perto.");
            }
        }
    }

    private static boolean isLoaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) != null;
    }
}

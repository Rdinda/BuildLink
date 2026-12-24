package dev.buildlink.edit;

import dev.buildlink.BuildLink;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * O que foi construído, desfeito e recusado neste mundo, e a prévia atual. Fica nos dados do mundo, então o
 * acompanha em cópias.
 */
public final class History extends SavedData {
    public static final String FILE = "buildlink_history";
    public static final Factory<History> FACTORY = new Factory<>(History::new, (tag, registries) -> load(tag));
    /** Limites separados, para a IA não expulsar construções do histórico propondo muitas vezes. */
    private static final int MAX_APPLIED = 20;
    private static final int MAX_OTHERS = 20;
    /** Soma por grupo, para construções enormes não ocuparem a memória do jogo. A mais recente sempre fica. */
    private static final int MAX_BLOCKS = 1_000_000;

    /** Do mais antigo ao mais recente. A lista é imutável, porque a tela do jogo a lê de outra thread. */
    private volatile List<Entry> entries = List.of();
    private volatile Proposal pending;
    private int lastId;

    /**
     * @param intact falso quando falta o mod de algum bloco, e então só dá para consultar
     * @param data os blocos, em formato compacto, lidos só ao desfazer ou ajustar
     */
    public record Entry(int id, String title, ResourceKey<Level> dimension, Proposal.State state, long time,
                        int placed, int replaced, int removed, int containers, BlockPos min, Vec3i size,
                        boolean intact, CompoundTag data) {
        Layout layout() {
            return Layout.load(data.getCompound("layout"), BlockPalette.load(BlockPalette.list(data)));
        }

        long[] changedPositions() {
            return data.getCompound("changes").getLongArray("positions");
        }

        Map<BlockPos, Change> changes() {
            BlockPalette palette = BlockPalette.load(BlockPalette.list(data));
            CompoundTag tag = data.getCompound("changes");
            int[] before = tag.getIntArray("before");
            int[] states = tag.getIntArray("states");
            long[] positions = tag.getLongArray("positions");
            CompoundTag[] contents = new CompoundTag[positions.length];
            ListTag list = tag.getList("contents", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                contents[list.getCompound(i).getInt("index")] = list.getCompound(i).getCompound("data");
            }
            Map<BlockPos, Change> changes = new LinkedHashMap<>();
            for (int i = 0; i < positions.length; i++) {
                changes.put(BlockPos.of(positions[i]),
                        new Change(palette.state(before[i]), contents[i], palette.state(states[i])));
            }
            return changes;
        }

        Entry undone() {
            CompoundTag rest = new CompoundTag();
            data.getAllKeys().stream().filter(key -> !key.equals("changes")).forEach(key -> rest.put(key, data.get(key)));
            return new Entry(id, title, dimension, Proposal.State.UNDONE, System.currentTimeMillis(),
                    placed, replaced, removed, containers, min, size, intact, rest);
        }

        private Entry superseded() {
            return new Entry(id, title, dimension, Proposal.State.SUPERSEDED, time,
                    placed, replaced, removed, containers, min, size, intact, data);
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("id", id);
            tag.putString("title", title);
            tag.putString("dimension", dimension.location().toString());
            tag.putString("state", state.name());
            tag.putLong("time", time);
            tag.putIntArray("counts", new int[] {placed, replaced, removed, containers});
            tag.putIntArray("min", Layout.numbers(min));
            tag.putIntArray("size", Layout.numbers(size));
            tag.put("data", data);
            return tag;
        }

        private static Entry load(CompoundTag tag) {
            int[] counts = tag.getIntArray("counts");
            CompoundTag data = tag.getCompound("data");
            return new Entry(tag.getInt("id"), tag.getString("title"),
                    ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("dimension"))),
                    Proposal.State.valueOf(tag.getString("state")), tag.getLong("time"),
                    counts[0], counts[1], counts[2], counts[3],
                    new BlockPos(Layout.vector(tag.getIntArray("min"))), Layout.vector(tag.getIntArray("size")),
                    BlockPalette.isKnown(BlockPalette.list(data)), data);
        }
    }

    /** O que havia em uma posição, com os dados de baús e similares, e o que a construção deixou nela. */
    record Change(BlockState before, CompoundTag data, BlockState after) {}

    public List<Entry> entries() {
        return entries;
    }

    public Optional<Entry> entry(int id) {
        return entries.stream().filter(entry -> entry.id() == id).findFirst();
    }

    Proposal pending() {
        return pending;
    }

    void setPending(Proposal proposal) {
        pending = proposal;
        setDirty();
    }

    int nextId() {
        return lastId + 1;
    }

    void useId(int id) {
        lastId = id;
        setDirty();
    }

    void add(Proposal proposal, Proposal.State state) {
        add(encode(proposal, state, payload(proposal, false)));
    }

    void addApplied(Proposal proposal, Map<BlockPos, Change> changes) {
        BlockPalette palette = new BlockPalette();
        CompoundTag tag = new CompoundTag();
        ListTag contents = new ListTag();
        int[] before = new int[changes.size()];
        int[] after = new int[changes.size()];
        int index = 0;
        for (Change change : changes.values()) {
            before[index] = palette.index(change.before());
            after[index] = palette.index(change.after());
            if (change.data() != null) {
                CompoundTag content = new CompoundTag();
                content.putInt("index", index);
                content.put("data", change.data());
                contents.add(content);
            }
            index++;
        }
        tag.putLongArray("positions", changes.keySet().stream().mapToLong(BlockPos::asLong).toArray());
        tag.putIntArray("before", before);
        tag.putIntArray("states", after);
        tag.put("contents", contents);
        add(encode(proposal, Proposal.State.APPLIED, data(proposal, palette, tag)));
    }

    /** Entra como a mais recente, no lugar de qualquer registro da mesma proposta. */
    void add(Entry entry) {
        List<Entry> next = new ArrayList<>(entries);
        next.removeIf(other -> other.id() == entry.id());
        next.add(entry);
        trim(next, true, MAX_APPLIED);
        trim(next, false, MAX_OTHERS);
        entries = Collections.unmodifiableList(next);
        setDirty();
    }

    void remove(int id) {
        entries = entries.stream().filter(entry -> entry.id() != id).toList();
        setDirty();
    }

    private static void trim(List<Entry> entries, boolean applied, int limit) {
        List<Entry> group = entries.stream()
                .filter(entry -> (entry.state() == Proposal.State.APPLIED) == applied).toList();
        int kept = 0;
        long blocks = 0;
        for (Entry entry : group.reversed()) {
            blocks += entry.placed() + entry.replaced() + entry.removed();
            if (kept == limit || kept > 0 && blocks > MAX_BLOCKS) {
                break;
            }
            kept++;
        }
        entries.removeAll(group.subList(0, group.size() - kept));
    }

    private static Entry encode(Proposal proposal, Proposal.State state, CompoundTag data) {
        return new Entry(proposal.id(), proposal.title(), proposal.dimension(), state, System.currentTimeMillis(),
                proposal.placed(), proposal.replaced(), proposal.removed(), proposal.containers(),
                proposal.layout().min(), proposal.layout().size(), true, data);
    }

    private static CompoundTag payload(Proposal proposal, boolean withChanges) {
        BlockPalette palette = new BlockPalette();
        return data(proposal, palette, withChanges ? palette.saveBlocks(proposal.changes()) : null);
    }

    private static CompoundTag data(Proposal proposal, BlockPalette palette, CompoundTag changes) {
        CompoundTag data = new CompoundTag();
        data.put("layout", proposal.layout().save(palette));
        if (changes != null) {
            data.put("changes", changes);
        }
        // Por último: o que veio antes é que enche a paleta.
        data.put("palette", palette.save());
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("last_id", lastId);
        ListTag list = new ListTag();
        entries.forEach(entry -> list.add(entry.save()));
        tag.put("entries", list);
        if (pending != null) {
            tag.put("pending", encode(pending, Proposal.State.PENDING, payload(pending, true)).save());
        }
        return tag;
    }

    static History load(CompoundTag tag) {
        History history = new History();
        history.lastId = tag.getInt("last_id");
        List<Entry> entries = new ArrayList<>();
        ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            read(list.getCompound(i)).ifPresent(entries::add);
        }
        if (tag.contains("pending")) {
            read(tag.getCompound("pending")).ifPresent(entry -> {
                if (entry.intact()) {
                    try {
                        history.pending = proposal(entry);
                    } catch (RuntimeException e) {
                        BuildLink.LOGGER.error("Prévia guardada ilegível; ignorada", e);
                    }
                } else {
                    entries.add(entry.superseded());
                }
            });
        }
        history.entries = Collections.unmodifiableList(entries);
        return history;
    }

    private static Proposal proposal(Entry entry) {
        BlockPalette palette = BlockPalette.load(BlockPalette.list(entry.data()));
        return new Proposal(entry.id(), Proposal.nextRevision(), entry.title(), entry.dimension(), entry.layout(),
                Collections.unmodifiableMap(palette.loadBlocks(entry.data().getCompound("changes"))),
                entry.placed(), entry.replaced(), entry.removed(), entry.containers());
    }

    /** Um registro ilegível não pode levar os outros junto. */
    private static Optional<Entry> read(CompoundTag tag) {
        try {
            return Optional.of(Entry.load(tag));
        } catch (RuntimeException e) {
            BuildLink.LOGGER.error("Registro ilegível no histórico de construções; ignorado", e);
            return Optional.empty();
        }
    }
}

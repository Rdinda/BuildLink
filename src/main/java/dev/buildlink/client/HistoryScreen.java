package dev.buildlink.client;

import dev.buildlink.edit.History;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** O que já foi construído, desfeito e recusado neste mundo, do mais recente ao mais antigo. */
final class HistoryScreen extends Screen {
    private static final int MARGIN = 8;
    private static final int WIDTH = 236;
    private static final int ROW_HEIGHT = 48;
    private static final int TOP = 28;
    private static final int BOTTOM = 36;
    private static final int PANEL_COLOR = 0xE01B2126;
    private static final int TEXT_COLOR = 0xFFE8ECEF;
    private static final int MUTED_COLOR = 0xFFA9B4BC;
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault());

    private List<History.Entry> entries = List.of();
    private boolean hadPending;
    /** O jogador pediu algo de volta. Uma proposta que chegue sozinha da IA não pode trocar os botões sob o cursor. */
    private boolean restoring;
    private EntryList list;

    HistoryScreen() {
        super(Component.translatable("buildlink.history"));
    }

    @Override
    protected void init() {
        entries = read();
        hadPending = hasPending();
        double scroll = list == null ? 0 : list.getScrollAmount();
        list = new EntryList();
        entries.reversed().forEach(entry -> list.add(new Row(entry)));
        list.setScrollAmount(scroll);
        addRenderableWidget(list);
        addRenderableWidget(Button.builder(Component.translatable("buildlink.wrench.close"), button -> onClose())
                .bounds(MARGIN * 2, height - 28, WIDTH - MARGIN * 2, 20).build());
    }

    /** O histórico também muda pela página. Trazer algo de volta abre os ajustes da prévia. */
    @Override
    public void tick() {
        if (restoring && hasPending() && !hadPending) {
            minecraft.setScreen(new WrenchScreen());
        } else if (read() != entries || hasPending() != hadPending) {
            rebuildWidgets();
        }
    }

    private static List<History.Entry> read() {
        return Wrench.proposals().map(Proposals::history).orElse(List.of());
    }

    private static boolean hasPending() {
        return Wrench.proposals().flatMap(Proposals::pending).isPresent();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, title, MARGIN * 2, 14, TEXT_COLOR);
        if (entries.isEmpty()) {
            graphics.drawWordWrap(font, Component.translatable("buildlink.history.empty"), MARGIN * 2, TOP + 8,
                    WIDTH - MARGIN * 2, MUTED_COLOR);
        }
    }

    /** Só o painel, para o mundo e os avisos do jogo continuarem visíveis ao lado. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(MARGIN, 4, MARGIN + WIDTH, height - 4, PANEL_COLOR);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class EntryList extends ContainerObjectSelectionList<Row> {
        EntryList() {
            super(HistoryScreen.this.minecraft, WIDTH, HistoryScreen.this.height - TOP - BOTTOM, TOP, ROW_HEIGHT);
            setX(MARGIN);
        }

        void add(Row row) {
            addEntry(row);
        }

        @Override
        public int getRowWidth() {
            return WIDTH - MARGIN * 3;
        }

        @Override
        public int getRowLeft() {
            return getX() + MARGIN;
        }

        @Override
        protected int getScrollbarPosition() {
            return getX() + WIDTH - 7;
        }

        @Override
        protected void renderListBackground(GuiGraphics graphics) {}
    }

    private final class Row extends ContainerObjectSelectionList.Entry<Row> {
        private final History.Entry entry;
        private final List<Button> buttons = new ArrayList<>();

        Row(History.Entry entry) {
            this.entry = entry;
            if (!entry.intact()) {
                return;
            }
            if (entry.state() == Proposal.State.APPLIED) {
                add("buildlink.wrench.undo", false, proposals -> proposals.undo(entry.id()));
                add("buildlink.wrench.adjust", true, proposals -> proposals.reopen(entry.id())).active = !hadPending;
            } else {
                add("buildlink.history.restore", true, proposals -> proposals.reopen(entry.id())).active = !hadPending;
            }
        }

        private Button add(String key, boolean restores, Consumer<Proposals> action) {
            Button button = Button.builder(Component.translatable(key), pressed -> {
                restoring = restores;
                Wrench.run(action);
            }).size(100, 20).build();
            buttons.add(button);
            return button;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                           int mouseX, int mouseY, boolean hovering, float partialTick) {
            graphics.drawString(font, font.plainSubstrByWidth(entry.title(), width), left, top, TEXT_COLOR);
            Component state = Component.translatable("buildlink.history." + entry.state().name().toLowerCase(Locale.ROOT));
            graphics.drawString(font, Component.empty().append(state).append(" · " + TIME.format(Instant.ofEpochMilli(entry.time()))),
                    left, top + 11, MUTED_COLOR);
            if (buttons.isEmpty()) {
                graphics.drawString(font, Component.translatable("buildlink.history.missing"), left, top + 26, MUTED_COLOR);
            }
            int x = left;
            for (Button button : buttons) {
                button.setPosition(x, top + 22);
                button.render(graphics, mouseX, mouseY, partialTick);
                x += button.getWidth() + 4;
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return buttons;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return buttons;
        }
    }
}

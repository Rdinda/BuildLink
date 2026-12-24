package dev.buildlink.client;

import dev.buildlink.edit.History;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction.Axis;
import net.minecraft.network.chat.Component;

/** Menu da chave, no canto, para a prévia continuar visível enquanto muda. */
final class WrenchScreen extends Screen {
    private static final int MARGIN = 8;
    private static final int WIDTH = 164;
    private static final int ROW = 24;
    private static final int HEIGHT = MARGIN * 2 + 14 + ROW * 7 + 20;
    private static final int PANEL_COLOR = 0xE01B2126;
    private static final int TEXT_COLOR = 0xFFE8ECEF;
    private static final int MUTED_COLOR = 0xFFA9B4BC;

    private Proposal pending;
    private History.Entry undoable;

    WrenchScreen() {
        super(Component.translatable("item.buildlink.wrench"));
    }

    @Override
    protected void init() {
        readProposals();
        int left = left();
        int inner = WIDTH - MARGIN * 2;
        int half = (inner - 4) / 2;
        if (pending != null) {
            add("turn.left", "< 90°", left + inner - 84, row(0), 40, () -> turn(-1));
            add("turn.right", "90° >", left + inner - 40, row(0), 40, () -> turn(1));
            int line = 1;
            for (Axis axis : new Axis[] {Axis.X, Axis.Z, Axis.Y}) {
                add("shrink", "−", left + inner - 44, row(line), 20, () -> resize(axis, -1));
                add("grow", "+", left + inner - 20, row(line), 20, () -> resize(axis, 1));
                line++;
            }
            add("approve", null, left, row(4), half, () -> Wrench.adjust(Proposals::approve));
            add("reject", null, left + half + 4, row(4), half, () -> Wrench.adjust(Proposals::reject));
        } else if (undoable != null) {
            int id = undoable.id();
            add("adjust", null, left, row(1), half, () -> Wrench.run(proposals -> proposals.reopen(id)));
            add("undo", null, left + half + 4, row(1), half, () -> Wrench.run(proposals -> proposals.undo(id)));
        }
        add("import", null, left, row(5), half, SchematicPicker::open);
        add("history", null, left + half + 4, row(5), half, () -> minecraft.setScreen(new HistoryScreen()));
        add("close", null, left, row(6), inner, this::onClose);
    }

    /** Com símbolo, o nome vira dica e é o que o narrador lê. */
    private void add(String key, String symbol, int x, int y, int width, Runnable action) {
        Component name = Component.translatable("buildlink.wrench." + key);
        Button.Builder button = Button.builder(symbol == null ? name : Component.literal(symbol), pressed -> action.run())
                .bounds(x, y, width, 20);
        if (symbol != null) {
            button.tooltip(Tooltip.create(name)).createNarration(message -> name.copy());
        }
        addRenderableWidget(button.build());
    }

    private static void turn(int quarters) {
        Wrench.adjust((proposals, id) -> proposals.adjust(id, layout -> layout.turned(quarters)));
    }

    private static void resize(Axis axis, int amount) {
        Wrench.adjust((proposals, id) -> proposals.adjust(id, layout -> layout.resized(axis, amount)));
    }

    /** Também dá para soltar o arquivo sobre a janela do jogo. */
    @Override
    public void onFilesDrop(List<Path> files) {
        SchematicPicker.load(files.getFirst());
    }

    /** A prévia também muda pela página e pela IA. */
    @Override
    public void tick() {
        int before = shownId();
        readProposals();
        if (shownId() != before) {
            rebuildWidgets();
        }
    }

    private void readProposals() {
        pending = Wrench.proposals().flatMap(Proposals::pending).orElse(null);
        undoable = Wrench.proposals().flatMap(Proposals::undoable).orElse(null);
    }

    /** Negativo para uma construção já aplicada, que tem outros botões. */
    private int shownId() {
        return pending != null ? pending.id() : undoable != null ? -undoable.id() : 0;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = left();
        String heading = pending != null ? pending.title() : undoable != null ? undoable.title() : title.getString();
        graphics.drawString(font, font.plainSubstrByWidth(heading, WIDTH - MARGIN * 2), left, top() + MARGIN, TEXT_COLOR);
        if (pending != null) {
            label(graphics, Component.translatable("buildlink.wrench.turn"), 0);
            label(graphics, Component.translatable("buildlink.wrench.size.x", pending.layout().size().getX()), 1);
            label(graphics, Component.translatable("buildlink.wrench.size.z", pending.layout().size().getZ()), 2);
            label(graphics, Component.translatable("buildlink.wrench.size.y", pending.layout().size().getY()), 3);
            graphics.drawWordWrap(font, Component.translatable("buildlink.wrench.hint"), left, row(7), WIDTH - MARGIN * 2, MUTED_COLOR);
        } else if (undoable == null) {
            graphics.drawWordWrap(font, Component.translatable("buildlink.wrench.empty"), left, row(1), WIDTH - MARGIN * 2, MUTED_COLOR);
        }
    }

    private void label(GuiGraphics graphics, Component text, int row) {
        graphics.drawString(font, text, left(), row(row) + 6, TEXT_COLOR);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(MARGIN, top(), MARGIN + WIDTH, top() + HEIGHT, PANEL_COLOR);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int left() {
        return MARGIN * 2;
    }

    private int top() {
        return Math.max(0, (height - HEIGHT) / 2);
    }

    private int row(int index) {
        return top() + MARGIN + 14 + index * ROW;
    }
}

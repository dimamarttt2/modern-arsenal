package dev.modernarsenal.armor.client;

import org.joml.Vector3d;
import dev.modernarsenal.offset.CoverBlock;
import dev.modernarsenal.core.era.Threat;
import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.armor.era.EraCellItem;
import dev.modernarsenal.armor.era.EraHits;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraPart;
import dev.modernarsenal.armor.era.EraPartItem;
import dev.modernarsenal.armor.era.EraPlacement;
import dev.modernarsenal.armor.era.EraPreset;
import dev.modernarsenal.armor.era.EraStandItem;
import dev.modernarsenal.armor.era.EraStock;
import dev.modernarsenal.armor.era.EraWorkspace;
import dev.modernarsenal.armor.net.EraEditPacket;
import dev.modernarsenal.core.era.EraCells;
import dev.modernarsenal.core.era.EraShape;
import dev.modernarsenal.core.era.EraSpec;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A node's workspace, after qModeling's. Left: the modules and stands to add (out of creative, from the inventory).
 * Middle: the camera orbits the node; parts are picked with the mouse and moved or turned with a gizmo. Right: the
 * explorer, every part of the node in a list, and the selected part's place and turn as numbers, with the tools as
 * buttons; a module built of cells also has its size there, its layers and shape. Edits go to the server as batches; it checks the workspace's bounds and
 * takes or gives back the items.
 */
public class EraWorkspaceScreen extends Screen {

    private static final int LEFT = 150;
    private static final int ROW = 18;
    /** The least height with room for the wide layout of the right panel. */
    private static final int ROOMY = 440;
    private static final int UNDO = 64;
    /** Millimetres per block, for the numbers: the vehicles' scale. */
    private static final float MM = EraPartItem.MM_PER_BLOCK;

    /** Slopes of the front the shape button goes through: none, then thinner to the right, left, top and bottom. */
    private static final float[][] SLOPES = {{0, 0}, {-EraShape.WEDGE, 0}, {EraShape.WEDGE, 0}, {0, -EraShape.WEDGE}, {0, EraShape.WEDGE}};
    private static final String[] SHAPES = {"box", "right", "left", "top", "bottom"};
    private static final long NOTICE = 4000;
    /** How far the mouse goes with the button down before it carries the selection, rather than clicks. */
    private static final double GRAB = 3;
    /** How far modules may be off to still count as side by side: 1.5 mm. */
    private static final float FLUSH = 1.5F / MM;

    /**
     * A line of the parts list: a group, a part or a tile of it, under the line it belongs to. {@code depth} is how deep
     * it is in the groups ({@link EraWorkspaceView#depth}), {@code key} what {@link #open} knows it by if it opens.
     */
    private record Row(int number, List<EraPart> parts, int depth, int indent, @Nullable UUID key) {

        EraPart first() {
            return parts.getFirst();
        }
    }

    private record Entry(ItemStack stack, int count) {}

    private record Press(double x, double y, int axis, @Nullable UUID part, int cell) {}

    private final Deque<List<EraPart>> undo = new ArrayDeque<>();
    private final Deque<List<EraPart>> redo = new ArrayDeque<>();
    /** Modules split here and not yet on the server, and the node before that. */
    private final List<UUID> split = new ArrayList<>();
    @Nullable
    private List<EraPart> unsplit;
    @Nullable
    private Component notice;
    private long noticed;
    /** Unions whose parts the list shows. */
    private final Set<UUID> open = new HashSet<>();
    private final List<Entry> palette = new ArrayList<>();
    private final EditBox[] fields = new EditBox[12];
    /** What the fields showed before they were typed into. */
    private final String[] shown = new String[12];
    /** The right panel: its width, the height of its lower part and of a line of the list, and where the numbers are. */
    private int right;
    private int transform;
    private int line;
    private int placeY;
    private int turnY;
    private int pitch;
    private final List<Button> nudges = new ArrayList<>();
    private Button copy;
    private Button mirror;
    private Button remove;
    private Button back;
    private Button forth;
    private Button move;
    private Button rotate;
    private Button stretch;
    private Button frame;
    private Button shape;
    private Button divide;
    private Button join;
    private Button reload;
    private Button takeoff;
    private Button paint;
    private Button choose;
    /** The block to cover parts with, chosen from the inventory; null for the one in hand. */
    @Nullable
    private static BlockState chosen;
    private boolean choosing;
    private int picked = -1;
    /** What Ctrl+C took, kept for other nodes too, and the box it was held by. */
    private static List<EraPart> clipboard = List.of();
    /**
     * A press on a gizmo handle ({@code axis}) or on what is selected (-1): a drag from it works the handle or carries
     * the selection, a release without one is a click on the part under the mouse, through the handle.
     */
    @Nullable
    private Press press;

    private int scroll;
    private long lastClick;
    @Nullable
    private UUID lastClicked;

    public EraWorkspaceScreen(EraNodeBlockEntity node, float playerYaw) {
        super(Component.translatable("screen.modernarsenal.era_workspace"));
        EraWorkspaceView.open(node, playerYaw);
    }

    @Override
    protected void init() {
        boolean roomy = height >= ROOMY;
        right = roomy ? 250 : 226;
        transform = roomy ? 324 : 214;
        line = roomy ? 13 : 11;
        pitch = roomy ? 20 : 16;
        int inner = roomy ? 234 : 218, high = roomy ? 18 : 16, gap = roomy ? 4 : 2;
        int x = width - right + (right - inner) / 2;
        placeY = height - transform;
        turnY = placeY + (roomy ? 84 : 60);
        nudges.clear();
        int second = x + inner - 96;
        for (int i = 0; i < 6; i++) {
            int row = fieldY(i);
            int field = i;
            nudges.add(addRenderableWidget(Button.builder(Component.literal("-"), b -> nudge(field, -1)).bounds(x + 14, row, 14, 14).build()));
            EditBox box = new EditBox(font, x + 30, row + 1, 66, 12, Component.empty());
            box.setMaxLength(12);
            fields[i] = addRenderableWidget(box);
            nudges.add(addRenderableWidget(Button.builder(Component.literal("+"), b -> nudge(field, 1)).bounds(x + 98, row, 14, 14).build()));
        }
        for (int i = 0; i < 6; i++) {
            EditBox box = new EditBox(font, second + 12, fieldY(i) + 1, 84, 12, Component.empty());
            if (i >= 3) box.setTooltip(Tooltip.create(Component.translatable("screen.modernarsenal.era.tip.tile")));
            box.setMaxLength(12);
            fields[6 + i] = addRenderableWidget(box);
        }
        int row = placeY + (roomy ? 166 : 121);
        shape = add("shape", x, row, 112, 14, () -> {
            EraNodeBlockEntity node = EraWorkspaceView.node();
            EraPart first = node == null ? null : EraWorkspaceView.grip(node).orElse(null);
            if (first == null) return;
            float[] slope = SLOPES[(slope(first) + 1) % SLOPES.length];
            build(part -> {
                part.slopeX = slope[0];
                part.slopeY = slope[1];
            });
        });
        divide = add("divides", second, row, 96, 14, () -> {
            EraNodeBlockEntity node = EraWorkspaceView.node();
            EraPart first = node == null ? null : EraWorkspaceView.grip(node).orElse(null);
            if (first == null || node.getLevel() == null) return;
            build(part -> EraPreset.fix(node.getLevel().registryAccess(), part, !first.fixed));
        });
        row = placeY + (roomy ? 198 : 138);
        int[] at = spans(x, inner, gap, 56, 56, 106);
        move = add("move", at[0], row, at[1], high, () -> EraWorkspaceView.tool = EraWorkspaceView.Tool.MOVE);
        rotate = add("rotate", at[2], row, at[3], high, () -> EraWorkspaceView.tool = EraWorkspaceView.Tool.ROTATE);
        stretch = add("stretch", at[4], row, at[5], high, () -> EraWorkspaceView.tool = EraWorkspaceView.Tool.STRETCH);
        row += high + gap;
        at = spans(x, inner, gap, 62, 42, 54, 54);
        frame = add("frame", at[0], row, at[1], high, () -> EraWorkspaceView.nodeFrame = !EraWorkspaceView.nodeFrame);
        copy = add("copy", at[2], row, at[3], high, this::duplicate);
        mirror = add("mirror", at[4], row, at[5], high, this::mirrorSelection);
        remove = add("remove", at[6], row, at[7], high, this::removeSelection);
        row += high + gap;
        at = spans(x, inner, gap, 62, 62, 90);
        back = add("undo", at[0], row, at[1], high, () -> step(undo, redo));
        forth = add("redo", at[2], row, at[3], high, () -> step(redo, undo));
        join = add("join", at[4], row, at[5], high, this::join);
        row = roomy ? placeY + 278 : row + high + gap;
        at = roomy ? spans(x, inner, gap, 212, 18) : spans(x, inner, gap, 84, 18, 46, 64);
        paint = addRenderableWidget(Button.builder(Component.empty(), b -> paint(false)).bounds(at[0], row, at[1], high).build());
        choose = add("choose", at[2], row, at[3], high, () -> choosing = true);
        if (roomy) {
            row += high + gap;
            int[] halves = spans(x, inner, gap, 1, 1);
            at = new int[] {0, 0, 0, 0, halves[0], halves[1], halves[2], halves[3]};
        }
        takeoff = add("takeoff", at[4], row, at[5], high, this::takeOff);
        reload = add("reload", at[6], row, at[7], high, this::reloadSelection);
    }

    /** Where number {@code i} of a column is: three to a group, under the group's heading. */
    private int fieldY(int i) {
        return (i < 3 ? placeY : turnY) + (pitch > 16 ? 14 : 12) + i % 3 * pitch;
    }

    /** Places and widths, in turn, of buttons that fill {@code wide} from {@code x} in the given shares. */
    private static int[] spans(int x, int wide, int gap, int... shares) {
        int all = IntStream.of(shares).sum(), left = wide - gap * (shares.length - 1), before = 0;
        int[] out = new int[shares.length * 2];
        for (int i = 0; i < shares.length; i++) {
            int from = before * left / all;
            before += shares[i];
            out[2 * i] = x + from + i * gap;
            out[2 * i + 1] = before * left / all - from;
        }
        return out;
    }

    /** A button named and explained by {@code screen.modernarsenal.era.button.<name>} and {@code .tip.<name>}. */
    private Button add(String name, int x, int y, int wide, int high, Runnable action) {
        return addRenderableWidget(Button.builder(Component.translatable("screen.modernarsenal.era.button." + name), b -> action.run())
                .tooltip(Tooltip.create(Component.translatable("screen.modernarsenal.era.tip." + name)))
                .bounds(x, y, wide, high).build());
    }

    /** Which of {@link #SLOPES} the module's front is nearest to; a piece of a wedge has a gentler one. */
    private static int slope(EraPart part) {
        if (Math.abs(part.slopeX) >= Math.abs(part.slopeY)) return part.slopeX == 0 ? 0 : part.slopeX < 0 ? 1 : 2;
        return part.slopeY < 0 ? 3 : 4;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        EraWorkspaceView.close();
    }

    @Override
    public void tick() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        LocalPlayer player = Minecraft.getInstance().player;
        if (node == null || node.isRemoved() || player == null || !EraWorkspace.inReach(player, node)) onClose();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        aim(mouseX, mouseY);
        refreshPalette();
        EraNodeBlockEntity node = EraWorkspaceView.node();
        renderPalette(graphics);
        if (node != null) {
            renderExplorer(graphics, node, mouseX, mouseY);
            refreshFields(graphics, node);
            renderPower(graphics, node);
        }
        frame.setMessage(Component.translatable(EraWorkspaceView.nodeFrame
                ? "screen.modernarsenal.era.button.frame_node" : "screen.modernarsenal.era.button.frame_part"));
        BlockState held = filling();
        paint.setMessage(held == null ? Component.translatable("screen.modernarsenal.era.button.paint_none")
                : Component.translatable("screen.modernarsenal.era.button.paint", held.getBlock().getName()));
        paint.active = held != null;
        int middle = width - LEFT - right - 16;
        graphics.drawWordWrap(font, Component.translatable(picked >= 0 ? "screen.modernarsenal.era.placing" : "screen.modernarsenal.era.help"),
                LEFT + 8, 6, middle, picked >= 0 ? 0x7CFF6B : 0xE0E0E0);
        if (notice != null && Util.getMillis() - noticed < NOTICE) {
            graphics.drawWordWrap(font, notice, LEFT + 8, height - 108, middle, 0xFF6060);
        }
        if (node != null && takeoff.isHovered()) amount(takeoff, "takeoff", removable(node), true);
        if (node != null && reload.isHovered()) amount(reload, "reload", worn(node), false);
        super.render(graphics, mouseX, mouseY, partialTick);
        if (node != null) renderStretch(graphics, node, mouseX, mouseY);
        if (choosing) renderBlocks(graphics, mouseX, mouseY);
        Button on = switch (EraWorkspaceView.tool) {
            case MOVE -> move;
            case ROTATE -> rotate;
            case STRETCH -> stretch;
        };
        graphics.renderOutline(on.getX() - 1, on.getY() - 1, on.getWidth() + 2, on.getHeight() + 2, 0xFFFFD040);
    }

    /** Blocks the player carries that can cover a part, each once. */
    private static List<ItemStack> blocks() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        LocalPlayer player = Minecraft.getInstance().player;
        if (node == null || player == null) return List.of();
        Map<BlockState, ItemStack> out = new LinkedHashMap<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            BlockState state = CoverBlock.of(stack, node.getLevel(), node.getBlockPos(), null);
            if (state != null) out.putIfAbsent(state, stack);
        }
        return List.copyOf(out.values());
    }

    private int blocksX() {
        return width - 9 * ROW - 6;
    }

    private int blocksY(int count) {
        return paint.getY() - 4 - Math.max(1, Math.ceilDiv(count, 9)) * ROW;
    }

    /** Which of {@link #blocks} is under the mouse, or -1. */
    private int blockAt(double mouseX, double mouseY, int count) {
        int column = Mth.floor((mouseX - blocksX()) / ROW), row = Mth.floor((mouseY - blocksY(count)) / ROW);
        int i = row * 9 + column;
        return column < 0 || column > 8 || row < 0 || i >= count ? -1 : i;
    }

    private void renderBlocks(GuiGraphics graphics, int mouseX, int mouseY) {
        List<ItemStack> blocks = blocks();
        int x = blocksX(), y = blocksY(blocks.size()), over = blockAt(mouseX, mouseY, blocks.size());
        graphics.pose().pushPose();
        // over the icons of the parts list
        graphics.pose().translate(0, 0, 300);
        graphics.fill(x - 3, y - 3, x + 9 * ROW + 3, paint.getY() - 1, 0xF0101418);
        graphics.renderOutline(x - 3, y - 3, 9 * ROW + 6, paint.getY() + 2 - y, 0xFF808080);
        if (blocks.isEmpty()) graphics.drawString(font, Component.translatable("screen.modernarsenal.era.no_blocks"), x + 2, y + 5, 0xE0E0E0);
        for (int i = 0; i < blocks.size(); i++) {
            int bx = x + i % 9 * ROW, by = y + i / 9 * ROW;
            if (i == over) graphics.fill(bx, by, bx + ROW, by + ROW, 0x80FFFFFF);
            graphics.renderItem(blocks.get(i), bx + 1, by + 1);
        }
        if (over >= 0) graphics.renderTooltip(font, blocks.get(over), mouseX, mouseY);
        graphics.pose().popPose();
    }

    /** Takes the block under the mouse, covering what is selected with it; a click elsewhere only closes the list. */
    private void choose(double mouseX, double mouseY) {
        choosing = false;
        List<ItemStack> blocks = blocks();
        int i = blockAt(mouseX, mouseY, blocks.size());
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (i < 0 || node == null) return;
        chosen = CoverBlock.of(blocks.get(i), node.getLevel(), node.getBlockPos(), null);
        if (!EraWorkspaceView.selected.isEmpty()) paint(false);
    }

    /** The block parts are covered with: the chosen one while the player still carries it, else the one in hand. */
    private static @Nullable BlockState filling() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (chosen != null && player != null && player.getInventory().contains(new ItemStack(chosen.getBlock()))) return chosen;
        return held();
    }

    /** A palette line: the preset's name alone for a module, the item's name for a stand. */
    private static String label(ItemStack stack) {
        if (stack.getItem() instanceof EraPartItem item && item.preset(stack) != null) {
            var preset = Objects.requireNonNull(item.preset(stack));
            return Component.translatable("era_preset." + preset.getNamespace() + "." + preset.getPath()).getString();
        }
        return stack.getHoverName().getString();
    }

    private void renderPalette(GuiGraphics graphics) {
        graphics.fill(0, 0, LEFT, height, 0xA0101418);
        graphics.drawString(font, Component.translatable(palette.isEmpty() ? "screen.modernarsenal.era.palette_empty"
                : "screen.modernarsenal.era.palette"), 6, 6, 0xE0E0E0);
        for (int i = 0; i < palette.size(); i++) {
            Entry entry = palette.get(i);
            int y = 20 + i * ROW;
            if (i == picked) graphics.fill(2, y - 1, LEFT - 2, y + ROW - 1, 0x805A7D3A);
            graphics.renderItem(entry.stack, 4, y);
            var name = font.split(Component.literal(label(entry.stack)), LEFT - 46);
            if (name.size() == 1) graphics.drawString(font, name.getFirst(), 24, y + 4, 0xFFFFFF);
            else for (int l = 0; l < 2; l++) graphics.drawString(font, name.get(l), 24, y + l * 9, 0xFFFFFF);
            if (entry.count >= 0) graphics.drawString(font, "×" + entry.count, LEFT - 22, y + 4, 0xB0B0B0);
        }
    }

    /** The list's lines: a group or a divided module takes one, with what is in it below when open. */
    private List<Row> lines(EraNodeBlockEntity node) {
        List<Row> out = new ArrayList<>();
        list(node.parts(), 0, 0, out);
        return out;
    }

    private void list(List<EraPart> parts, int depth, int indent, List<Row> out) {
        Set<UUID> seen = new HashSet<>();
        int number = 0;
        for (EraPart part : parts) {
            UUID group = part.groups.size() > depth ? part.groups.get(depth) : null;
            if (group != null && !seen.add(group)) continue;
            List<EraPart> members = group == null ? List.of(part) : parts.stream().filter(p -> p.groups.contains(group)).toList();
            if (members.size() > 1) {
                if (indent > 0 && members.size() == parts.size()) {
                    list(parts, depth + 1, indent, out);
                    return;
                }
                out.add(new Row(++number, members, depth, indent, group));
                if (open.contains(group)) list(members, depth + 1, indent + 1, out);
                continue;
            }
            int pieces = EraWorkspaceView.pieces(part), own = part.groups.size();
            out.add(new Row(++number, members, own, indent, pieces > 1 ? part.id : null));
            if (pieces < 2 || !open.contains(part.id)) continue;
            EraSpec spec = Objects.requireNonNull(EraWorkspaceView.spec(part));
            for (int i = 0; i < pieces; i++) {
                EraWorkspaceView.piece(part, i);
                out.add(new Row(i + 1, List.of(part.piece(spec, i)), own + 1, indent + 1, null));
            }
        }
    }

    private void renderExplorer(GuiGraphics graphics, EraNodeBlockEntity node, int mouseX, int mouseY) {
        int x0 = width - right;
        graphics.fill(x0, 0, width, height, 0xA0101418);
        List<Row> lines = lines(node);
        EraWorkspaceView.selection(node);
        Set<UUID> selection = EraWorkspaceView.selected.stream().map(id -> EraWorkspaceView.source(node, id)).collect(Collectors.toSet());
        graphics.drawString(font, Component.translatable("screen.modernarsenal.era.explorer",
                lines.stream().filter(r -> r.indent == 0).count(),
                lines.stream().filter(r -> r.indent == 0 && r.parts.stream().anyMatch(p -> selection.contains(p.id))).count()),
                x0 + 6, 6, 0xE0E0E0);
        int rows = rows();
        scroll = Math.clamp(scroll, 0, Math.max(0, lines.size() - rows));
        for (int i = 0; i < rows && scroll + i < lines.size(); i++) {
            Row row = lines.get(scroll + i);
            EraPart part = row.first();
            int y = 20 + i * line;
            boolean selected = row.parts.stream().allMatch(p -> EraWorkspaceView.selected.contains(p.id)
                    || EraWorkspaceView.selected.contains(EraWorkspaceView.source(node, p.id)));
            boolean partly = !selected && row.parts.stream().anyMatch(p -> selection.contains(p.id));
            boolean over = mouseX >= x0 && mouseY >= y - 1 && mouseY < y + line - 1;
            if (selected) graphics.fill(x0 + 2, y - 1, width - 2, y + line - 1, 0x80806010);
            else if (partly) graphics.fill(x0 + 2, y - 1, width - 2, y + line - 1, 0x40806010);
            else if (over) graphics.fill(x0 + 2, y - 1, width - 2, y + line - 1, 0x40FFFFFF);
            if (over) EraWorkspaceView.outlined = row.parts.stream().map(p -> p.id).toList();
            // a group and what is in it share a colour at the edge
            int indent = 6 + 10 * row.indent;
            UUID group = row.key != null ? row.key : row.indent > 0 ? part.groups.getLast() : null;
            if (group != null) graphics.fill(x0 + indent - 4, y - 1, x0 + indent - 2, y + line - 1,
                    0xFF000000 | Mth.hsvToRgb((group.hashCode() & 0xFF) / 256F, 0.6F, 1));
            String text = (row.key == null ? "" : open.contains(row.key) ? "▼ " : "▶ ") + row.number + ". " + name(row) + state(row.parts);
            graphics.drawString(font, font.plainSubstrByWidth(text, right - 16 - indent), x0 + indent, y + (line - 11) / 2,
                    selected || partly ? 0xFFE080 : row.indent > 0 ? 0xC8C8C8 : 0xFFFFFF);
            if (part.material != null) {
                graphics.pose().pushPose();
                graphics.pose().translate(width - 14, y - 1, 0);
                graphics.pose().scale(0.625F, 0.625F, 1);
                graphics.renderItem(new ItemStack(part.material.getBlock()), 0, 0);
                graphics.pose().popPose();
            }
        }
        if (lines.size() > rows) {
            int track = rows * line;
            int bar = Math.max(8, track * rows / lines.size());
            int top = 20 + (track - bar) * scroll / (lines.size() - rows);
            graphics.fill(width - 3, top, width - 1, top + bar, 0x80FFFFFF);
        }
        graphics.fill(x0, placeY - 6, width, placeY - 5, 0x60FFFFFF);
        if (pitch > 16) for (int y : new int[] {placeY + 189, placeY + 268}) graphics.fill(x0 + 8, y, width - 8, y + 1, 0x30FFFFFF);
    }

    /** What one tile of the first selected module does to a hit at 60° on its own, then how strong the module makes it. */
    private void renderPower(GuiGraphics graphics, EraNodeBlockEntity node) {
        List<EraPart> selection = EraWorkspaceView.selection(node);
        Minecraft mc = Minecraft.getInstance();
        if (selection.isEmpty() || mc.level == null || selection.getFirst().stand()) return;
        EraPart part = selection.getFirst();
        EraSpec whole = EraWorkspaceView.spec(part);
        if (whole == null) return;
        EraPart tile = EraWorkspaceView.stretches(part) ? part.piece(whole, whole.cells() / 2) : part.copy(part.id);
        tile.spent = 0;
        tile.joined = 1;
        EraSpec spec = Objects.requireNonNull(EraWorkspaceView.spec(tile));
        double angle = Math.toRadians(60);
        double[] taken = {spec.heat(angle, false), spec.heat(angle, tile.layers == 1),
                spec.kinetic(angle, true)};
        if (spec.jets() > 1) {
            EraShape shape = tile.shape(spec);
            Vector3d middle = new Vector3d(0, 0, shape.front(0, 0));
            Vector3d way = new Vector3d(0, Math.sin(angle), -Math.cos(angle));
            Threat.Kind[] kinds = {Threat.Kind.HEAT, Threat.Kind.HEAT_TANDEM, Threat.Kind.ROD};
            for (int i = 0; i < 3; i++) {
                taken[i] = Math.min(spec.most(kinds[i]), spec.cut(shape, 0, middle, way, spec.layers(), kinds[i], angle, 0).taken());
            }
        }
        MutableComponent text = Component.translatable("screen.modernarsenal.era.power", String.format(Locale.ROOT, "%.2f", spec.power()),
                Math.round(taken[0] * 100), Math.round(taken[1] * 100), Math.round(taken[2] * 100),
                EraStock.text(EraWorkspace.worth(mc.level, tile)), String.format(Locale.ROOT, "%.2f", whole.power()));
        if (spec.jets() > 1) text.append(Component.translatable("screen.modernarsenal.era.jets", spec.jets()));
        int wide = width - LEFT - right - 16;
        graphics.drawWordWrap(font, text, LEFT + 8, height - 72, wide, 0xFFE080);
        if (mc.player == null || mc.player.getAbilities().instabuild) return;
        int cost = EraWorkspaceView.dragCost(node);
        int have = EraStock.have(mc.player, s -> EraWorkspace.makes(s, part), part.preset);
        Component stock = cost > 0 ? Component.translatable("screen.modernarsenal.era.takes", EraStock.text(cost), EraStock.text(have))
                : cost < 0 ? Component.translatable("screen.modernarsenal.era.gives", EraStock.text(-cost), EraStock.text(have))
                : Component.translatable("screen.modernarsenal.era.stock", EraStock.text(have));
        graphics.drawString(font, stock, LEFT + 8, height - 84, cost > have ? 0xFF6060 : 0xA0E0A0);
    }

    /** Adds to a button's tip the elements it takes or gives. */
    private static void amount(Button button, String name, List<EraPart> parts, boolean take) {
        MutableComponent tip = Component.translatable("screen.modernarsenal.era.tip." + name);
        for (Component line : ArmorClient.amounts(Objects.requireNonNull(Minecraft.getInstance().player), parts, take)) tip.append("\n").append(line);
        button.setTooltip(Tooltip.create(tip));
    }

    private int rows() {
        return Math.max(1, (placeY - 28) / line);
    }

    /** A part's name, or that of many like it: a preset or a stand may have words for one and for many. */
    private static String name(EraPart part, boolean many) {
        String key = part.stand() ? "screen.modernarsenal.era.stand." + part.kind.name().toLowerCase(Locale.ROOT)
                : "era_preset." + Objects.requireNonNull(part.preset).getNamespace() + "." + part.preset.getPath();
        String own = key + (many ? ".many" : ".one");
        return Component.translatable(I18n.exists(own) ? own : key).getString();
    }

    /** One name for all of a line's parts if they share it. */
    private static String name(Row row) {
        String first = name(row.first(), row.key != null);
        return row.parts.stream().allMatch(p -> name(p, row.key != null).equals(first)) ? first
                : Component.translatable("screen.modernarsenal.era.union", row.parts.size()).getString();
    }

    /** Elements left of all, or what whole modules are worth. */
    private static String state(List<EraPart> parts) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return "";
        int all = 0;
        int left = 0;
        int worth = 0;
        for (EraPart part : parts) {
            EraSpec spec = part.stand() ? null : EraWorkspaceView.spec(part);
            if (spec == null) continue;
            all += spec.cells() * part.layers;
            left += part.elementsLeft(spec);
            if (EraWorkspaceView.stretches(part)) worth += EraWorkspace.worth(mc.level, part);
        }
        if (all == 0) return "";
        if (left == 0 && parts.stream().allMatch(p -> p.stand() || p.emptied)) return Component.translatable("screen.modernarsenal.era.emptied").getString();
        return left == 0 ? " ✕" : left < all ? " " + left + "/" + all : worth > 0 ? " ×" + EraStock.text(worth) : "";
    }

    /** The selected part's place (mm from the node's centre) and turn (degrees), unless being typed into. */
    private void refreshFields(GuiGraphics graphics, EraNodeBlockEntity node) {
        List<EraPart> selection = EraWorkspaceView.selection(node);
        EraPart first = EraWorkspaceView.grip(node).orElse(null);
        boolean stretches = first != null && EraWorkspaceView.stretches(first);
        EraPart module = stretches && EraWorkspaceView.whole(node, selection) ? node.find(first.id).orElse(first) : first;
        EraSpec spec = stretches ? EraWorkspaceView.spec(module) : null;
        boolean resizes = first != null && EraWorkspaceView.resizes(first);
        shape.visible = divide.visible = stretches;
        copy.active = mirror.active = remove.active = first != null;
        back.active = !undo.isEmpty();
        forth.active = !redo.isEmpty();
        for (Button button : nudges) button.visible = first != null;
        for (int i = 0; i < fields.length; i++) fields[i].visible = i < 6 ? first != null : i < 9 ? resizes : stretches;
        if (getFocused() instanceof EditBox box && !box.visible) setFocused(null);
        divide.setMessage(Component.literal(stretches && module.fixed ? "☐ " : "☑ ").append(Component.translatable("screen.modernarsenal.era.button.divides")));
        int x = shape.getX(), second = divide.getX();
        if (first == null) {
            graphics.drawWordWrap(font, Component.translatable("screen.modernarsenal.era.nothing"), x, placeY + 2, right - 16, 0xB0B0B0);
        } else {
            graphics.drawString(font, Component.translatable("screen.modernarsenal.era.position"), x, placeY, 0xE0E0E0);
            graphics.drawString(font, Component.translatable("screen.modernarsenal.era.rotation"), x, turnY, 0xE0E0E0);
            String[] axes = {"X", "Y", "Z", "Y°", "X°", "Z°"};
            for (int i = 0; i < 6; i++) graphics.drawString(font, axes[i], x, fieldY(i) + 3, 0xB0B0B0);
        }
        if (resizes) graphics.drawString(font, Component.translatable("screen.modernarsenal.era.size"), second, placeY, 0xE0E0E0);
        if (spec != null) graphics.drawString(font, Component.translatable("screen.modernarsenal.era.tile_of", spec.columns(), spec.rows(),
                module.layers), second, turnY, 0xE0E0E0);
        for (int i = 0; i < (stretches ? 6 : resizes ? 3 : 0); i++) {
            graphics.drawString(font, Component.translatable("screen.modernarsenal.era.side." + i % 3), second, fieldY(i) + 3, 0xB0B0B0);
        }
        reload.active = !worn(node).isEmpty();
        takeoff.active = !removable(node).isEmpty();
        shape.setMessage(Component.translatable("screen.modernarsenal.era.button.shape." + SHAPES[stretches ? slope(module) : 0]));
        boolean apart = divides(node, selection);
        boolean merges = merged(node, selection) != null;
        join.active = apart || selection.size() > 1;
        join.setMessage(Component.translatable(merges ? "screen.modernarsenal.era.button.merge" : apart ? "screen.modernarsenal.era.button.divide" : "screen.modernarsenal.era.button.join"));
        for (int i = 0; i < fields.length; i++) {
            fields[i].setEditable(i < 6 ? first != null : i < 9 ? resizes : stretches);
            if (fields[i].isFocused()) continue;
            shown[i] = first == null || i >= 9 && !stretches ? "" : format(i < 9 ? values(first)[i]
                    : EraPreset.tile(node.getLevel().registryAccess(), module).get(i - 9) * MM);
            fields[i].setValue(shown[i]);
        }
    }

    /** Place in mm from the node's centre, yaw, pitch and roll in degrees (Y, X, Z of the node), then the size in mm. */
    private static float[] values(EraPart part) {
        Vector3f euler = part.rotation.getEulerAnglesYXZ(new Vector3f());
        return new float[] {(part.centre.x - 0.5F) * MM, (part.centre.y - 0.5F) * MM, (part.centre.z - 0.5F) * MM,
                (float) Math.toDegrees(euler.y), (float) Math.toDegrees(euler.x), (float) Math.toDegrees(euler.z),
                part.size.x * MM, part.size.y * MM, part.size.z * MM};
    }

    private static String format(float v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    /** −/+ beside a number: 1/32 block or 5°; Shift 1/4 block or 15°, Ctrl 1/256 block or 1°. */
    private void nudge(int field, int sign) {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        EraPart grip = node == null ? null : EraWorkspaceView.grip(node).orElse(null);
        if (grip == null) return;
        float step = field < 3 ? MM / (hasShiftDown() ? 4 : hasControlDown() ? 256 : 32)
                : hasShiftDown() ? 15 : hasControlDown() ? 1 : 5;
        setValue(node, field, values(grip)[field] + sign * step);
    }

    /** Puts number {@code field} of what is selected ({@link EraWorkspaceView#grip}) to {@code value}. */
    private void setValue(EraNodeBlockEntity node, int field, float value) {
        if (!Float.isFinite(value)) return;
        if (field >= 9) {
            setTile(field - 9, value / MM);
            return;
        }
        settle(node);
        EraPart first = EraWorkspaceView.grip(node).orElse(null);
        if (first == null) return;
        List<EraPart> selection = EraWorkspaceView.selection(node);
        List<EraPart> changed = new ArrayList<>();
        if (field >= 6) {
            int axis = field - 6;
            // a deeper module grows out of the armour, not into it
            boolean depth = axis == 2;
            boolean whole = EraWorkspaceView.whole(node, selection);
            for (EraPart part : whole ? List.of(first) : selection) {
                float delta = value / MM - part.size.get(axis);
                changed.addAll(EraWorkspaceView.stretched(node, first, whole ? selection : List.of(part), axis,
                        depth ? delta : delta / 2, depth ? 1 : 0));
            }
            if (changed.isEmpty()) tell(Component.translatable("screen.modernarsenal.era.unbuildable"));
            afford(node, changed);
        } else if (field < 3) {
            Vector3f shift = new Vector3f();
            shift.setComponent(field, value / MM + 0.5F - first.centre.get(field));
            for (EraPart part : selection) {
                EraPart copy = part.copy(part.id);
                copy.centre.add(shift);
                changed.add(copy);
            }
        } else {
            float[] v = values(first);
            v[field] = value;
            Quaternionf target = new Quaternionf().rotateYXZ((float) Math.toRadians(v[3]), (float) Math.toRadians(v[4]),
                    (float) Math.toRadians(v[5]));
            Quaternionf turn = new Quaternionf(target).mul(new Quaternionf(first.rotation).conjugate());
            for (EraPart part : selection) {
                EraPart copy = part.copy(part.id);
                copy.rotation.set(new Quaternionf(turn).mul(part.rotation));
                copy.centre.set(turn.transform(new Vector3f(part.centre).sub(first.centre)).add(first.centre));
                changed.add(copy);
            }
        }
        send(node, changed, List.of());
    }

    /** Sets the size the selected modules' tiles divide at; a lone tile, or those of a module that does not divide, takes it at once. */
    private void setTile(int axis, float value) {
        RegistryAccess access = Objects.requireNonNull(Minecraft.getInstance().level).registryAccess();
        build(part -> {
            Vector3f was = EraPreset.tile(access, part);
            Vector3f tile = new Vector3f(was);
            tile.setComponent(axis, value);
            EraPreset.allowed(access, part, tile);
            EraSpec spec = Objects.requireNonNull(EraWorkspaceView.spec(part));
            if (part.fixed || spec.cells() * part.layers == 1) {
                float size = tile.get(axis) * (axis == 0 ? spec.columns() : axis == 1 ? spec.rows() : part.layers);
                float grown = size - part.size.get(axis);
                part.size.setComponent(axis, size);
                if (axis == 2) part.centre.add(part.rotation.transform(new Vector3f(0, 0, grown / 2)));
            }
            if (part.fixed) return;
            part.tile.set(tile);
            EraPreset.divide(access, part);
        });
    }

    /** By the mouse while a module is stretched: its size and what it divides into. */
    private void renderStretch(GuiGraphics graphics, EraNodeBlockEntity node, int mouseX, int mouseY) {
        EraPart grip = EraWorkspaceView.stretching() ? EraWorkspaceView.grip(node).orElse(null) : null;
        if (grip == null) return;
        List<EraPart> parts = EraWorkspaceView.selection(node);
        int tiles = 0;
        for (EraPart part : parts) {
            EraSpec spec = part.stand() ? null : EraWorkspaceView.spec(part);
            if (spec != null) tiles += spec.cells() * part.layers;
        }
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("screen.modernarsenal.era.hint.size", Math.round(grip.size.x * MM),
                Math.round(grip.size.y * MM), Math.round(grip.size.z * MM)));
        EraSpec spec = parts.size() == 1 ? EraWorkspaceView.spec(grip) : null;
        if (tiles > 0) lines.add(spec == null ? Component.translatable("screen.modernarsenal.era.hint.tiles", tiles)
                : Component.translatable("screen.modernarsenal.era.hint.grid", spec.columns(), spec.rows(), grip.layers,
                Math.round(grip.size.x * MM / spec.columns()), Math.round(grip.size.y * MM / spec.rows()),
                Math.round(grip.size.z * MM / grip.layers)));
        if (EraWorkspaceView.blocked) lines.add(Component.translatable("screen.modernarsenal.era.hint.limit").withStyle(ChatFormatting.RED));
        graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
    }

    /** What the mouse is over in the world: the ghost of a new part, a gizmo handle or a part. */
    private void aim(double mouseX, double mouseY) {
        EraWorkspaceView.ghosts = List.of();
        EraWorkspaceView.hovered = null;
        EraWorkspaceView.outlined = List.of();
        EraWorkspaceView.hotAxis = -1;
        EraNodeBlockEntity node = EraWorkspaceView.node();
        Minecraft mc = Minecraft.getInstance();
        if (node == null || mc.level == null || !inView(mouseX) || EraWorkspaceView.dragging()) return;
        Vec3 from = EraWorkspaceView.cameraPos();
        Vec3 dir = EraWorkspaceView.ray(mouseX, mouseY);
        if (picked >= 0 && picked < palette.size()) {
            ItemStack stack = palette.get(picked).stack;
            if (stack.getItem() instanceof EraPartItem item) {
                EraPlacement.Place place = EraPlacement.place(mc.level, from, dir, 64, stack, item);
                if (place != null && place.node() == node) EraWorkspaceView.ghosts = List.of(place.part());
            }
            return;
        }
        EraWorkspaceView.hotAxis = EraWorkspaceView.handleAt(from, dir);
        EraHits.pick(mc.level, from, from.add(dir.scale(64)), 0, false).filter(p -> p.node() == node)
                .ifPresent(p -> {
                    EraWorkspaceView.hovered = p.part().id;
                    EraWorkspaceView.hoveredCell = EraWorkspaceView.pieceAt(p);
                });
    }

    private boolean inView(double mouseX) {
        return mouseX >= LEFT && mouseX < width - right;
    }

    /** The parts the player can add: everything in creative, else what the inventory holds; stands are free. */
    private void refreshPalette() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        List<Entry> fresh = new ArrayList<>();
        if (player.getAbilities().instabuild) {
            for (EraCellItem cell : ArmorRegistries.cells()) fresh.add(new Entry(new ItemStack(cell), -1));
        } else {
            for (ItemStack stack : player.getInventory().items) {
                if (!(stack.getItem() instanceof EraPartItem) || stack.getItem() instanceof EraStandItem) continue;
                int same = -1;
                for (int i = 0; i < fresh.size(); i++) if (sameKind(fresh.get(i).stack, stack)) same = i;
                if (same < 0) fresh.add(new Entry(stack, stack.getCount()));
                else fresh.set(same, new Entry(fresh.get(same).stack, fresh.get(same).count + stack.getCount()));
            }
        }
        for (EraStandItem stand : ArmorRegistries.stands()) fresh.add(new Entry(new ItemStack(stand), -1));
        if (picked >= fresh.size()) picked = -1;
        palette.clear();
        palette.addAll(fresh);
    }

    private static boolean sameKind(ItemStack a, ItemStack b) {
        return a.getItem() == b.getItem() && a.getItem() instanceof EraPartItem item
                && Objects.equals(item.preset(a), item.preset(b));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (choosing) {
            choose(mouseX, mouseY);
            return true;
        }
        if (getFocused() instanceof EditBox box && !box.isMouseOver(mouseX, mouseY)) {
            commit(box);
            setFocused(null);
        }
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        setFocused(null);
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (node == null || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        if (mouseX < LEFT) {
            int row = (int) ((mouseY - 20) / ROW);
            if (mouseY >= 20 && row < palette.size()) {
                picked = row == picked ? -1 : row;
            }
            return true;
        }
        if (mouseX >= width - right) {
            int row = (int) ((mouseY - 20) / line);
            if (mouseY >= 20 && row < rows() && scroll + row < lines(node).size()) {
                Row line = lines(node).get(scroll + row);
                EraPart part = line.first();
                UUID id = part.id;
                picked = -1;
                EraWorkspaceView.ghosts = List.of();
                pick(node, line, mouseX < width - right + 16);
                boolean twice = line.key == null && id.equals(lastClicked) && Util.getMillis() - lastClick < 300;
                if (twice) node.find(id).ifPresent(p -> EraWorkspaceView.target = EraWorkspaceView.vec(p.centre));
                lastClicked = id;
                lastClick = Util.getMillis();
            }
            return true;
        }
        aim(mouseX, mouseY);
        if (picked >= 0) {
            if (!EraWorkspaceView.ghosts.isEmpty()) {
                afford(node, EraWorkspaceView.ghosts);
                send(node, EraWorkspaceView.ghosts, List.of());
            }
            return true;
        }
        if (EraWorkspaceView.hotAxis >= 0) {
            press = new Press(mouseX, mouseY, EraWorkspaceView.hotAxis, EraWorkspaceView.hovered, EraWorkspaceView.hoveredCell);
            return true;
        }
        EraPart hit = EraWorkspaceView.hovered == null ? null : node.find(EraWorkspaceView.hovered).orElse(null);
        if (hit != null && !hasShiftDown() && !hasControlDown() && EraWorkspaceView.onSelected(node, EraWorkspaceView.cameraPos(),
                EraWorkspaceView.ray(mouseX, mouseY))) {
            press = new Press(mouseX, mouseY, -1, hit.id, EraWorkspaceView.hoveredCell);
        } else if (hit != null) select(node, hit, EraWorkspaceView.hoveredCell);
        else if (!hasShiftDown() && !hasControlDown()) {
            EraWorkspaceView.selected.clear();
            EraWorkspaceView.depth = 0;
        }
        return true;
    }

    /** A click in the list selects what the line stands for; its arrow or a second click opens it. Ctrl and Shift work as in the view. */
    private void pick(EraNodeBlockEntity node, Row line, boolean arrow) {
        Set<UUID> selected = EraWorkspaceView.selected;
        List<UUID> ids = line.parts.stream().map(p -> p.id).toList();
        boolean plain = !hasShiftDown() && !hasControlDown();
        if (plain && line.key != null && (arrow || selected.size() == ids.size() && selected.containsAll(ids))) {
            if (!open.remove(line.key)) open.add(line.key);
            return;
        }
        if (hasShiftDown() && !selected.isEmpty()) {
            EraWorkspaceView.depth = line.depth;
            UUID id = ids.getFirst(), source = EraWorkspaceView.source(node, id);
            node.find(source).ifPresent(part -> EraWorkspaceView.range(node, part, source.equals(id) ? -1 : line.number - 1));
            return;
        }
        if (plain) selected.clear();
        EraWorkspaceView.depth = line.depth;
        toggle(node, ids);
    }

    /** Adds the ids to the selection, or takes them out if all are in it; a module and its own tiles are never both in. */
    private static void toggle(EraNodeBlockEntity node, List<UUID> ids) {
        Set<UUID> selected = EraWorkspaceView.selected;
        if (selected.containsAll(ids)) {
            ids.forEach(selected::remove);
            return;
        }
        ids.forEach(id -> selected.remove(EraWorkspaceView.source(node, id)));
        selected.removeIf(id -> ids.contains(EraWorkspaceView.source(node, id)));
        selected.addAll(ids);
    }

    /**
     * Click: the outermost group the part is in, clicked again the group within it, and so on to the part and its tile.
     * Ctrl + click adds or takes out one, Shift + click selects from the first selected to this one.
     */
    private static void select(EraNodeBlockEntity node, EraPart part, int cell) {
        Set<UUID> selected = EraWorkspaceView.selected;
        EraWorkspaceView.selection(node);
        if (hasShiftDown() && !selected.isEmpty()) {
            EraWorkspaceView.range(node, part, cell);
        } else if (hasControlDown()) {
            boolean tiles = selected.stream().anyMatch(id -> !EraWorkspaceView.source(node, id).equals(id));
            int own = part.groups.size();
            toggle(node, EraWorkspaceView.level(node, part, tiles ? own + 1 : Math.min(EraWorkspaceView.depth, own), cell));
        } else {
            EraWorkspaceView.depth = EraWorkspaceView.next(node, part);
            List<UUID> next = EraWorkspaceView.level(node, part, EraWorkspaceView.depth, cell);
            selected.clear();
            selected.addAll(next);
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && press != null && node != null) {
            if (Math.hypot(mouseX - press.x, mouseY - press.y) < GRAB) return true;
            settle(node);
            Vec3 from = EraWorkspaceView.cameraPos(), dir = EraWorkspaceView.ray(press.x, press.y);
            if (press.axis >= 0) EraWorkspaceView.startDrag(press.axis, from, dir);
            else EraWorkspaceView.carry(from, dir);
            press = null;
            if (!EraWorkspaceView.dragging() && !split.isEmpty()) send(node, List.of(), List.of());
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && EraWorkspaceView.dragging()) {
            EraWorkspaceView.updateDrag(EraWorkspaceView.cameraPos(), EraWorkspaceView.ray(mouseX, mouseY),
                    hasControlDown(), hasShiftDown());
        } else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && !hasShiftDown()) {
            EraWorkspaceView.yaw += (float) dx * 0.5F;
            EraWorkspaceView.pitch = Math.clamp(EraWorkspaceView.pitch + (float) dy * 0.5F, -89, 89);
        } else if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            pan(dx, dy);
        } else {
            return super.mouseDragged(mouseX, mouseY, button, dx, dy);
        }
        return true;
    }

    private static void pan(double dx, double dy) {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (node == null) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        double scale = EraWorkspaceView.distance * 0.0025;
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        Vec3 shift = new Vec3(left.x * dx + up.x * dy, left.y * dx + up.y * dy, left.z * dx + up.z * dy).scale(scale);
        EraWorkspaceView.target = EraWorkspaceView.target.add(node.normalToLocal(shift));
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && press != null) {
            Press click = press;
            press = null;
            if (node != null && click.part != null) node.find(click.part).ifPresent(part -> select(node, part, click.cell));
            return true;
        }
        int cost = node == null ? 0 : EraWorkspaceView.dragCost(node);
        Map<UUID, EraPart> before = button == GLFW.GLFW_MOUSE_BUTTON_LEFT ? EraWorkspaceView.endDrag() : null;
        if (node != null && before != null) {
            List<EraPart> moved = new ArrayList<>();
            if (cost > 0) before.values().stream().filter(p -> !p.stand()).findFirst().ifPresent(p -> afford(p, cost));
            for (UUID id : before.keySet()) node.find(id).ifPresent(part -> moved.add(part.copy(id)));
            List<EraPart> was = node.parts().stream().map(p -> before.getOrDefault(p.id, p).copy(p.id)).toList();
            send(node, moved, List.of(), was);
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= width - right) scroll -= (int) Math.signum(scrollY) * 3;
        else if (inView(mouseX)) EraWorkspaceView.distance = Math.clamp(EraWorkspaceView.distance * Math.pow(0.88, scrollY), 1.5, 32);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (getFocused() instanceof EditBox box) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commit(box);
                setFocused(null);
                return true;
            }
            if (key == GLFW.GLFW_KEY_TAB) commit(box);
            if (key != GLFW.GLFW_KEY_ESCAPE) return super.keyPressed(key, scanCode, modifiers);
            setFocused(null);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && choosing) {
            choosing = false;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && picked >= 0) {
            picked = -1;
            return true;
        }
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (key == GLFW.GLFW_KEY_ESCAPE && node != null && EraWorkspaceView.depth > 0 && !EraWorkspaceView.selected.isEmpty()
                && !EraWorkspaceView.dragging()) {
            UUID one = EraWorkspaceView.selected.iterator().next();
            UUID first = EraWorkspaceView.source(node, one);
            boolean piece = !first.equals(one);
            int was = piece ? 0 : EraWorkspaceView.selected.size();
            EraWorkspaceView.selected.clear();
            node.find(first).ifPresent(p -> {
                int now = piece ? p.groups.size() + 1 : Math.min(EraWorkspaceView.depth, p.groups.size());
                List<UUID> out;
                do out = EraWorkspaceView.level(node, p, --now, -1);
                while (now > 0 && out.size() == was);
                EraWorkspaceView.depth = now;
                EraWorkspaceView.selected.addAll(out);
            });
            return true;
        }
        if (node == null || EraWorkspaceView.dragging()) return super.keyPressed(key, scanCode, modifiers);
        boolean ctrl = hasControlDown();
        switch (key) {
            case GLFW.GLFW_KEY_G -> {
                if (ctrl) join();
                else EraWorkspaceView.tool = EraWorkspaceView.Tool.MOVE;
            }
            case GLFW.GLFW_KEY_R -> EraWorkspaceView.tool = EraWorkspaceView.Tool.ROTATE;
            case GLFW.GLFW_KEY_S -> EraWorkspaceView.tool = EraWorkspaceView.Tool.STRETCH;
            case GLFW.GLFW_KEY_T -> EraWorkspaceView.nodeFrame = !EraWorkspaceView.nodeFrame;
            case GLFW.GLFW_KEY_F -> {
                List<EraPart> selection = EraWorkspaceView.selection(node);
                if (!selection.isEmpty()) EraWorkspaceView.target = EraWorkspaceView.vec(selection.getFirst().centre);
            }
            case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_X -> {
                if (ctrl && key == GLFW.GLFW_KEY_X) copy(node);
                removeSelection();
            }
            case GLFW.GLFW_KEY_C -> {
                if (!ctrl) return super.keyPressed(key, scanCode, modifiers);
                copy(node);
            }
            case GLFW.GLFW_KEY_V -> {
                if (!ctrl) return super.keyPressed(key, scanCode, modifiers);
                paste(node);
            }
            case GLFW.GLFW_KEY_M -> mirrorSelection();
            case GLFW.GLFW_KEY_P -> paint(hasShiftDown());
            case GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_3, GLFW.GLFW_KEY_4, GLFW.GLFW_KEY_5, GLFW.GLFW_KEY_6,
                 GLFW.GLFW_KEY_7, GLFW.GLFW_KEY_8, GLFW.GLFW_KEY_9 -> hotbar(key - GLFW.GLFW_KEY_1);
            case GLFW.GLFW_KEY_D -> {
                if (!ctrl) return super.keyPressed(key, scanCode, modifiers);
                duplicate();
            }
            case GLFW.GLFW_KEY_A -> {
                if (!ctrl) return super.keyPressed(key, scanCode, modifiers);
                EraWorkspaceView.selected.clear();
                EraWorkspaceView.depth = 0;
                node.parts().forEach(p -> EraWorkspaceView.selected.add(p.id));
            }
            case GLFW.GLFW_KEY_Z -> {
                if (!ctrl) return super.keyPressed(key, scanCode, modifiers);
                if (hasShiftDown()) step(redo, undo);
                else step(undo, redo);
            }
            case GLFW.GLFW_KEY_Y -> {
                if (!ctrl) return super.keyPressed(key, scanCode, modifiers);
                step(redo, undo);
            }
            default -> {
                return super.keyPressed(key, scanCode, modifiers);
            }
        }
        return true;
    }

    /** Takes the number typed into a field, if it was changed. */
    private void commit(EditBox box) {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        for (int i = 0; i < fields.length; i++) {
            if (fields[i] == box && node != null && !box.getValue().equals(shown[i])) setValue(node, i, parse(box.getValue()));
        }
    }

    private static float parse(String text) {
        try {
            return Float.parseFloat(text.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return Float.NaN;
        }
    }

    /** The block in hand that can cover a part, the main hand first. */
    private static @Nullable BlockState held() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        LocalPlayer player = Minecraft.getInstance().player;
        if (node == null || player == null) return null;
        for (InteractionHand hand : InteractionHand.values()) {
            BlockState state = CoverBlock.of(player.getItemInHand(hand), node.getLevel(), node.getBlockPos(), null);
            if (state != null) return state;
        }
        return null;
    }

    /** Picks a hotbar slot, as the number keys do out of the workspace, to take another block in hand. */
    private static void hotbar(int slot) {
        chosen = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null || mc.player.getInventory().selected == slot) return;
        mc.player.getInventory().selected = slot;
        mc.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
    }

    /**
     * Covers the selection with the block in hand, or every part when nothing is selected, in one go; {@code clear}
     * takes the cover off. It is a look only: the block stays in hand.
     */
    private void paint(boolean clear) {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        BlockState filling = clear ? null : filling();
        if (node == null || !clear && filling == null) return;
        settle(node);
        List<EraPart> selection = EraWorkspaceView.selection(node);
        List<EraPart> parts = selection.isEmpty() ? node.parts() : selection;
        // covered with it already: turned one step on, as by a click from outside
        boolean turn = !clear && !parts.isEmpty() && parts.stream().allMatch(p -> p.material != null && p.material.is(filling.getBlock()));
        BlockState material = turn ? CoverBlock.turned(Objects.requireNonNull(parts.getFirst().material)) : filling;
        List<EraPart> changed = parts.stream()
                .filter(p -> clear ? p.material != null : turn || p.material == null || !p.material.is(material.getBlock()))
                .map(p -> {
                    EraPart copy = p.copy(p.id);
                    copy.material = material;
                    return copy;
                }).toList();
        if (!changed.isEmpty() || !split.isEmpty()) send(node, changed, List.of());
    }

    /** Rebuilds every module of the selection that is made of cells; ones that cannot be built so stay. */
    private void build(Consumer<EraPart> change) {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        Minecraft mc = Minecraft.getInstance();
        if (node == null || mc.level == null) return;
        settle(node);
        List<EraPart> changed = new ArrayList<>();
        for (EraPart part : EraWorkspaceView.selection(node)) {
            if (!EraWorkspaceView.stretches(part)) continue;
            EraPart copy = part.copy(part.id);
            change.accept(copy);
            if (EraPreset.buildable(mc.level.registryAccess(), copy)) changed.add(copy);
            else tell(Component.translatable("screen.modernarsenal.era.unbuildable"));
        }
        afford(node, changed);
        if (!changed.isEmpty() || !split.isEmpty()) send(node, changed, List.of());
    }

    private void tell(Component text) {
        notice = text;
        noticed = Util.getMillis();
    }

    /** Says so when the elements for the changed or new parts are short: the server will not build them then. */
    private void afford(EraNodeBlockEntity node, List<EraPart> parts) {
        if (node.getLevel() == null) return;
        Map<ResourceLocation, Integer> costs = new HashMap<>();
        Map<ResourceLocation, EraPart> kinds = new HashMap<>();
        for (EraPart part : parts) {
            if (part.preset == null) continue;
            int was = node.find(part.id).map(p -> EraWorkspace.worth(node.getLevel(), p)).orElse(0);
            costs.merge(part.preset, EraWorkspace.worth(node.getLevel(), part) - was, Integer::sum);
            kinds.put(part.preset, part);
        }
        costs.forEach((preset, cost) -> afford(kinds.get(preset), cost));
    }

    private void afford(EraPart like, int cost) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (cost <= 0 || player == null || player.getAbilities().instabuild) return;
        int have = EraStock.have(player, s -> EraWorkspace.makes(s, like), like.preset);
        if (cost > have) tell(Component.translatable("screen.modernarsenal.era.short", EraStock.text(cost), EraStock.text(have)));
    }

    /** Makes the selected cells parts of their own before a change to them; the next {@link #send} tells the server. */
    private void settle(EraNodeBlockEntity node) {
        List<EraPart> was = snapshot(node);
        List<UUID> fresh = EraWorkspaceView.settle(node);
        if (fresh.isEmpty()) return;
        if (unsplit == null) unsplit = was;
        split.addAll(fresh);
    }

    private static List<EraPart> snapshot(EraNodeBlockEntity node) {
        return node.parts().stream().map(p -> p.copy(p.id)).toList();
    }

    /** Whether the selection comes apart: one whole union, or one module of several cells. */
    private static boolean divides(EraNodeBlockEntity node, List<EraPart> selection) {
        if (selection.size() != 1) return EraWorkspaceView.whole(node, selection);
        EraPart only = selection.getFirst();
        return EraWorkspaceView.pieces(only) > 1;
    }

    /** One module in place of alike ones that fill a grid side by side, as worn as they are; null if they do not. */
    private static @Nullable EraPart merged(EraNodeBlockEntity node, List<EraPart> parts) {
        if (parts.size() < 2 || parts.size() > EraCells.MAX || node.getLevel() == null) return null;
        RegistryAccess access = node.getLevel().registryAccess();
        EraPart first = parts.getFirst();
        Vector3f min = new Vector3f(Float.MAX_VALUE);
        Vector3f max = new Vector3f(-Float.MAX_VALUE);
        for (EraPart part : parts) {
            if (!EraWorkspaceView.stretches(part) || node.find(part.id).isEmpty() || !Objects.equals(part.preset, first.preset)
                    || part.slopeX != 0 || part.slopeY != 0 || part.layers != first.layers || !part.size.equals(first.size, FLUSH)
                    || Math.abs(part.rotation.dot(first.rotation)) < 0.99999F) return null;
            Vector3f place = first.rotation.transformInverse(new Vector3f(part.centre));
            min.min(place);
            max.max(place);
        }
        int columns = Math.round((max.x - min.x) / first.size.x) + 1;
        int rows = Math.round((max.y - min.y) / first.size.y) + 1;
        int stack = Math.round((max.z - min.z) / first.size.z) + 1;
        if (columns * rows * stack != parts.size()) return null;
        EraPart[] grid = new EraPart[parts.size()];
        for (EraPart part : parts) {
            Vector3f place = first.rotation.transformInverse(new Vector3f(part.centre)).sub(min).div(first.size);
            int column = Math.round(place.x), row = Math.round(place.y), layer = Math.round(place.z);
            if (Math.abs(place.x - column) * first.size.x > FLUSH || Math.abs(place.y - row) * first.size.y > FLUSH
                    || Math.abs(place.z - layer) * first.size.z > FLUSH) return null;
            grid[(layer * rows + row) * columns + column] = part;
        }
        for (EraPart part : grid) if (part == null) return null;
        EraPart one = first.copy(UUID.randomUUID());
        UUID all = EraWorkspaceView.group(node, parts);
        List<UUID> common = common(parts);
        one.groups = all == null ? common : common.subList(0, common.indexOf(all));
        one.joined = 1;
        one.centre.set(first.rotation.transform(new Vector3f(min).add(max).mul(0.5F)));
        one.size.set(first.size.x * columns, first.size.y * rows, first.size.z * stack);
        one.layers = first.layers * stack;
        EraSpec tiled = Objects.requireNonNull(EraWorkspaceView.spec(first));
        if (first.fixed) {
            one.columns = tiled.columns() * columns;
            one.rows = tiled.rows() * rows;
        } else {
            one.tile.set(EraPreset.tile(access, first));
            // tiles stay as they are even where larger ones would do
            if (EraSpec.tiles(one.size.x, one.tile.x) != tiled.columns() * columns) one.tile.x = first.size.x / tiled.columns();
            if (EraSpec.tiles(one.size.y, one.tile.y) != tiled.rows() * rows) one.tile.y = first.size.y / tiled.rows();
            if (EraSpec.tiles(one.size.z, one.tile.z) != one.layers) one.tile.z = first.size.z / first.layers;
            one.columns = one.rows = 0;
        }
        one.spent = 0;
        if (!EraPreset.buildable(access, one)) return null;
        EraSpec spec = Objects.requireNonNull(EraWorkspaceView.spec(one));
        for (int cell = 0; cell < spec.cells(); cell++) {
            int column = cell % spec.columns(), row = cell / spec.columns();
            int left = 0;
            for (int layer = 0; layer < stack; layer++) {
                EraPart part = grid[(layer * rows + row / tiled.rows()) * columns + column / tiled.columns()];
                left += part.layersLeft(row % tiled.rows() * tiled.columns() + column % tiled.columns(), tiled);
                one.damage = Math.max(one.damage, part.damage);
            }
            one.spent = EraCells.spend(one.spent, cell, spec.cells(), one.layers, one.layers - left);
        }
        return one;
    }

    /** Puts one module in place of the selected ones; not when the elements for the rounding are short. */
    private void merge(EraNodeBlockEntity node, EraPart one, List<EraPart> parts) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || node.getLevel() == null) return;
        int cost = EraWorkspace.worth(node.getLevel(), one);
        for (EraPart part : parts) cost -= EraWorkspace.worth(node.getLevel(), part);
        if (!player.getAbilities().instabuild && cost > EraStock.have(player, s -> EraWorkspace.makes(s, one), one.preset)) {
            afford(one, cost);
            return;
        }
        send(node, List.of(one), parts.stream().map(p -> p.id).toList());
        EraWorkspaceView.selected.clear();
        EraWorkspaceView.selected.add(one.id);
        EraWorkspaceView.depth = one.groups.size();
    }

    /** Merges the selection into one module if it can be; else joins it into one union, or takes a union or a module apart into free pieces. */
    private void join() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (node == null) return;
        List<EraPart> selection = EraWorkspaceView.selection(node);
        EraPart one = merged(node, selection);
        if (one != null) {
            merge(node, one, selection);
            return;
        }
        boolean apart = divides(node, selection);
        if (!apart && selection.size() < 2) return;
        UUID gone = EraWorkspaceView.group(node, selection);
        if (selection.size() == 1) {
            EraPart only = selection.getFirst();
            gone = only.id;
            int cells = EraWorkspaceView.pieces(only);
            EraWorkspaceView.selected.clear();
            for (int cell = 0; cell < cells; cell++) EraWorkspaceView.selected.add(EraWorkspaceView.piece(only, cell));
        }
        settle(node);
        List<EraPart> parts = EraWorkspaceView.selection(node);
        List<UUID> common = common(parts);
        Set<UUID> ids = parts.stream().map(p -> p.id).collect(Collectors.toSet());
        UUID group = UUID.randomUUID();
        List<EraPart> changed = new ArrayList<>();
        for (EraPart part : parts) {
            EraPart copy = part.copy(part.id);
            copy.groups = new ArrayList<>(part.groups);
            if (apart) copy.groups.remove(gone);
            else {
                // a group taken only in part stays behind, a whole one goes into the new one
                copy.groups.removeIf(g -> !common.contains(g)
                        && !node.parts().stream().filter(p -> p.groups.contains(g)).allMatch(p -> ids.contains(p.id)));
                copy.groups.add(common.size(), group);
            }
            changed.add(copy);
        }
        EraWorkspaceView.depth = apart ? Math.max(0, common.indexOf(gone)) : common.size();
        send(node, changed, List.of());
    }

    /** The groups all the parts are in, the outermost first. */
    private static List<UUID> common(List<EraPart> parts) {
        return parts.getFirst().groups.stream().filter(g -> parts.stream().allMatch(p -> p.groups.contains(g))).toList();
    }

    /** Modules to take the elements out of: those of the selection, or of the whole node when nothing is selected. */
    private static List<EraPart> removable(EraNodeBlockEntity node) {
        List<EraPart> selection = EraWorkspaceView.selection(node);
        return (selection.isEmpty() ? node.parts() : selection).stream()
                .filter(p -> !p.stand() && !p.dead(EraWorkspaceView.spec(p))).toList();
    }

    private void takeOff() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (node == null || removable(node).isEmpty()) return;
        settle(node);
        List<UUID> ids = removable(node).stream().map(p -> p.id).toList();
        if (!split.isEmpty()) remember(snapshot(node));
        for (int from = 0; from < ids.size(); from += EraEditPacket.MAX) {
            PacketDistributor.sendToServer(EraEditPacket.take(node.getBlockPos(),
                    ids.subList(from, Math.min(from + EraEditPacket.MAX, ids.size())), from == 0 ? List.copyOf(split) : List.of()));
        }
        split.clear();
    }

    /** Modules to reload: the worn ones of the selection, or of the whole node when nothing is selected. */
    private static List<EraPart> worn(EraNodeBlockEntity node) {
        List<UUID> selection = EraWorkspaceView.selected.stream().map(id -> EraWorkspaceView.source(node, id)).toList();
        return node.parts().stream().filter(p -> !p.stand() && (selection.isEmpty() || selection.contains(p.id)))
                .filter(p -> p.spent != 0 || p.damage > 0).limit(EraEditPacket.MAX).toList();
    }

    private void reloadSelection() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (node == null) return;
        List<UUID> spent = worn(node).stream().map(p -> p.id).toList();
        if (!spent.isEmpty()) PacketDistributor.sendToServer(EraEditPacket.reload(node.getBlockPos(), spent));
    }

    private void removeSelection() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (node == null) return;
        settle(node);
        List<EraPart> selection = EraWorkspaceView.selection(node);
        if (!selection.isEmpty()) send(node, List.of(), selection.stream().map(p -> p.id).toList());
    }

    /** A copy of the selection beside it, one module's length along the first one. */
    private void duplicate() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (node == null) return;
        List<EraPart> selection = EraWorkspaceView.selection(node);
        if (selection.isEmpty()) return;
        EraPart first = EraWorkspaceView.grip(node).orElseThrow();
        Vector3f step = first.rotation.transform(new Vector3f(first.size.x, 0, 0));
        copies(node, selection, part -> {
            part.centre.add(step);
            return part;
        });
    }

    private void mirrorSelection() {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        if (node == null) return;
        List<EraPart> selection = EraWorkspaceView.selection(node);
        if (!selection.isEmpty()) copies(node, selection, mirror(node));
    }

    /** Adds a copy of each part, changed by {@code change}, and selects the copies. */
    private void copies(EraNodeBlockEntity node, List<EraPart> parts, UnaryOperator<EraPart> change) {
        add(node, fresh(parts, change));
    }

    /** New whole parts like {@code parts}; joined ones stay joined among themselves, not with the first ones. */
    private static List<EraPart> fresh(List<EraPart> parts, UnaryOperator<EraPart> change) {
        Map<UUID, UUID> groups = new HashMap<>();
        // of the groups around them all only the innermost is copied
        int outer = parts.isEmpty() ? 0 : Math.max(0, common(parts).size() - 1);
        List<EraPart> made = parts.stream().map(p -> change.apply(p.copy(UUID.randomUUID()))).toList();
        for (EraPart part : made) {
            part.spent = 0;
            part.damage = 0;
            part.emptied = false;
            part.groups = made.size() == 1 ? List.of() : part.groups.stream().skip(outer)
                    .map(g -> groups.computeIfAbsent(g, k -> UUID.randomUUID())).toList();
        }
        return made;
    }

    /** Puts new parts on the node and selects them; none of them if the player cannot pay for all. */
    private boolean add(EraNodeBlockEntity node, List<EraPart> made) {
        for (Need need : needs(made)) {
            if (!need.isShort()) continue;
            tell(Component.literal(need.name + ": ").append(Component.translatable("screen.modernarsenal.era.short",
                    EraStock.text(need.cost), EraStock.text(need.have))));
            return false;
        }
        send(node, made, List.of());
        EraWorkspaceView.selected.clear();
        EraWorkspaceView.depth = 0;
        made.forEach(p -> EraWorkspaceView.selected.add(p.id));
        return true;
    }

    /** What new parts of one item cost, in units, and how many the player has. */
    private record Need(String name, int cost, int have) {

        boolean isShort() {
            return cost > have;
        }
    }

    /** The cost of new parts by item; nothing for a creative player. */
    private static List<Need> needs(List<EraPart> made) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || player.getAbilities().instabuild) return List.of();
        Map<Object, List<EraPart>> kinds = new LinkedHashMap<>();
        for (EraPart part : made) {
            if (part.stand()) continue;
            kinds.computeIfAbsent(part.preset != null ? part.preset : EraWorkspace.item(part).getItem(), k -> new ArrayList<>()).add(part);
        }
        return kinds.values().stream().map(parts -> {
            EraPart like = parts.getFirst();
            return new Need(name(like, true), parts.stream().mapToInt(p -> EraWorkspace.worth(mc.level, p)).sum(),
                    EraStock.have(player, s -> EraWorkspace.makes(s, like), like.preset));
        }).toList();
    }

    /** Takes the selection to the clipboard; what is pasted is whole, however worn the parts were. */
    private void copy(EraNodeBlockEntity node) {
        List<EraPart> selection = EraWorkspaceView.selection(node);
        if (selection.isEmpty()) return;
        clipboard = fresh(selection, UnaryOperator.identity());
        tell(Component.translatable("screen.modernarsenal.era.copied", clipboard.size()).withStyle(ChatFormatting.GREEN));
    }

    /** Adds what was copied in the very place it was copied from and selects it, to be moved from there. */
    private void paste(EraNodeBlockEntity node) {
        if (clipboard.isEmpty()) {
            tell(Component.translatable("screen.modernarsenal.era.clipboard_empty"));
            return;
        }
        picked = -1;
        if (add(node, fresh(clipboard, UnaryOperator.identity()))) {
            tell(Component.translatable("screen.modernarsenal.era.pasted").withStyle(ChatFormatting.GREEN));
        }
    }

    /**
     * Mirrors a part across the node's centre plane that runs away from the camera (left and right on the screen).
     * The part's own y flips too, so the turn stays proper and a wedge keeps its slope.
     */
    private static UnaryOperator<EraPart> mirror(EraNodeBlockEntity node) {
        Vector3f left = Minecraft.getInstance().gameRenderer.getMainCamera().getLeftVector();
        Vec3 l = node.normalToLocal(new Vec3(left.x, left.y, left.z));
        int axis = Math.abs(l.x) >= Math.abs(l.z) ? 0 : 2;
        Matrix3f flip = new Matrix3f().scaling(axis == 0 ? -1 : 1, 1, axis == 2 ? -1 : 1);
        return part -> {
            part.centre.setComponent(axis, 1 - part.centre.get(axis));
            Matrix3f m = new Matrix3f(flip).mul(part.rotation.get(new Matrix3f())).mul(new Matrix3f().scaling(1, -1, 1));
            part.rotation.set(new Quaternionf().setFromNormalized(m));
            part.slopeY = -part.slopeY;
            return part;
        };
    }

    /** Puts the node back to the last state of {@code from}, keeping the present one in {@code to}. */
    private void step(Deque<List<EraPart>> from, Deque<List<EraPart>> to) {
        EraNodeBlockEntity node = EraWorkspaceView.node();
        List<EraPart> was = node == null ? null : from.pollFirst();
        if (was == null) return;
        to.addFirst(snapshot(node));
        List<EraPart> back = new ArrayList<>();
        for (EraPart part : was) {
            Optional<EraPart> now = node.find(part.id);
            if (now.isEmpty() || !now.get().centre.equals(part.centre) || !now.get().rotation.equals(part.rotation)
                    || !Objects.equals(now.get().material, part.material) || now.get().apart != part.apart || !now.get().groups.equals(part.groups)
                    || !now.get().sameBuild(part)) {
                back.add(part);
            }
        }
        List<UUID> gone = node.parts().stream().map(p -> p.id).filter(id -> was.stream().noneMatch(p -> p.id.equals(id)))
                .toList();
        PacketDistributor.sendToServer(EraEditPacket.of(node.getBlockPos(), back, gone, List.of()));
    }

    /** Sends a batch, keeping the parts as they are for undo. */
    private void send(EraNodeBlockEntity node, List<EraPart> parts, List<UUID> removed) {
        send(node, parts, removed, snapshot(node));
    }

    private void send(EraNodeBlockEntity node, List<EraPart> parts, List<UUID> removed, List<EraPart> was) {
        remember(was);
        PacketDistributor.sendToServer(EraEditPacket.of(node.getBlockPos(),
                parts.subList(0, Math.min(EraEditPacket.MAX, parts.size())), removed, List.copyOf(split)));
        for (int from = EraEditPacket.MAX; from < parts.size(); from += EraEditPacket.MAX) {
            PacketDistributor.sendToServer(EraEditPacket.of(node.getBlockPos(),
                    parts.subList(from, Math.min(from + EraEditPacket.MAX, parts.size())), List.of(), List.of()));
        }
        split.clear();
    }

    /** Keeps the node as it was, before any modules split for this edit, for undo. */
    private void remember(List<EraPart> was) {
        undo.addFirst(unsplit == null ? was : unsplit);
        while (undo.size() > UNDO) undo.removeLast();
        redo.clear();
        unsplit = null;
    }
}

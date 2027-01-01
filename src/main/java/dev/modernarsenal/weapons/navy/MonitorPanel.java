package dev.modernarsenal.weapons.navy;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Monitors side by side on one wall make one screen, the largest rectangles first. */
final class MonitorPanel {

    /** Blocks along each side of a screen, and the most monitors looked at. */
    private static final int MOST = 8, CROWD = 160;

    private record Cell(int x, int y) {}

    private record Rect(int x, int y, int wide, int high) {}

    /** Divides anew the wall this monitor is on. */
    static void refresh(Level level, MonitorBlockEntity start) {
        Map<Cell, MonitorBlockEntity> wall = wall(level, start);
        while (!wall.isEmpty()) {
            Rect best = null;
            for (Cell from : wall.keySet()) best = larger(best, largest(wall, from));
            List<MonitorBlockEntity> members = new ArrayList<>();
            for (int y = 0; y < best.high; y++) for (int x = 0; x < best.wide; x++) members.add(wall.remove(new Cell(best.x + x, best.y + y)));
            MonitorBlockEntity.join(members, best.wide, best.high);
        }
    }

    private static Map<Cell, MonitorBlockEntity> wall(Level level, MonitorBlockEntity start) {
        Map<Cell, MonitorBlockEntity> wall = new HashMap<>();
        Direction right = start.right();
        Deque<Cell> next = new ArrayDeque<>(List.of(new Cell(0, 0)));
        while (!next.isEmpty() && wall.size() < CROWD) {
            Cell cell = next.poll();
            BlockPos pos = start.getBlockPos().relative(right, cell.x).above(cell.y);
            if (wall.containsKey(cell) || !level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor)
                    || monitor != start && !monitor.alignedWith(start)) continue;
            wall.put(cell, monitor);
            if (start.flatTowards(right)) {
                next.add(new Cell(cell.x + 1, cell.y));
                next.add(new Cell(cell.x - 1, cell.y));
            }
            if (start.flatTowards(Direction.UP)) {
                next.add(new Cell(cell.x, cell.y + 1));
                next.add(new Cell(cell.x, cell.y - 1));
            }
        }
        return wall;
    }

    /** With its lower left corner here. */
    private static Rect largest(Map<Cell, MonitorBlockEntity> wall, Cell from) {
        Rect best = null;
        int wide = MOST;
        for (int high = 1; high <= MOST; high++) {
            int row = 0;
            while (row < wide && wall.containsKey(new Cell(from.x + row, from.y + high - 1))) row++;
            if (row == 0) break;
            wide = row;
            best = larger(best, new Rect(from.x, from.y, wide, high));
        }
        return best;
    }

    /** Of two alike the lower, then the left one: every monitor of a wall comes to the same division. */
    private static Rect larger(Rect a, Rect b) {
        if (a == null || b == null) return a == null ? b : a;
        int more = Integer.compare(b.wide * b.high, a.wide * a.high);
        if (more == 0) more = Integer.compare(a.y, b.y);
        if (more == 0) more = Integer.compare(a.x, b.x);
        return more > 0 ? b : a;
    }

    private MonitorPanel() {}
}

package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.pos;

import com.example.orepilot.client.TunnelPlanner.Point;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.*;

/** A relative plan. The bottom arrow is the entrance, left and right match the original facing. */
final class DepotPreview {
    static final int READY = 0xff4fc2ac,
            NEXT = 0xff7fbef0,
            STOP = 0xfff28069,
            EMPTY = 0xff354e62,
            PATH = 0xff1a2936,
            UTILITY = 0xffeeb56f;
    final DepotLayout layout;
    final Map<Integer, Point> blocked = new LinkedHashMap<>();
    final DepotState d;
    final Set<Integer> candidates;
    final Map<Integer, DepotLayout.Phase> phases = new LinkedHashMap<>();
    final Set<Integer> complete = new HashSet<>();
    int selected = -1;
    Component conflict;

    DepotPreview(Minecraft mc, DepotBook book, DepotLayout layout) {
        this.layout = layout;
        d = book.depot();
        var draft = new DepotState();
        draft.layout = layout;
        if (d.layout != null) {
            for (var unit : d.units) {
                int i = remap(unit.index);
                if (i >= 0) {
                    complete.add(i);
                    draft.units.add(new DepotState.Build(i, Map.of()));
                }
            }
            if (d.pending != null && remap(d.pending.index) >= 0)
                draft.pending = new DepotState.Build(remap(d.pending.index), Map.of());
        }
        var site = new DepotSite(mc, book, layout);
        candidates = new LinkedHashSet<>(draft.availablePhases());
        for (int i = 0; i < layout.limit(); i++) phases.put(i, layout.phase(i));
        for (var i : candidates) {
            var phase = phases.get(i);
            var clash = site.conflict(phase, d.pending);
            if (clash.isPresent()) blocked.put(i, clash.get());
            else if (selected < 0) selected = i;
        }
        if (!blocked.isEmpty())
            conflict =
                    Component.translatable(
                            "screen.orepilot.depot.clash",
                            pos(blocked.values().iterator().next()).toShortString());
        if (d.units.size() != complete.size() || d.pending != null && draft.pending == null) {
            conflict = Component.translatable("error.orepilot.depot_frozen");
            selected = -1;
        }
    }

    private int remap(int index) {
        int l = d.layout.lane(index), bay = index % d.layout.bays();
        return Math.abs(l) > layout.lanes() || bay >= layout.bays() ? -1 : layout.index(l, bay);
    }

    Component needs() {
        if (selected < 0) return Component.translatable("screen.orepilot.depot.no_space");
        var phase = phases.get(selected);
        int solids = 0, boxes = 0, torches = 0, benches = 0;
        for (int j = d.pending == null ? 0 : d.pending.cursor; j < phase.parts().size(); j++) {
            switch (phase.parts().get(j).kind()) {
                case CHEST, SUPPLY -> boxes++;
                case LIGHT -> torches++;
                case BENCH -> benches++;
                default -> solids++;
            }
        }
        return Component.translatable(
                "screen.orepilot.depot.needs", solids, boxes, torches, benches);
    }

    String draw(GuiGraphics g, int x, int y, int width, int height, int mx, int my) {
        g.fill(x, y, x + width, y + height, 0xff0d1b27);
        int size = Math.min((width - 4) / layout.width(), (height - 6) / (layout.length() + 1));
        int left = x + (width - layout.width() * size) / 2;
        int base = y + height - 3 - (height - 6 - (layout.length() + 1) * size) / 2;
        int zero = left + (layout.lanes() * 4 + 1) * size;
        String hint = null;
        for (var phase : phases.values()) {
            int n = phase.index();
            int color =
                    complete.contains(n)
                            ? READY
                            : blocked.containsKey(n)
                                    ? STOP
                                    : selected == n
                                            ? NEXT
                                            : candidates.contains(n) ? 0xff496c8a : EMPTY;
            for (int v = phase.start(); v <= phase.end(); v++)
                for (int u = -1; u <= 2; u++) {
                    int l = zero + (phase.lane() * 4 + u) * size, b = base - v * size;
                    boolean aisle = v <= 2 || u == 0 || u == 1;
                    int tile =
                            aisle
                                    ? PATH
                                    : n == 0 && v <= 6 && !blocked.containsKey(0) ? UTILITY : color;
                    g.fill(l, b - size, l + size - 1, b - 1, tile);
                    if (mx >= l && mx < l + size && my >= b - size && my < b) {
                        var p = layout.at(phase.lane() * 4 + u, 1, v);
                        hint =
                                layout.label(n)
                                        + " · "
                                        + pos(p).toShortString()
                                        + (blocked.containsKey(n)
                                                ? " × " + pos(blocked.get(n)).toShortString()
                                                : "");
                    }
                }
        }
        g.fill(zero, base - size, zero + size * 2 - 1, base - 1, 0xffeddfb3);
        return hint;
    }
}

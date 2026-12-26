package com.example.orepilot.client;

import com.example.orepilot.OrePilot;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

final class DemandScreen extends DeskScreen {
    private static final String KEY = "demand.orepilot.";
    private static final int ROWS = 6;

    private record SearchItem(String id, String label, String search) {}

    private record Row(String id, String text, int color) {}

    private final List<SearchItem> items = new ArrayList<>();
    private final List<Row> lines = new ArrayList<>();
    private final Map<String, String> names = new HashMap<>();
    private EditBox query, count;
    private Button prev, next, run, overview, guide, enqueue;
    private MaterialPlanner.Result result;
    private int page;
    private Map<String, Integer> goals = Map.of();
    private boolean updating;
    private String message = "";
    private boolean failed;
    private Map<String, Integer> snapshot;
    private RecipeCatalog catalog;
    private Stocktake stock;
    private TunnelPlanner.Point plot;
    private String auditResult;

    DemandScreen(Screen parent) {
        super(parent, t("title"));
    }

    private static Component t(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }

    @Override
    protected void init() {
        super.init();
        if (items.isEmpty()) {
            for (var item : ForgeRegistries.ITEMS.getValues()) {
                if (item == Items.AIR) continue;
                String id = String.valueOf(ForgeRegistries.ITEMS.getKey(item));
                String name = SourceGuide.label(id);
                names.put(id, name);
                items.add(new SearchItem(id, name, (name + " " + id).toLowerCase(Locale.ROOT)));
            }
            items.sort(Comparator.comparing(SearchItem::id));
        }
        String initial = query == null ? "" : query.getValue();
        query = input(1, 20, w - 216, 192, initial, t("query"));
        count = input(w - 210, 20, 40, 6, count == null ? "1" : count.getValue(), t("count"));
        count.setFilter(s -> s.matches("[0-9]*"));
        button(t("paste"), w - 166, 19, 54, this::paste)
                .setTooltip(net.minecraft.client.gui.components.Tooltip.create(t("paste_help")));
        button(
                t("held"),
                w - 109,
                19,
                54,
                () -> {
                    ItemStack held = minecraft.player.getMainHandItem();
                    if (!held.isEmpty()) select(RecipeCatalog.id(held));
                });
        button(t("calculate"), w - 52, 19, 52, this::calculate);
        int col = w / 5;
        overview = button(t("list"), 0, 43, col - 2, this::overview);
        guide = button(t("sources"), col, 43, col - 2, this::targets);
        button(t("steps"), col * 2, 43, col - 2, this::steps);
        button(
                                t(stock == null ? "count_stock" : "rescan"),
                                col * 3,
                                43,
                                col - 2,
                                () -> {
                                    var controller = AutomationController.INSTANCE;
                                    controller.audit(this);
                                    if (!controller.running())
                                        error(Component.literal(controller.getLastError()));
                                })
                        .active =
                !AutomationController.INSTANCE.running();
        button(t("copy"), col * 4, 43, w - col * 4, this::copy);
        prev = button(Component.literal("<"), 0, 202, 22, () -> page--);
        next = button(Component.literal(">"), 58, 202, 22, () -> page++);
        int actions = w - 182;
        run = button(t("run"), 84, 202, actions * 3 / 5 - 2, this::start);
        enqueue =
                button(
                        QueueActions.t("add"),
                        84 + actions * 3 / 5,
                        202,
                        actions - actions * 3 / 5 - 2,
                        () -> {
                            var job =
                                    QueuedJob.draft(
                                            AutomationController.INSTANCE.currentProfile(),
                                            RunPlan.Mode.ORDER,
                                            null,
                                            goals,
                                            stock != null,
                                            plot);
                            minecraft.setScreen(new ScheduleScreen(this, job));
                        });
        enqueue.setTooltip(
                net.minecraft.client.gui.components.Tooltip.create(QueueActions.t("manual_hint")));
        button(t("export"), w - 97, 202, 44, CatalogExporter::start)
                .setTooltip(net.minecraft.client.gui.components.Tooltip.create(t("export_help")));
        button(Component.translatable("gui.back"), w - 50, 202, 50, this::onClose);
        query.setResponder(this::search);
        count.setResponder(value -> search(query.getValue()));
        count.setEditable(goals.size() < 2);
        if (auditResult != null) {
            if (!goals.isEmpty()) resolve(goals);
            else search(initial);
            message = auditResult + "   " + message;
            auditResult = null;
        } else if (lines.isEmpty()) search(initial);
        setInitialFocus(query);
    }

    void accept(Stocktake stock) {
        this.stock = stock;
        auditResult =
                Component.translatable(
                                "activity.orepilot.audit", stock.opened, stock.slots, stock.free)
                        .getString();
    }

    private Map<String, Integer> inventory() {
        var items = RecipeCatalog.inventory(minecraft);
        if (stock != null) stock.items.forEach((id, n) -> items.merge(id, n, Integer::sum));
        return items;
    }

    private void search(String raw) {
        if (updating) return;
        result = null;
        plot = null;
        goals = Map.of();
        count.setEditable(true);
        failed = false;
        lines.clear();
        page = 0;
        String filter = raw.strip().toLowerCase(Locale.ROOT);
        for (var item : items) {
            if (!item.search.contains(filter)) continue;
            var row = new Row(item.id, item.label + "    " + item.id, LIGHT);
            if (item.id.equals(filter)
                    || item.id.equals("minecraft:" + filter)
                    || item.label.equalsIgnoreCase(filter)) lines.add(0, row);
            else lines.add(row);
        }
        message = t("found", lines.size()).getString();
    }

    private void calculate() {
        if (!goals.isEmpty()) {
            resolve(goals);
            return;
        }
        if (query.getValue().isBlank()) {
            error(t("choose"));
            return;
        }
        String raw = query.getValue().strip();
        if (DemandText.hasQuantityOrList(raw)) {
            try {
                setGoals(DemandInput.parse(raw, names));
            } catch (DemandText.Invalid ex) {
                error(t("invalid", ex.entry));
            }
            return;
        }
        if (raw.startsWith("#")) {
            try {
                resolve(DemandInput.parse(query.getValue() + " * " + count.getValue(), names));
            } catch (DemandText.Invalid ex) {
                error(t("invalid", ex.entry));
            }
            return;
        }
        if (lines.isEmpty()) {
            error(t("choose"));
            return;
        }
        select(lines.get(0).id);
    }

    private void select(String id) {
        if (id == null) return;
        try {
            int n = Integer.parseInt(count.getValue());
            if (n < 1 || n > DemandText.MAX_COUNT) throw new NumberFormatException();
            query.setValue(id);
            resolve(Map.of(id, n));
        } catch (NumberFormatException bad) {
            error(t("bad_count"));
        }
    }

    private void paste() {
        try {
            setGoals(DemandInput.parse(minecraft.keyboardHandler.getClipboard(), names));
        } catch (DemandText.Invalid ex) {
            search(query.getValue());
            error(t("invalid", ex.entry));
        }
    }

    private void setGoals(Map<String, Integer> parsed) {
        try {
            var first = parsed.entrySet().iterator().next();
            updating = true;
            query.setValue(
                    parsed.size() == 1 ? first.getKey() : t("goals", parsed.size()).getString());
            count.setValue(parsed.size() == 1 ? String.valueOf(first.getValue()) : "1");
            plot = null;
            resolve(parsed);
            count.setEditable(parsed.size() < 2);
        } finally {
            updating = false;
        }
    }

    private void targets() {
        if (result == null) return;
        String first = goals.keySet().iterator().next();
        if (goals.size() == 1 && !first.startsWith("#")) {
            guide(first);
            return;
        }
        page = 0;
        lines.clear();
        goals.forEach(
                (id, n) ->
                        lines.add(
                                new Row(
                                        id.startsWith("#") ? null : id,
                                        names.getOrDefault(id, id) + " × " + n,
                                        LIGHT)));
        message = t("goals", goals.size()).getString();
    }

    private void copy() {
        if (result == null) {
            error(t("choose"));
            return;
        }
        var needed = new LinkedHashMap<>(result.gather());
        result.manual().forEach((k, v) -> needed.merge(k, v, Integer::sum));
        if (needed.isEmpty()) {
            message = Component.translatable("message.orepilot.covered").getString();
            return;
        }
        var text = new StringJoiner("\n");
        needed.forEach((k, v) -> text.add(k + " * " + v));
        minecraft.keyboardHandler.setClipboard(text.toString());
        message = t("copied", needed.size()).getString();
    }

    private void resolve(Map<String, Integer> request) {
        result = null;
        goals = request;
        try {
            var inventory = inventory();
            if (catalog == null || !inventory.equals(snapshot)) {
                snapshot = inventory;
                catalog = new RecipeCatalog(minecraft, snapshot);
            }
            result = new MaterialPlanner(catalog).plan(goals, snapshot);
            OrePilot.LOGGER.info(
                    "Materials for {}: gather {} / held {} / other {} / smelts {}",
                    goals,
                    result.gather(),
                    result.used(),
                    result.manual(),
                    result.smelts());
            overview();
        } catch (MaterialPlanner.Limit limit) {
            error(t("limit"));
        } catch (RuntimeException invalid) {
            OrePilot.LOGGER.warn("Could not resolve recipe for {}", goals, invalid);
            error(t("unsupported"));
        }
    }

    private void error(Component reason) {
        failed = true;
        message = reason.getString();
    }

    private void add(Map<String, Integer> entries, String label, int tint) {
        entries.forEach(
                (id, n) -> {
                    var source = label.equals("collect") ? result.sources().get(id) : null;
                    String tool =
                            source == null ? "" : "    " + LocalHarvest.label(source).getString();
                    lines.add(
                            new Row(
                                    id,
                                    t(label).getString()
                                            + "    "
                                            + names.getOrDefault(id, id)
                                            + "  × "
                                            + n
                                            + tool,
                                    tint));
                });
    }

    private void overview() {
        if (result == null) return;
        failed = false;
        lines.clear();
        page = 0;
        if (result.gather().containsKey("minecraft:moss_block"))
            lines.add(
                    new Row(
                            "$moss",
                            t(plot == null ? "mark_moss" : "unmark_moss").getString(),
                            WARN));
        if (!result.machines().isEmpty()) lines.add(new Row(null, t("machine").getString(), WARN));
        add(result.gather(), "collect", ACCENT);
        add(result.supplies(), "extra", WARN);
        add(result.manual(), "manual", WARN);
        var pack = RecipeCatalog.inventory(minecraft);
        Map<String, Integer> held = new LinkedHashMap<>(), stored = new LinkedHashMap<>();
        result.used()
                .forEach(
                        (id, amount) -> {
                            int n = Math.min(amount, pack.getOrDefault(id, 0));
                            if (n > 0) held.put(id, n);
                            if (amount > n) stored.put(id, amount - n);
                        });
        add(held, "stored", DIM);
        add(stored, "in_chest", DIM);
        String first = goals.keySet().iterator().next();
        String label =
                goals.size() == 1
                        ? names.getOrDefault(first, first) + " × " + goals.get(first)
                        : t("goals", goals.size()).getString();
        message =
                t("summary", label, result.gather().size(), result.manual().size(), result.smelts())
                        .getString();
    }

    private void steps() {
        if (result == null) {
            calculate();
            return;
        }
        page = 0;
        lines.clear();
        result.crafts()
                .forEach(
                        (id, n) -> {
                            var type = result.machines().get(id);
                            String text =
                                    "× " + n + "   " + (type == null ? "" : type + " / ") + id;
                            lines.add(new Row(null, text, type == null ? LIGHT : WARN));
                        });
        message = t("operations", result.crafts().size(), result.smelts()).getString();
    }

    private void guide(String id) {
        if (id == null) return;
        lines.clear();
        page = 0;
        message = names.getOrDefault(id, id) + "    " + SourceGuide.difficulty(id) + "    " + id;
        var hints = SourceGuide.lines(id);
        var automatic = catalog.source(id);
        if (automatic != null) {
            lines.add(
                    new Row(
                            null,
                            t(
                                            "method",
                                            LocalHarvest.label(automatic),
                                            String.join(", ", automatic.blocks()))
                                    .getString(),
                            ACCENT));
        }
        if (automatic == null && !SourceGuide.unavailable(id)) {
            lines.add(
                    new Row(
                            null,
                            t(catalog.recipes(id).isEmpty() ? "guidance_only" : "ingredients")
                                    .getString(),
                            WARN));
        }
        for (String hint : hints) {
            int color = hint.startsWith("Minecraft Wiki") ? DIM : LIGHT;
            // Keep the full hint available by hover even if the viewport is small.
            for (var part :
                    font.getSplitter()
                            .splitLines(hint, w - 12, net.minecraft.network.chat.Style.EMPTY))
                lines.add(new Row(null, part.getString(), color));
        }
        if (lines.isEmpty()) lines.add(new Row(null, t("unknown").getString(), WARN));
    }

    private void start() {
        var controller = AutomationController.INSTANCE;
        if (result == null || result.gather().isEmpty() || controller.running()) return;
        if (!snapshot.equals(inventory())) {
            resolve(goals);
            error(t("changed"));
            return;
        }
        controller.gather(DemandInput.prepare(minecraft, result, stock, plot));
        if (!controller.running()) {
            failed = true;
            message = controller.getLastError();
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == 257 || key == 335) {
            calculate();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int row = (int) ((my - y - 82) / 19);
        int index = page * ROWS + row;
        if (button == 0
                && mx >= x
                && mx < x + w
                && my >= y + 82
                && row < ROWS
                && index < lines.size()) {
            var clicked = lines.get(index);
            if ("$moss".equals(clicked.id)) {
                try {
                    var home =
                            PositionCodec.decode(
                                            AutomationController.INSTANCE.currentProfile()
                                                    .homePosition)
                                    .map(WorldPosition::blockPos)
                                    .orElse(null);
                    plot = plot == null ? MossPlot.mark(minecraft, home) : null;
                    overview();
                } catch (TaskFailure e) {
                    error(e.reason);
                }
                return true;
            }
            if (clicked.id != null) {
                if (result == null) select(clicked.id);
                else guide(clicked.id);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        page = Math.max(0, Math.min(pages() - 1, page - (int) Math.signum(amount)));
        return true;
    }

    private int pages() {
        return Math.max(1, (lines.size() + ROWS - 1) / ROWS);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        frame(g, t("items", items.size()).getString());
        page = Math.max(0, Math.min(pages() - 1, page));
        prev.active = page > 0;
        next.active = page + 1 < pages();
        run.active =
                result != null
                        && !result.gather().isEmpty()
                        && !AutomationController.INSTANCE.running();
        enqueue.active =
                result != null
                        && result.manual().isEmpty()
                        && !AutomationController.INSTANCE.running();
        run.setMessage(result != null && !result.manual().isEmpty() ? t("partial") : t("run"));
        guide.active = overview.active = result != null;
        guide.setMessage(
                t(
                        goals.size() > 1 || goals.keySet().stream().anyMatch(k -> k.startsWith("#"))
                                ? "targets"
                                : "sources"));
        count.setEditable(goals.size() <= 1);
        line(g, 1, 68, w - 2, message, failed ? WARN : DIM, mx, my);
        for (int i = 0; i < ROWS && page * ROWS + i < lines.size(); i++) {
            Row row = lines.get(page * ROWS + i);
            int top = 82 + i * 19;
            boolean hover = mx >= x && mx < x + w && my >= y + top && my < y + top + 18;
            g.fill(
                    x,
                    y + top,
                    x + w,
                    y + top + 18,
                    hover && row.id != null ? 0xFF265064 : i % 2 == 0 ? 0xFF1B3140 : 0xFF172834);
            boolean mark = "$moss".equals(row.id);
            if (row.id != null && !mark) {
                var item = Targets.id(row.id).map(ForgeRegistries.ITEMS::getValue).orElse(null);
                if (item != null) g.renderItem(new ItemStack(item), x + 2, y + top + 1);
            }
            int left = row.id == null || mark ? 5 : 23;
            line(g, left, top + 5, w - left - 4, row.text, row.color, mx, my);
            if (hover && mark) tooltip = t("moss_warn").getString();
            else if (hover && row.id != null)
                tooltip = row.text + "\n" + t(result == null ? "select" : "inspect").getString();
        }
        g.drawCenteredString(font, (page + 1) + "/" + pages(), x + 40, y + 208, LIGHT);
        super.render(g, mx, my, partial);
    }
}

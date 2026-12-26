package com.example.orepilot.client;

import java.util.*;

/**
 * Bounded backwards expansion of the recipes the client actually knows. Inventory and rounding
 * surplus are shared between branches. Exploring an alternative never consumes another
 * alternative's stock. World access deliberately lives outside this class.
 */
final class MaterialPlanner {
    record Source(List<String> blocks, HarvestMode harvest, Acquisition method) {
        Source(List<String> blocks, HarvestMode harvest) {
            this(blocks, harvest, Acquisition.MINE);
        }

        Source {
            blocks = List.copyOf(blocks);
        }
    }

    record Recipe(String id, int yield, List<List<String>> inputs, boolean smelt) {}

    interface Catalog {
        Source source(String item);

        List<Recipe> recipes(String item);

        default boolean hasManualSource(String item) {
            return false;
        }

        default String machine(String recipeId) {
            return "";
        }
    }

    record Result(
            Map<String, Integer> used,
            Map<String, Integer> gather,
            Map<String, Integer> manual,
            Map<String, Integer> crafts,
            Map<String, Source> sources,
            int smelts,
            Map<String, String> machines) {
        Result(
                Map<String, Integer> used,
                Map<String, Integer> gather,
                Map<String, Integer> manual,
                Map<String, Integer> crafts,
                Map<String, Source> sources,
                int smelts) {
            this(used, gather, manual, crafts, sources, smelts, Map.of());
        }

        Map<String, Integer> supplies() {
            Map<String, Integer> needed = new LinkedHashMap<>();
            gather.forEach(
                    (id, n) -> {
                        String input = sources.get(id).method().consumes(id);
                        if (input != null) add(needed, input, n);
                    });
            return needed;
        }

        boolean complete() {
            return gather.isEmpty() && manual.isEmpty();
        }
    }

    static final class Limit extends RuntimeException {}

    private static final int MAX_UNITS = 1_000_000;
    private static final int MAX_DEPTH = 24;
    private final Catalog catalog;
    private int searches;

    private static final class Ledger {
        final Map<String, Integer> stock = new HashMap<>();
        final Map<String, Integer> extra = new HashMap<>();
        final Map<String, Integer> used = new LinkedHashMap<>();
        final Map<String, Integer> gather = new LinkedHashMap<>();
        final Map<String, Integer> manual = new LinkedHashMap<>();
        final Map<String, Integer> crafts = new LinkedHashMap<>();
        int smelts;
        int cycles;
        long operationCost;

        Ledger(Map<String, Integer> inventory) {
            stock.putAll(inventory);
        }

        Ledger(Ledger other) {
            this(other.stock);
            extra.putAll(other.extra);
            used.putAll(other.used);
            gather.putAll(other.gather);
            manual.putAll(other.manual);
            crafts.putAll(other.crafts);
            smelts = other.smelts;
            cycles = other.cycles;
            operationCost = other.operationCost;
        }

        int available(String item) {
            return stock.getOrDefault(item, 0) + extra.getOrDefault(item, 0);
        }

        int consume(String item, int n) {
            int surplus = Math.min(n, extra.getOrDefault(item, 0));
            if (surplus > 0) add(extra, item, -surplus);
            n -= surplus;
            int held = Math.min(n, stock.getOrDefault(item, 0));
            if (held > 0) {
                add(stock, item, -held);
                add(used, item, held);
            }
            return n - held;
        }

        private static long total(Map<String, Integer> values) {
            return values.values().stream().mapToLong(Integer::longValue).sum();
        }

        long cost() {
            return 1_000_000_000_000L * cycles
                    + 10_000_000L * total(manual)
                    + total(gather) * 100
                    // Prefer a single sourcing trip when ingredients are interchangeable.
                    + gather.size() * 25L
                    + smelts * 5L
                    + total(crafts)
                    + operationCost;
        }
    }

    MaterialPlanner(Catalog catalog) {
        this.catalog = catalog;
    }

    Result plan(Map<String, Integer> wanted, Map<String, Integer> inventory) {
        searches = 0;
        Ledger ledger = new Ledger(inventory);
        for (var entry : wanted.entrySet()) {
            if (entry.getValue() <= 0 || entry.getValue() > MAX_UNITS) throw new Limit();
            ledger = expand(entry.getKey(), entry.getValue(), new HashSet<>(), ledger);
        }
        Map<String, Source> sources = new LinkedHashMap<>();
        for (String item : ledger.gather.keySet()) sources.put(item, catalog.source(item));
        var machines = new LinkedHashMap<String, String>();
        for (String id : ledger.crafts.keySet()) {
            String machine = catalog.machine(id);
            if (!machine.isEmpty()) machines.put(id, machine);
        }
        return new Result(
                ledger.used,
                ledger.gather,
                ledger.manual,
                ledger.crafts,
                sources,
                ledger.smelts,
                machines);
    }

    private Ledger expand(String item, int amount, Set<String> ancestors, Ledger ledger) {
        if (++searches > 8192 || amount > MAX_UNITS || ancestors.size() > MAX_DEPTH)
            throw new Limit();
        amount = ledger.consume(item, amount);
        if (amount == 0) return ledger;
        Source source = catalog.source(item);
        if (source != null && (!source.method().digging() || !source.blocks().isEmpty())) {
            // Use a ready-to-craft alternative first, e.g. a dye and an owned wool block.
            for (Recipe r : catalog.recipes(item)) {
                if (!catalog.machine(r.id()).isEmpty()
                        || r.smelt()
                        || r.yield() < 1
                        || r.inputs().size() < 2
                        || r.inputs().stream().anyMatch(List::isEmpty)) continue;
                int count = (amount - 1) / r.yield() + 1;
                Ledger owned = new Ledger(ledger);
                boolean ok = true;
                for (var choices : r.inputs()) {
                    int left = count;
                    for (String option : choices) {
                        if (!option.equals(item)) left = owned.consume(option, left);
                        if (left == 0) break;
                    }
                    if (left != 0) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    add(owned.crafts, r.id(), count);
                    int surplus = (int) ((long) r.yield() * count - amount);
                    if (surplus > 0) add(owned.extra, item, surplus);
                    return owned;
                }
            }
            // Unpack an owned storage block before scheduling a mining trip. Direct
            // sources always win over recursive conversions requiring new ingredients.
            for (Recipe r : catalog.recipes(item)) {
                if (!catalog.machine(r.id()).isEmpty()
                        || r.smelt()
                        || r.yield() < 1
                        || r.inputs().isEmpty()) continue;
                if (r.inputs().size() != 1 || r.yield() == 1) continue;
                for (String input : r.inputs().get(0)) {
                    int n = Math.min(ledger.available(input), (amount - 1) / r.yield() + 1);
                    if (input.equals(item) || n <= 0) continue;
                    ledger.consume(input, n);
                    add(ledger.crafts, r.id(), n);
                    amount -= r.yield() * n;
                    if (amount <= 0) {
                        if (amount < 0) add(ledger.extra, item, -amount);
                        return ledger;
                    }
                }
            }
            add(ledger.gather, item, amount);
            // A simple crop beats an interaction needing scarce containers when
            // both options are possible (e.g. sugar from cane or bottled honey).
            if (source.method().consumes(item) != null) ledger.operationCost += amount * 175L;
            if (source.method() == Acquisition.TAGGED) ledger.operationCost += amount * 10L;
            return ledger;
        }
        if (!ancestors.add(item)) {
            ledger.cycles++;
            add(ledger.manual, item, amount);
            return ledger;
        }
        // Direct drops can be less work than crafting from several other drops.
        // Only compare known sources, never turn an arbitrary product into a manual item.
        boolean direct = catalog.hasManualSource(item);
        Ledger best = null;
        if (direct) {
            best = new Ledger(ledger);
            add(best.manual, item, amount);
        }
        int tries = 0;
        for (Recipe recipe : catalog.recipes(item)) {
            if (recipe.yield() < 1
                    || recipe.inputs().isEmpty()
                    || recipe.inputs().stream().anyMatch(List::isEmpty)) continue;
            if (++tries > 32) break;
            // A smithing template duplicates itself. One real original is mandatory.
            boolean duplicate =
                    recipe.yield() == 2
                            && item.endsWith("_smithing_template")
                            && recipe.inputs().stream()
                                            .filter(slot -> slot.equals(List.of(item)))
                                            .count()
                                    == 1;
            // Storage blocks and their inverse unpacking recipes often form short cycles.
            // Reject an impossible branch before recursing into its remaining ingredients.
            if (!duplicate
                    && recipe.inputs().stream()
                            .anyMatch(
                                    options ->
                                            options.stream()
                                                    .allMatch(
                                                            id ->
                                                                    ancestors.contains(id)
                                                                            && ledger.available(id)
                                                                                    == 0)))
                continue;
            int original = duplicate && ledger.used.getOrDefault(item, 0) == 0 ? 1 : 0;
            int batches = duplicate ? amount - original : (amount - 1) / recipe.yield() + 1;
            if (batches == 0) continue;
            if (direct && !duplicate && !recipe.smelt() && catalog.machine(recipe.id()).isEmpty()) {
                Ledger partial = fromStock(item, recipe, ledger, amount, batches);
                if (partial != null && partial.cost() < best.cost()) best = partial;
            }
            Ledger trial = new Ledger(ledger);
            if (original > 0) add(trial.manual, item, original);
            Map<List<String>, Integer> groups = new LinkedHashMap<>();
            for (var slot : recipe.inputs()) {
                if (duplicate && slot.equals(List.of(item))) continue;
                groups.merge(slot, batches, Integer::sum);
            }
            for (var group : groups.entrySet()) {
                trial = ingredient(group.getKey(), group.getValue(), ancestors, trial);
                if (best != null && trial.cost() >= best.cost()) break;
            }
            if (best != null && trial.cost() >= best.cost()) continue;
            if (!recipe.id().startsWith("#")) add(trial.crafts, recipe.id(), batches);
            if (recipe.smelt()) trial.smelts += batches;
            // A machine's published list can omit fluids, energy or catalysts.
            // Prefer equally workable standard routes whose full cost is known.
            if (!catalog.machine(recipe.id()).isEmpty()) trial.operationCost += 1000L * batches;
            int remainder = duplicate ? 0 : (int) ((long) batches * recipe.yield() - amount);
            if (remainder > 0) add(trial.extra, item, remainder);
            if (best == null || trial.cost() < best.cost()) best = trial;
        }
        ancestors.remove(item);
        if (best != null) return best;
        add(ledger.manual, item, amount);
        return ledger;
    }

    // Use complete sets of owned ingredients before requesting the missing drops.
    // Tags, machines and other multi-step alternatives use the normal search above.
    private static Ledger fromStock(
            String recipeOutput, Recipe recipe, Ledger ledger, int amount, int batches) {
        int requested = batches;
        Map<String, Integer> needed = new LinkedHashMap<>();
        for (var slot : recipe.inputs()) {
            if (slot.size() != 1) return null;
            String id = slot.get(0);
            int perBatch = needed.merge(id, 1, Integer::sum);
            batches = Math.min(batches, ledger.available(id) / perBatch);
            if (batches == 0) return null;
        }
        if (batches == requested) return null;
        Ledger result = new Ledger(ledger);
        for (var entry : needed.entrySet())
            result.consume(entry.getKey(), batches * entry.getValue());
        add(result.crafts, recipe.id(), batches);
        add(result.manual, recipeOutput, amount - batches * recipe.yield());
        return result;
    }

    private Ledger ingredient(List<String> choices, int n, Set<String> ancestors, Ledger ledger) {
        // Mix interchangeable tag entries already owned before choosing what to obtain.
        for (String option : choices) {
            if (ledger.available(option) > 0) n = ledger.consume(option, n);
            if (n == 0) return ledger;
        }
        Ledger best = null;
        int tries = 0;
        if (choices.size() > 1
                && !ledger.gather.isEmpty()
                && choices.stream().anyMatch(ledger.gather::containsKey)) {
            choices =
                    choices.stream()
                            .sorted(Comparator.comparing(id -> !ledger.gather.containsKey(id)))
                            .toList();
        }
        for (String option : choices) {
            if (ancestors.contains(option)) continue;
            if (++tries > 16) break;
            Ledger next = expand(option, n, ancestors, new Ledger(ledger));
            if (best == null || next.cost() < best.cost()) best = next;
            if (next.manual.equals(ledger.manual)
                    && next.cycles == ledger.cycles
                    && (catalog.source(option) != null || next.gather.equals(ledger.gather))) break;
        }
        if (best != null) return best;
        ledger.cycles++;
        add(ledger.manual, choices.get(0), n);
        return ledger;
    }

    private static void add(Map<String, Integer> into, String id, int count) {
        int result = into.merge(id, count, Integer::sum);
        if (result > MAX_UNITS || result < 0) throw new Limit();
    }
}

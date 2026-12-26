package com.example.orepilot.client;

/** Describes the desired drop, separately from the kind of tool required to harvest a block. */
enum HarvestMode {
    AUTO,
    SILK,
    FORTUNE,
    PLAIN,
    DROPS,
    SHEARS,
    SILK_OR_SHEARS,
    SHOVEL,
    GRAVEL,
    BLADE;

    record Tool(
            int slot, int silk, int fortune, float speed, int remainingPercent, boolean selected) {}

    boolean accepts(Tool t) {
        return switch (this) {
            case SILK -> t.silk() > 0;
            case GRAVEL -> t.silk() > 0 || t.fortune() == 0;
            case SHEARS, SILK_OR_SHEARS -> true;
            case SHOVEL, BLADE -> t.silk() == 0;
            case DROPS, FORTUNE -> t.silk() == 0;
            case PLAIN -> t.silk() == 0 && t.fortune() == 0;
            case AUTO -> true;
        };
    }

    private int priority(Tool t) {
        int score = t.remainingPercent() < 20 ? -200 : 0;
        if (this == FORTUNE || this == DROPS) score += Math.min(20, t.fortune()) * 5;
        if (this == AUTO && t.silk() > 0) score--;
        if (this == GRAVEL && t.silk() > 0) score += 10;
        return score;
    }

    Tool better(Tool a, Tool b) {
        if (!accepts(b)) return a;
        if (a == null) return b;
        int delta = priority(b) - priority(a);
        if (delta != 0) return delta > 0 ? b : a;
        if (a.speed() != b.speed()) return a.speed() > b.speed() ? a : b;
        if (a.selected() != b.selected()) return a.selected() ? a : b;
        return a.remainingPercent() >= b.remainingPercent() ? a : b;
    }
}

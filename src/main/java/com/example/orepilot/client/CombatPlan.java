package com.example.orepilot.client;

/** Defensive priorities. Keep the decisions independent of target acquisition and movement. */
final class CombatPlan {
    enum Move {
        FLEE,
        BLOCK,
        KITE,
        SHOOT,
        APPROACH,
        SWING,
        HOLD
    }

    record Danger(
            double distance,
            boolean explosive,
            boolean priming,
            boolean ranged,
            boolean boss,
            boolean reachable,
            boolean incoming,
            int closeEnemies) {}

    record Ready(
            boolean sword,
            boolean shield,
            boolean bow,
            boolean charged,
            boolean hurt,
            boolean retreat) {}

    static Move decide(Danger t, Ready p) {
        if (t.priming() && t.distance() < 6.5) return p.shield() ? Move.BLOCK : Move.FLEE;
        if (t.boss() || p.hurt() || p.retreat() || t.closeEnemies() >= 4) return Move.FLEE;
        if (t.incoming() && p.shield() && !t.reachable()) return Move.BLOCK;
        if (t.explosive()) {
            if (t.distance() <= 4.75) return Move.KITE;
            return p.bow() ? Move.SHOOT : Move.FLEE;
        }
        if (t.reachable()) {
            if (!p.sword()) return Move.FLEE;
            if (p.charged()) return Move.SWING;
            if (p.shield()) return Move.BLOCK;
            return t.distance() <= 2.25 || t.closeEnemies() >= 2 ? Move.KITE : Move.HOLD;
        }
        if (p.bow() && (t.ranged() && t.distance() >= 4 || t.distance() >= 7)) return Move.SHOOT;
        if (t.ranged() && t.distance() > 5 && !p.shield() && !p.bow()) return Move.FLEE;
        if (!p.sword()) return Move.FLEE;
        return t.distance() <= 2.5 ? Move.HOLD : Move.APPROACH;
    }

    static double score(
            double distance,
            boolean explosive,
            boolean priming,
            boolean ranged,
            boolean boss,
            boolean attacking) {
        return (boss ? 160 : 0)
                + (priming ? 120 : 0)
                + (explosive ? 25 : 0)
                + (ranged ? 9 : 0)
                + (attacking ? 6 : 0)
                + (distance <= 3 ? 24 : 0)
                - distance * 2;
    }

    /** Short-range trajectory estimate for a fully drawn vanilla bow. */
    static double arc(double distance) {
        double ticks = distance / 3;
        return Math.min(2.4, Math.max(0, 0.025 * ticks * (ticks - 1)));
    }

    private CombatPlan() {}
}

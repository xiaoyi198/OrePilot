package com.example.orepilot.client;

import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

/**
 * One timeout and retry budget per waypoint. Arrival uses the same feet coordinates as GoalNear.
 */
final class Travel {
    private final BaritoneBridge driver;
    private BlockPos destination;
    private int radius, began, requested, attempts;
    private boolean tunnel, walkOnly;
    private BlockPos lastFeet;
    private int progressed;
    int clock, replans;
    boolean strictTravel;

    Travel(BaritoneBridge driver) {
        this.driver = driver;
    }

    boolean reach(LocalPlayer player, BlockPos pos, int range, boolean digging) {
        return reach(player, pos, range, digging && !strictTravel, strictTravel);
    }

    boolean walk(LocalPlayer player, BlockPos pos, int range) {
        return reach(player, pos, range, false, true);
    }

    private boolean reach(
            LocalPlayer player, BlockPos pos, int range, boolean digging, boolean strict) {
        // Baritone treats a player standing on tilled soil or a path as being in
        // the cell above the recessed surface. Use the same arrival convention.
        var feet =
                player.onGround()
                        ? BlockPos.containing(player.position().add(0, 0.14, 0))
                        : player.blockPosition();
        if (player.blockPosition().distSqr(pos) <= range * range
                || feet.distSqr(pos) <= range * range) {
            stop();
            return true;
        }
        if (!player.blockPosition().equals(lastFeet)) {
            lastFeet = player.blockPosition();
            progressed = clock;
        }
        if (!pos.equals(destination)
                || range != radius
                || tunnel != digging
                || strict != walkOnly) {
            walkOnly = strict;
            destination = pos.immutable();
            radius = range;
            tunnel = digging;
            began = requested = progressed = clock;
            attempts = 0;
            driver.go(pos, range, digging, false, strict);
        } else if (clock - began > 20 * OrePilotConfig.PATH_TIMEOUT_SECONDS.get()) {
            throw TaskFailure.pause("navigation", pos.toShortString());
        } else if (clock - progressed > (digging ? 300 : 160)
                || clock - requested >= 40 && !driver.busy()) {
            if (++attempts > OrePilotConfig.MAX_RETRIES.get()) {
                throw TaskFailure.pause("navigation", pos.toShortString());
            }
            replans++;
            requested = progressed = clock;
            // Only widen traversal after a walk-only route failed. Never tunnel to a dropped item.
            driver.go(pos, range, digging, !strict && !digging && range > 0, strict);
        }
        return false;
    }

    void stop() {
        driver.cancel();
        destination = null;
    }
}

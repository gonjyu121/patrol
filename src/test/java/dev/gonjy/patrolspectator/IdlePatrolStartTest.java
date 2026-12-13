package dev.gonjy.patrolspectator;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdlePatrolStartTest {
    @Test
    void movementAndIneligibilityResetTheIdleTimer() {
        IdlePatrolStart idle = new IdlePatrolStart(60);
        Location view = new Location(null, 0, 64, 0);
        assertFalse(idle.check(view, 0));
        view.setYaw(10);
        assertFalse(idle.check(view, 59_000_000_000L));
        assertFalse(idle.check(null, 119_000_000_000L));
        assertFalse(idle.check(view, 120_000_000_000L));
        assertFalse(idle.check(view, 179_000_000_000L));
        assertTrue(idle.check(view, 180_000_000_000L));
    }
}

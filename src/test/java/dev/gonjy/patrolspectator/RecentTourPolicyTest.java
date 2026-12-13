package dev.gonjy.patrolspectator;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecentTourPolicyTest {
    @Test
    void onlyDefaultNetherIsSkippedWhenRecentStopIsAvailable() {
        assertTrue(PatrolManager.skipDefaultNether(stop("auto_nether"), true));
        assertFalse(PatrolManager.skipDefaultNether(stop("auto_nether"), false));
        assertFalse(PatrolManager.skipDefaultNether(stop("auto_end"), true));
        assertFalse(PatrolManager.skipDefaultNether(stop("recent_player_test"), true));
    }

    private TouristLocation stop(String id) {
        return new TouristLocation(id, "test", "world_nether", 0, 64, 0, 0, 0,
                "", "nether", null, false);
    }
}

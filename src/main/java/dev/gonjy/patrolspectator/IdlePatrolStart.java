package dev.gonjy.patrolspectator;

import org.bukkit.Location;

import java.time.Duration;

final class IdlePatrolStart {
    private final long delayNanos;
    private Location previousView;
    private long unchangedSince;

    IdlePatrolStart(int seconds) {
        delayNanos = Duration.ofSeconds(seconds).toNanos();
    }

    boolean check(Location view, long now) {
        if (view == null || !view.equals(previousView)) {
            previousView = view == null ? null : view.clone();
            unchangedSince = now;
            return false;
        }
        if (now - unchangedSince < delayNanos) return false;

        unchangedSince = now;
        return true;
    }
}

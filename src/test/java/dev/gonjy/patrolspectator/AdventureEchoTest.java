package dev.gonjy.patrolspectator;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdventureEchoTest {
    @Test
    void disabledByDefaultAndOrdinaryViewersRejected() {
        var plugin = mock(PatrolSpectatorPlugin.class);
        var config = new YamlConfiguration();
        when(plugin.getConfig()).thenReturn(config);
        var echo = new AdventureEcho(plugin);
        assertFalse(echo.enabled());
        config.set("patrol.tour.recentPlayers.echo.enabled", true);
        var tour = new PatrolSpectatorPlugin.TourConf();
        tour.recentPlayersEnabled = true;
        when(plugin.getTourConf()).thenReturn(tour);
        var auto = new PatrolSpectatorPlugin.AutoStartConf();
        auto.cameraPlayerName = "Camera";
        when(plugin.getAutoStartConf()).thenReturn(auto);
        var viewer = mock(org.bukkit.entity.Player.class);
        when(viewer.getName()).thenReturn("Other");
        UUID id = UUID.randomUUID();
        var stop = new TouristLocation(RecentPlayerLocationStore.ID_PREFIX + id, "test", "test",
                0, 0, 0, 0, 0, "", "", 5, false);
        assertFalse(echo.eligible(viewer, stop, new EchoAppearance(id, "test", "sig", List.of())));
        verify(viewer, never()).getWorld();
    }

    @Test
    void appearanceFollowsOnlyTheLatestRecordAndExpiresWithIt(@TempDir Path dir) {
        var file = dir.resolve("recent.yml").toFile();
        var store = new RecentPlayerLocationStore(file, Logger.getAnonymousLogger(), 1, 1, 5);
        World world = mock(World.class);
        when(world.getName()).thenReturn("test");
        UUID id = UUID.randomUUID();
        var skin = new EchoAppearance(id, "sample", "signature", List.of("STONE"));
        long now = System.currentTimeMillis();
        Location loc = new Location(world, 0, 0, 0);
        store.record(id, "Test", loc, now, skin);
        var reloaded = new RecentPlayerLocationStore(file, Logger.getAnonymousLogger(), 1, 1, 5);
        var stop = reloaded.load().getFirst();
        assertEquals(skin, reloaded.appearance(stop));
        reloaded.record(id, "Test", loc, now + 1);
        assertNull(reloaded.appearance(reloaded.load().getFirst()));
        reloaded.record(id, "Test", loc, now + 2, skin);
        reloaded.record(UUID.randomUUID(), "Other", loc, now + 3);
        reloaded.load();
        assertNull(reloaded.appearance(stop));
        assertFalse(YamlConfiguration.loadConfiguration(file).contains("players." + id));
    }

    @Test
    void missingOrIncompleteTextureIsSkipped() {
        var yaml = new YamlConfiguration();
        UUID id = UUID.randomUUID();
        assertNull(EchoAppearance.read(id, yaml));
        yaml.set("echo.texture", "sample");
        assertNull(EchoAppearance.read(id, yaml));
    }

    @Test
    void unloadedViewpointNeverReadsBlocks() {
        World world = mock(World.class);
        Location origin = new Location(world, 0, 0, 0);
        assertSame(origin, AdventureEcho.viewpoint(origin));
        verify(world, never()).getBlockAt(any(Location.class));
    }
}

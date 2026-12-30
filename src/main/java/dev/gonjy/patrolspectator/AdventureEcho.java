package dev.gonjy.patrolspectator;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.UUID;

/** One main-thread session per patrol. Never acquires a chunk ticket. */
final class AdventureEcho {
    private final PatrolSpectatorPlugin plugin;
    private Player viewer;
    private Location anchor;
    private UUID owner;
    private BukkitTask task;
    private EchoPackets packets;
    private boolean unsupported;

    AdventureEcho(PatrolSpectatorPlugin plugin) {
        this.plugin = plugin;
    }

    boolean enabled() {
        return plugin.getConfig().getBoolean("patrol.tour.recentPlayers.echo.enabled", false);
    }

    boolean eligible(Player camera, TouristLocation stop, EchoAppearance appearance) {
        return enabled() && plugin.getTourConf().recentPlayersEnabled && !unsupported && appearance != null
                && (RecentPlayerLocationStore.ID_PREFIX + appearance.owner()).equals(stop.id)
                && CameraMessageRouter.isCameraName(plugin.getAutoStartConf().cameraPlayerName, camera.getName())
                && Bukkit.getPlayer(appearance.owner()) == null;
    }

    static Location viewpoint(Location origin) {
        World world = origin.getWorld();
        double radians = Math.toRadians(origin.getYaw());
        for (double distance : new double[]{3.5, 2.5, 1.75}) {
            Location view = origin.clone().add(Math.sin(radians) * distance, 0.35, -Math.cos(radians) * distance);
            view.setPitch(16);
            boolean clear = true;
            for (int i = 0; i <= 8; i++) {
                Location eye = origin.clone().add(0, 1.1, 0);
                eye.add(view.toVector().add(new org.bukkit.util.Vector(0, 1.62, 0))
                        .subtract(eye.toVector()).multiply(i / 8.0));
                if (!world.isChunkLoaded(eye.getBlockX() >> 4, eye.getBlockZ() >> 4)
                        || !world.getBlockAt(eye).getType().isAir()) {
                    clear = false;
                    break;
                }
            }
            if (clear) return view;
        }
        return origin;
    }

    void begin(Player camera, TouristLocation stop, EchoAppearance appearance, int seconds) {
        clear();
        viewer = camera;
        anchor = camera.getLocation();
        owner = appearance.owner();
        int started = Bukkit.getCurrentTick();
        task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int step;
            @Override public void run() {
                if (!camera.isOnline() || camera.getGameMode() != GameMode.SPECTATOR
                        || !camera.getWorld().getName().equals(stop.world)
                        || !eligible(camera, stop, appearance) || Bukkit.getCurrentTick() - started >= 20L * seconds
                        || camera.getLocation().distanceSquared(new Location(camera.getWorld(), stop.x, stop.y, stop.z)) > 36) {
                    clear();
                    return;
                }
                long chunk = org.bukkit.Chunk.getChunkKey(((int) Math.floor(stop.x)) >> 4, ((int) Math.floor(stop.z)) >> 4);
                if (!camera.isChunkSent(chunk)) {
                    if (packets != null || ++step >= 5) clear();
                    return;
                }
                try {
                    if (packets == null) {
                        packets = new EchoPackets(camera);
                        packets.spawn(stop, appearance);
                        step = 0;
                        MessageUtils.showTitleLargeSmall(camera, stop.name, "§fさんの冒険の記録");
                    } else {
                        float offset = (float) (Math.sin(++step * 0.65) * 24);
                        packets.look(stop.yaw + offset, stop.pitch);
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    unsupported = true;
                    clear();
                    plugin.getLogger().warning("[Echo] 表示を停止しました: " + failure.getClass().getSimpleName());
                }
            }
        }, 5L, 15L);
    }

    void moved(Player player, Location destination) {
        if (player == viewer && (destination == null || !destination.getWorld().equals(anchor.getWorld())
                || destination.distanceSquared(anchor) > 1.0)) clear();
    }

    void leave(UUID player) {
        if (player.equals(owner) || (viewer != null && player.equals(viewer.getUniqueId()))) clear();
    }

    void clear() {
        if (task != null) task.cancel();
        task = null;
        EchoPackets old = packets;
        packets = null;
        viewer = null;
        anchor = null;
        owner = null;
        if (old != null) {
            try {
                old.remove();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                plugin.getLogger().warning("[Echo] 表示解除パケット送信失敗");
            }
        }
    }
}

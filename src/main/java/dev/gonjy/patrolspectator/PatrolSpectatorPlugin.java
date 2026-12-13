package dev.gonjy.patrolspectator;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class PatrolSpectatorPlugin extends JavaPlugin {

    // サブモジュール
    private AutoEventSystem autoEventSystem;
    private EngagementSystem engagementSystem;
    private GameModeEnforcer gameModeEnforcer;
    private ParticipationManager participationManager;
    private PatrolManager patrolManager;
    private RankingDisplaySystem rankingDisplaySystem;
    private RescueManager rescueManager;
    private EscapeManager escapeManager;
    private TeleportRequestManager teleportRequestManager;
    private SpawnResetManager spawnResetManager;
    private SpawnHazardCleanupManager spawnHazardCleanupManager;
    private ServerSettingsGuard serverSettingsGuard;

    private EndResetManager endResetManager;
    private YouTubeManager youTubeManager;
    private DiscordWebhookClient discordWebhookClient;
    private BountyManager bountyManager;
    private EndGameManager endGameManager;
    private GistSyncManager gistSyncManager;
    private EngagementBroadcaster engagementBroadcaster;

    // タイトル/音の設定
    public static class TitleConf {
        public boolean enabled;
        public int fadeIn;
        public int stay;
        public int fadeOut;
    }

    public static class SoundConf {
        public boolean enabled;
        public String type;
        public float volume;
        public float pitch;
    }

    private TitleConf titleConf;
    private SoundConf spectateSoundConf;

    // 観光巡り config
    public static class TourConf {
        public boolean enabled;
        public int dwellSeconds;
        public String file;
        public boolean useArmorStandPOIs;
        public String armorStandTag;
        public int autogenPoints;
        public int autogenRadius;
        public double autogenYOffset;
        public boolean recentPlayersEnabled;
        public int recentPlayersMaxEntries;
        public int recentPlayersRetentionDays;
        public int recentPlayersDwellSeconds;
    }

    public static class PerformanceConf {
        public boolean lowSpecMode;
        public int minIntervalSeconds;
        public int maxCameraMovesPerMinute;
        public boolean disableWorldScan;
        public boolean disableAutoEventWhilePatrol;
        public boolean debugLog;
        public int trackingUpdateIntervalTicks;
        public boolean disableLoadPause;
        public boolean deferCameraMovesOnHighLoad;
        public int highLoadRetrySeconds;
        public int forceViewDistance;
        public int forceSimulationDistance;
    }

    public static class AutoStartConf {
        public int idleSeconds;
        public boolean enabled;
        public String cameraPlayerName;
        public int dwellSeconds;
    }

    public static class ChunkPreLoadingConf {
        public boolean enabled;
        public int secondsBefore;
    }

    private TourConf tourConf;
    private PerformanceConf performanceConf;
    private AutoStartConf autoStartConf;
    private ChunkPreLoadingConf chunkPreLoadingConf;
    private int patrolIntervalSeconds;
    @SuppressWarnings("unused") // Reserved for future use, loaded from config
    private boolean announce;

    // 保護情報
    private ProtectionData protectionData;

    // 参加回数・ランキング
    private PlayerStatsStorage statsStorage;

    private TickMonitor tickMonitor;
    private dev.gonjy.patrolspectator.dungeon.DungeonManager dungeonManager;
    private dev.gonjy.patrolspectator.dungeon.DungeonStatsStorage dungeonStatsStorage;
    private dev.gonjy.patrolspectator.dungeon.DungeonBuilder dungeonBuilder;
    private dev.gonjy.patrolspectator.dungeon.TrapRunner trapRunner;
    private dev.gonjy.patrolspectator.dungeon.DungeonLootSystem dungeonLootSystem;
    private dev.gonjy.patrolspectator.dungeon.DungeonBossSystem dungeonBossSystem;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (BedrockInteractionPerformanceMigration.apply(getConfig())) {
            saveConfig();
            getLogger().info("[Performance] BE版の操作応答を優先する軽量設定へ旧標準値を移行しました。");
        }
        // 観光地リストはPatrolManager側で動的に初期生成・保存されるように変更しました

        loadConfigValues();
        applyWorldPerformanceSettings();
        new PaperSparkGuard(this).apply();
        serverSettingsGuard = new ServerSettingsGuard(this);
        serverSettingsGuard.start();

        // 保護データの初期化
        protectionData = new ProtectionData(this);

        // クラウド同期 (GitHub Gist)
        gistSyncManager = new GistSyncManager(this);
        if (gistSyncManager.isConfigured()) {
            gistSyncManager.pull();
        }

        // ストレージ
        statsStorage = new PlayerStatsStorage(this);

        // サブシステム初期化
        // Discord Integration (Early init for dependency injection)
        discordWebhookClient = new DiscordWebhookClient(this);
        discordWebhookClient.reload();

        engagementSystem = new EngagementSystem(this);
        gameModeEnforcer = new GameModeEnforcer(this);
        autoEventSystem = new AutoEventSystem(this);
        participationManager = new ParticipationManager(this, statsStorage);
        rankingDisplaySystem = new RankingDisplaySystem(this, statsStorage);
        rescueManager = new RescueManager(this);
        getServer().getPluginManager().registerEvents(rescueManager, this);
        escapeManager = new EscapeManager(this);
        getServer().getPluginManager().registerEvents(escapeManager, this);
        teleportRequestManager = new TeleportRequestManager(this);
        getServer().getPluginManager().registerEvents(teleportRequestManager, this);
        endResetManager = new EndResetManager(this);
        endGameManager = new EndGameManager(this, statsStorage, discordWebhookClient);

        // 死の迷宮システム初期化
        dungeonManager = new dev.gonjy.patrolspectator.dungeon.DungeonManager(this);
        dungeonStatsStorage = new dev.gonjy.patrolspectator.dungeon.DungeonStatsStorage(this);
        trapRunner = new dev.gonjy.patrolspectator.dungeon.TrapRunner(this, dungeonManager);
        dungeonBuilder = new dev.gonjy.patrolspectator.dungeon.DungeonBuilder(this, dungeonManager);
        dungeonLootSystem = new dev.gonjy.patrolspectator.dungeon.DungeonLootSystem();
        dungeonBossSystem = new dev.gonjy.patrolspectator.dungeon.DungeonBossSystem();
        spawnHazardCleanupManager = new SpawnHazardCleanupManager(this);
        getServer().getPluginManager().registerEvents(spawnHazardCleanupManager, this);
        spawnHazardCleanupManager.start();
        spawnResetManager = new SpawnResetManager(this, dungeonManager, spawnHazardCleanupManager);

        // YouTube接続前でも案内タスクを安全に開始できるよう、参照だけ先に用意する。
        youTubeManager = new YouTubeManager(this);
        discordWebhookClient.setStreamUrlSupplier(youTubeManager::watchUrl);

        // Engagement Broadcaster
        engagementBroadcaster = new EngagementBroadcaster(this, youTubeManager::watchUrl);
        engagementBroadcaster.start();

        // イベントリスナーの登録
        getServer().getPluginManager().registerEvents(new RankingEventListener(statsStorage, engagementSystem), this);
        getServer().getPluginManager().registerEvents(
                new dev.gonjy.patrolspectator.dungeon.DungeonListener(this, dungeonManager, dungeonStatsStorage,
                        trapRunner),
                this);
        if (getConfig().getBoolean("safety_guard.enabled", true)) {
            getServer().getPluginManager().registerEvents(new SafetyGuard(this), this);
            getLogger().info("[SafetyGuard] 緩いサーバー保護を有効化しました（BAN・キックなし）。");
        }

        // PatrolManagerの初期化（依存関係を注入）
        patrolManager = new PatrolManager(this, engagementSystem, participationManager, gameModeEnforcer,
                rankingDisplaySystem);
        getServer().getPluginManager().registerEvents(patrolManager, this);
        if (getConfig().getBoolean("patrol.mirrorObservedContainers", false)) {
            getServer().getPluginManager().registerEvents(new SpectatedInventoryMirror(this, patrolManager), this);
        }

        // ルール適用（Bedrock/Java 1.21.11+ 対応）
        engagementSystem.applyServerRules();

        // 観光地ロード
        patrolManager.loadTouristLocations();

        // パトロール状態の復元
        patrolManager.loadPatrolState();

        // 死の迷宮の自動生成チェック（enabled かつ built=false なら自動生成）
        if (dungeonManager.isEnabled() && !dungeonManager.isBuilt()) {
            getServer().getScheduler().runTaskLater(this, () -> {
                StringBuilder safetyReport = new StringBuilder();
                if (dungeonManager.overlapsWorldSpawn() || !dungeonManager.scanForSafety(safetyReport)) {
                    getLogger().warning("[Dungeon] スポーン付近または既存構造を検知したため、自動生成を中止しました。管理者が設置場所を確認してください。");
                    return;
                }
                getLogger().info("[Dungeon] 迷宮が未生成のため、自動生成を開始します...");
                dungeonBuilder.buildB1();
            }, 100L); // 起動直後の負荷を避けるため5秒待機
        } else if (dungeonManager.isEnabled()) {
            // built=true の旧迷宮にも入口が存在するとは限らないため、小範囲の入口だけ毎回補修する。
            getServer().getScheduler().runTaskLater(this, () -> {
                Location center = dungeonManager.getCenter();
                if (center != null && center.getWorld() != null && !dungeonManager.overlapsWorldSpawn()) {
                    dungeonBuilder.buildEntranceGate(center.getWorld(), center.getBlockX() - 30,
                            center.getBlockY(), center.getBlockZ() - 30);
                    patrolManager.addDungeonLocations(dungeonManager);
                    getLogger().info("[Dungeon] 生成済み迷宮の正面入口を確認・補修しました。");
                }
            }, 100L);
        }

        // MessageUtils初期化
        MessageUtils.init(titleConf);

        // コマンド登録
        PatrolCommand patrolCmd = new PatrolCommand(this, patrolManager, rankingDisplaySystem, rescueManager,
                teleportRequestManager, spawnResetManager, escapeManager,
                new ServerDiagnosticsService(this, patrolManager));
        if (getCommand("patrol") != null) {
            getCommand("patrol").setExecutor(patrolCmd);
            getCommand("patrol").setTabCompleter(patrolCmd);
        } else {
            getLogger().warning("Command 'patrol' not found in plugin.yml!");
        }

        // Stats コマンド登録
        if (getCommand("stats") != null) {
            getCommand("stats").setExecutor(new StatsCommand(this, engagementSystem));
        } else {
            getLogger().warning("Command 'stats' not found in plugin.yml!");
        }

        // Dungeon コマンド登録
        dev.gonjy.patrolspectator.dungeon.DungeonCommand dungeonCmd = new dev.gonjy.patrolspectator.dungeon.DungeonCommand(
                dungeonManager);
        if (getCommand("dungeon") != null) {
            getCommand("dungeon").setExecutor(dungeonCmd);
            getCommand("dungeon").setTabCompleter(dungeonCmd);
        } else {
            getLogger().warning("Command 'dungeon' not found in plugin.yml!");
        }

        // 自動イベントシステムの開始
        autoEventSystem.startAutoEvents();

        // ゲームモード強制システムの開始 (パトロール外でもサバイバルを維持)
        gameModeEnforcer.start();

        // ルール定期適用タスク（3分間隔に緩和）
        getServer().getScheduler().runTaskTimer(this, () -> {
            engagementSystem.applyServerRulesQuietly();
        }, 3600L, 3600L);

        // エンゲージメント（マイルストーン/ランク）定期チェックタスク（1分間隔に短縮）
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                engagementSystem.checkEngagement(p);
            }
        }, 1200L, 1200L);

        if (getConfig().getBoolean("discord.enabled", true)) {
            getServer().getPluginManager().registerEvents(new DiscordListener(this, discordWebhookClient), this);
            getLogger().info("[Discord] Integration enabled.");

            // Stats Backup Task
            if (getConfig().getBoolean("discord.backup.enabled", true)) {
                int intervalHours = getConfig().getInt("discord.backup.interval_hours", 6);
                getServer().getScheduler().runTaskTimerAsynchronously(this, this::backupStats,
                        20 * 60 * 10L, // 10分後に初回実行
                        20L * 3600 * intervalHours);
            }
        }

        // GitHub Periodic Sync
        if (gistSyncManager.isOperational()) {
            int intervalHours = getConfig().getInt("github.syncIntervalHours", 1);
            if (intervalHours > 0) {
                getServer().getScheduler().runTaskTimerAsynchronously(this, gistSyncManager::push,
                        20L * 3600 * intervalHours, 20L * 3600 * intervalHours);
                getLogger().info("[CloudSync] Periodic push scheduled every " + intervalHours + " hours.");
            }
        }

        // YouTube Integration
        youTubeManager.start();
        getServer().getPluginManager().registerEvents(new YouTubeChatListener(youTubeManager), this);

        // Auto Start Listener
        if (autoStartConf.enabled) {
            getLogger().info("AutoStart is enabled for camera player: " + autoStartConf.cameraPlayerName);
            getServer().getPluginManager().registerEvents(new org.bukkit.event.Listener() {
                @org.bukkit.event.EventHandler
                public void onPlayerJoin(org.bukkit.event.player.PlayerJoinEvent event) {
                    Player joinedPlayer = event.getPlayer();
                    String playerName = joinedPlayer.getName();
                    if (playerName.equalsIgnoreCase(autoStartConf.cameraPlayerName)) {
                        getLogger().info("Camera player " + playerName + " joined. Starting patrol in 40 ticks...");
                        // Delay slightly to ensure player is fully logged in
                        getServer().getScheduler().runTaskLater(PatrolSpectatorPlugin.this, () -> {
                            if (joinedPlayer.isOnline() && patrolManager.canAutoStart()) {
                                // ログイン地点（実際の現在地）を開始地点として使用するため、startLocationは設定しない
                                // (startPatrol内部で camera.getLocation() が自動使用される)
                                patrolManager.startPatrol(joinedPlayer, autoStartConf.dwellSeconds);
                            } else if (!joinedPlayer.isOnline()) {
                                getLogger().warning(
                                        "Camera player " + playerName + " is no longer online. AutoStart aborted.");
                            }
                        }, 40L);
                    }
                }
            }, this);
            if (autoStartConf.idleSeconds > 0) {
                IdlePatrolStart idleStart = new IdlePatrolStart(autoStartConf.idleSeconds);
                getServer().getScheduler().runTaskTimer(this, () -> {
                    Player camera = getServer().getPlayerExact(autoStartConf.cameraPlayerName);
                    org.bukkit.Location view = camera != null && patrolManager.canAutoStart()
                            ? camera.getLocation() : null;
                    if (idleStart.check(view, System.nanoTime())) {
                        patrolManager.startPatrol(camera, autoStartConf.dwellSeconds);
                    }
                }, 20L, 20L);
            }
        } else {
            getLogger().info("AutoStart is disabled.");
        }

        // Bounty System
        bountyManager = new BountyManager(this);
        if (getCommand("bounty") != null) {
            getCommand("bounty").setExecutor(new BountyCommand(bountyManager));
        } else {
            getLogger().warning("Command 'bounty' not found in plugin.yml!");
        }

        // Create TickMonitor
        this.tickMonitor = new TickMonitor(this);
        this.tickMonitor.start();

        getLogger().info("========================================");
        getLogger().info("PatrolSpectatorPlugin v" + getPluginMeta().getVersion());

        // Log Git Commit Hash
        logGitInfo();

        getLogger().info("PatrolSpectatorPlugin has been enabled!");
        getLogger().info("========================================");
    }

    boolean areCoreSystemsInitialized() {
        return patrolManager != null && participationManager != null && rankingDisplaySystem != null
                && statsStorage != null && rescueManager != null && escapeManager != null
                && teleportRequestManager != null && dungeonManager != null && endResetManager != null;
    }

    /**
     * プラグインの設定と統計データを再読み込みします。
     */
    public void reloadPlugin() {
        reloadConfig();
        loadConfigValues();
        applyWorldPerformanceSettings();
        
        // 統計データの再読み込みとレガシー反映
        if (statsStorage != null) {
            statsStorage.saveSync(); // 現在のデータを一旦保存
            statsStorage.applyLegacyStatsFromConfig();
        }
        
        // Discordクライアントの更新
        if (discordWebhookClient != null) {
            discordWebhookClient.reload();
        }

        // エンゲージメント放送の再開
        if (engagementBroadcaster != null) {
            engagementBroadcaster.start();
        }

        if (serverSettingsGuard != null) {
            serverSettingsGuard.start();
        }
        
        // クラウド同期マネージャーの再生成（トークン等が変わった可能性のため）
        gistSyncManager = new GistSyncManager(this);
        
        getLogger().info("[Patrol] Configuration and legacy stats reloaded.");
    }

    /**
     * 設定された描画距離とシミュレーション距離をすべてのワールドに強制適用します。
     */
    public void applyWorldPerformanceSettings() {
        if (performanceConf == null) return;
        int forceVD = performanceConf.forceViewDistance;
        int forceSD = performanceConf.forceSimulationDistance;

        if (forceVD > 0 || forceSD > 0) {
            for (org.bukkit.World world : getServer().getWorlds()) {
                if (forceVD > 0) {
                    world.setViewDistance(forceVD);
                    getLogger().info("[Performance] Set view distance of " + world.getName() + " to " + forceVD);
                }
                if (forceSD > 0) {
                    world.setSimulationDistance(forceSD);
                    getLogger().info("[Performance] Set simulation distance of " + world.getName() + " to " + forceSD);
                }
            }
        }
    }

    private void logGitInfo() {
        try (java.io.InputStream is = getResource("git.properties")) {
            if (is != null) {
                Properties gitProps = new Properties();
                gitProps.load(is);
                String commitHash = gitProps.getProperty("git.commit.id.abbrev", "unknown");
                String buildTime = gitProps.getProperty("git.build.time", "unknown");
                getLogger().info("Commit: " + commitHash);
                getLogger().info("Build Time: " + buildTime);
            } else {
                getLogger().warning("git.properties not found in JAR");
            }
        } catch (Exception e) {
            getLogger().warning("Could not load git.properties: " + e.getMessage());
        }
    }

    public DiscordWebhookClient getDiscordWebhookClient() {
        return discordWebhookClient;
    }

    public BountyManager getBountyManager() {
        return bountyManager;
    }

    @Override
    public void onDisable() {
        if (patrolManager != null) {
            patrolManager.stopPatrol();
        }
        if (autoEventSystem != null)
            autoEventSystem.shutdown();
        if (gameModeEnforcer != null)
            gameModeEnforcer.shutdown();
        if (endGameManager != null)
            endGameManager.shutdown();
        if (engagementBroadcaster != null)
            engagementBroadcaster.stop();
        if (spawnHazardCleanupManager != null)
            spawnHazardCleanupManager.shutdown();
        if (serverSettingsGuard != null)
            serverSettingsGuard.stop();
        if (youTubeManager != null)
            youTubeManager.stop();

        // 最後にストレージ保存
        if (statsStorage != null) {
            statsStorage.flush();
        }
        if (participationManager != null) {
            participationManager.shutdown();
        }

        // 最後にクラウドへ保存
        if (gistSyncManager != null && gistSyncManager.isConfigured()) {
            gistSyncManager.push();
        }

        if (this.tickMonitor != null) {
            this.tickMonitor.stop();
        }

        getLogger().info("PatrolSpectatorPlugin has been disabled!");
    }

    private void loadConfigValues() {
        reloadConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        patrolIntervalSeconds = getConfig().getInt("patrol.intervalSeconds", 10);
        announce = getConfig().getBoolean("patrol.announce", true); // 予約・今は未使用

        // titles
        titleConf = new TitleConf();
        titleConf.enabled = getConfig().getBoolean("patrol.titles.enabled", true);
        titleConf.fadeIn = getConfig().getInt("patrol.titles.fadeIn", 5);
        titleConf.stay = getConfig().getInt("patrol.titles.stay", 40);
        titleConf.fadeOut = getConfig().getInt("patrol.titles.fadeOut", 10);

        // sounds.onPlayerSpectate
        spectateSoundConf = new SoundConf();
        spectateSoundConf.enabled = getConfig().getBoolean("patrol.sounds.onPlayerSpectate.enabled", false);
        spectateSoundConf.type = getConfig().getString("patrol.sounds.onPlayerSpectate.type",
                "UI_TOAST_CHALLENGE_COMPLETE");
        spectateSoundConf.volume = (float) getConfig().getDouble("patrol.sounds.onPlayerSpectate.volume", 1.0);
        spectateSoundConf.pitch = (float) getConfig().getDouble("patrol.sounds.onPlayerSpectate.pitch", 1.2);

        // tour
        tourConf = new TourConf();
        tourConf.enabled = getConfig().getBoolean("patrol.tour.enabled", true);
        tourConf.dwellSeconds = getConfig().getInt("patrol.tour.dwellSeconds", 10);
        tourConf.file = getConfig().getString("patrol.tour.file", "tourist_locations.yml");
        tourConf.useArmorStandPOIs = getConfig().getBoolean("patrol.tour.useArmorStandPOIs", false);
        tourConf.armorStandTag = getConfig().getString("patrol.tour.armorStandTag", "patrol_poi");
        tourConf.autogenPoints = getConfig().getInt("patrol.tour.autogen.points", 6);
        tourConf.autogenRadius = getConfig().getInt("patrol.tour.autogen.radius", 60);
        tourConf.autogenYOffset = getConfig().getDouble("patrol.tour.autogen.yOffset", 0.0);
        tourConf.recentPlayersEnabled = getConfig().getBoolean("patrol.tour.recentPlayers.enabled", true);
        tourConf.recentPlayersMaxEntries = getConfig().getInt("patrol.tour.recentPlayers.maxEntries", 10);
        tourConf.recentPlayersRetentionDays = getConfig().getInt("patrol.tour.recentPlayers.retentionDays", 30);
        tourConf.recentPlayersDwellSeconds = getConfig().getInt("patrol.tour.recentPlayers.dwellSeconds", 10);

        // performance
        performanceConf = new PerformanceConf();
        performanceConf.lowSpecMode = getConfig().getBoolean("performance.lowSpecMode", false);
        performanceConf.minIntervalSeconds = getConfig().getInt("performance.minIntervalSeconds", 60);
        performanceConf.maxCameraMovesPerMinute = getConfig().getInt("performance.maxCameraMovesPerMinute", 3);
        performanceConf.disableWorldScan = getConfig().getBoolean("performance.disableWorldScan", false);
        performanceConf.disableAutoEventWhilePatrol = getConfig().getBoolean("performance.disableAutoEventWhilePatrol",
                false);
        performanceConf.debugLog = getConfig().getBoolean("performance.debugLog", false);
        performanceConf.trackingUpdateIntervalTicks = getConfig().getInt("patrol.trackingUpdateIntervalTicks", 4);
        performanceConf.disableLoadPause = getConfig().getBoolean("performance.disableLoadPause", false);
        performanceConf.deferCameraMovesOnHighLoad = getConfig().getBoolean(
                "performance.deferCameraMovesOnHighLoad", true);
        performanceConf.highLoadRetrySeconds = Math.max(1,
                getConfig().getInt("performance.highLoadRetrySeconds", 5));
        performanceConf.forceViewDistance = getConfig().getInt("performance.forceViewDistance", -1);
        performanceConf.forceSimulationDistance = getConfig().getInt("performance.forceSimulationDistance", -1);

        // autoStart
        autoStartConf = new AutoStartConf();
        autoStartConf.enabled = getConfig().getBoolean("patrol.autoStart.enabled", true);
        autoStartConf.idleSeconds = Math.max(0, getConfig().getInt("patrol.autoStart.idleSeconds", 60));
        autoStartConf.cameraPlayerName = getConfig().getString("patrol.autoStart.cameraPlayerName", "OtouGame");
        autoStartConf.dwellSeconds = Math.max(3,
                getConfig().getInt("patrol.autoStart.dwellSeconds", 10));

        // chunkPreLoading
        chunkPreLoadingConf = new ChunkPreLoadingConf();
        chunkPreLoadingConf.enabled = getConfig().getBoolean("patrol.chunkPreLoading.enabled", true);
        chunkPreLoadingConf.secondsBefore = getConfig().getInt("patrol.chunkPreLoading.secondsBefore", 3);
    }

    // —— ここから公共API（他クラスから呼ばれる） ——

    public TitleConf getTitleConf() {
        return titleConf;
    }

    public SoundConf getSpectateSoundConf() {
        return spectateSoundConf;
    }

    public TourConf getTourConf() {
        return tourConf;
    }

    public PerformanceConf getPerformanceConf() {
        return performanceConf;
    }

    public AutoStartConf getAutoStartConf() {
        return autoStartConf;
    }

    public ChunkPreLoadingConf getChunkPreLoadingConf() {
        return chunkPreLoadingConf;
    }

    public ProtectionData getProtectionData() {
        return protectionData;
    }

    public PlayerStatsStorage getStatsStorage() {
        return statsStorage;
    }

    public ParticipationManager getParticipationManager() {
        return participationManager;
    }

    public JavaPlugin getPlugin() {
        return this;
    }

    public PatrolManager getPatrolManager() {
        return patrolManager;
    }

    public AutoEventSystem getAutoEventSystem() {
        return autoEventSystem;
    }

    public EndResetManager getEndResetManager() {
        return endResetManager;
    }

    public EndGameManager getEndGameManager() {
        return endGameManager;
    }

    public TickMonitor getTickMonitor() {
        return tickMonitor;
    }

    public GameModeEnforcer getGameModeEnforcer() {
        return gameModeEnforcer;
    }

    public int getPatrolIntervalSeconds() {
        return patrolIntervalSeconds;
    }

    // ランキング用：イベントポイント付与（存在しなかったので用意）
    public void addEventPointsToRanking(UUID uuid, int add, String reason) {
        if (uuid == null || statsStorage == null)
            return;
        statsStorage.addEventPoint(uuid, add, reason);
    }

    // 参加者名の保存（存在しなかったので用意）
    public void ensurePlayerNameSaved(UUID uuid, String name) {
        if (uuid == null || name == null || name.isEmpty() || statsStorage == null)
            return;
        statsStorage.ensureName(uuid, name);
    }

    public EngagementSystem getEngagementSystem() {
        return engagementSystem;
    }

    public dev.gonjy.patrolspectator.dungeon.DungeonManager getDungeonManager() {
        return dungeonManager;
    }

    public dev.gonjy.patrolspectator.dungeon.DungeonStatsStorage getDungeonStatsStorage() {
        return dungeonStatsStorage;
    }

    public dev.gonjy.patrolspectator.dungeon.DungeonBuilder getDungeonBuilder() {
        return dungeonBuilder;
    }

    public dev.gonjy.patrolspectator.dungeon.TrapRunner getTrapRunner() {
        return trapRunner;
    }

    public dev.gonjy.patrolspectator.dungeon.DungeonLootSystem getDungeonLootSystem() {
        return dungeonLootSystem;
    }

    public dev.gonjy.patrolspectator.dungeon.DungeonBossSystem getDungeonBossSystem() {
        return dungeonBossSystem;
    }

    // 死亡保護の延長（存在しなかったので用意）
    public void extendProtectionDuration(UUID uuid, long extraMillis) {
        protectionData.extend(uuid, extraMillis);
    }

    /**
     * 現在の統計情報をDiscordにバックアップとして送信します。
     */
    public void backupStats() {
        if (statsStorage == null || discordWebhookClient == null)
            return;

        // 最新の状態をディスクに同期
        statsStorage.saveSync();

        java.io.File statsFile = new java.io.File(getDataFolder(), "player_stats.yml");
        if (statsFile.exists()) {
            String serverName = Bukkit.getServer().getName();
            String timestamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
            discordWebhookClient.sendFile(statsFile, "📊 **Periodic Ranking Backup**\n" +
                    "> Server: `" + serverName + "`\n" +
                    "> Time: `" + timestamp + "`\n" +
                    "> Version: `v" + getPluginMeta().getVersion() + "`");
        }
    }
}

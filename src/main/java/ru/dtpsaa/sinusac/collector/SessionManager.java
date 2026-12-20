package ru.dtpsaa.sinusac.collector;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import ru.dtpsaa.sinusac.SinusAC;
import ru.dtpsaa.sinusac.config.PluginConfig;
import ru.dtpsaa.sinusac.model.Frame;
import ru.dtpsaa.sinusac.model.PlayerSession;
import ru.dtpsaa.sinusac.util.ApiClient;

public class SessionManager {

    private final SinusAC plugin;
    private final ApiClient apiClient;
    private PluginConfig pluginConfig;
    private final Logger logger;
    private long serverTick = 0L;

    private final Map<UUID, PlayerSession> sessions = new ConcurrentHashMap<>();

    private final Map<UUID, String> platformCache = new ConcurrentHashMap<>();

    private final Set<UUID> combatInFlight = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastCombatRequestTick = new ConcurrentHashMap<>();

    private final Map<UUID, List<Double>> suspicionHistory = new ConcurrentHashMap<>();

    private BukkitTask tickTask;
    private boolean floodgateAvailable = false;
    private Object floodgateApi;
    private Method isFloodgatePlayer;

    public SessionManager(SinusAC plugin, ApiClient apiClient, PluginConfig pluginConfig) {
        this.plugin = plugin;
        this.apiClient = apiClient;
        this.pluginConfig = pluginConfig;
        this.logger = plugin.getLogger();

        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            this.floodgateApi = apiClass.getMethod("getInstance").invoke(null);
            this.isFloodgatePlayer = apiClass.getMethod("isFloodgatePlayer", UUID.class);
            this.floodgateAvailable = true;
            this.logger.info("Floodgate API обнаружен. Bedrock-игроки исключены из проверок.");
        } catch (Throwable ignored) {
            this.logger.info("Floodgate не найден, все игроки определяются как java.");
        }

        this.tickTask = plugin.getServer().getScheduler()
                .runTaskTimer((Plugin) plugin, () -> this.serverTick++, 1L, 1L);
    }

    public String getPlatform(UUID uuid) {
        return this.platformCache.computeIfAbsent(uuid, id -> {
            if (!this.floodgateAvailable)
                return "java";
            try {
                boolean bedrock = (boolean) this.isFloodgatePlayer.invoke(this.floodgateApi, id);
                return bedrock ? "bedrock" : "java";
            } catch (Throwable e) {
                return "unknown";
            }
        });
    }

    public PlayerSession getOrCreate(Player player) {
        return this.sessions.computeIfAbsent(player.getUniqueId(), uuid ->
                new PlayerSession(uuid, player.getName(),
                        this.pluginConfig.getMaxFrames(),
                        this.pluginConfig.getGcdHistorySize()));
    }

    public void onPlayerMove(Player player, float yaw, float pitch) {
        if (!this.plugin.isReady() || !getPlatform(player.getUniqueId()).equals("java"))
            return;
        if (!this.pluginConfig.isCheckEnabled("combat")) return;
        collectMovement(player, yaw, pitch);
    }

    private PlayerSession collectMovement(Player player, float yaw, float pitch) {
        UUID uuid = player.getUniqueId();
        PlayerSession session = getOrCreate(player);
        if (this.pluginConfig.isExtrasEnabled()) {
            AimExtras.Aim aim = null;
            try {
                aim = AimExtras.nearest(player, yaw, pitch);
            } catch (Throwable ignored) {
                // extras are best-effort; never break frame collection
            }
            session.addMovement(yaw, pitch, true, (int) this.serverTick, aim);
        } else {
            session.addMovement(yaw, pitch, true);
        }

        return session;
    }

    private boolean study() {
        return observeOnly() && this.plugin.getConfig().getBoolean("study.enabled", false);
    }

    public boolean observeOnly() {
        return this.plugin.getConfig().getBoolean("checks.combat.observe-only", false);
    }

    public void onPlayerAttack(Player attacker, Player target, double damage, String skip) {
        if (!this.plugin.isReady() || !this.pluginConfig.isCheckEnabled("combat"))
            return;
        UUID uuid = attacker.getUniqueId();
        if (!getPlatform(uuid).equals("java"))
            return;
        if (skip != null) {
            return;
        }
        PlayerSession session = collectMovement(attacker,
                attacker.getLocation().getYaw(), attacker.getLocation().getPitch());

        if (study()) session.markHit(target.getEntityId());
        if (session.getFrameCount() < this.pluginConfig.getMinFrames())
            return;


        int interval = this.pluginConfig.getCombatRequestIntervalTicks();
        long lastRequest = this.lastCombatRequestTick.getOrDefault(uuid, -((long) interval));
        if (this.serverTick - lastRequest < interval || !this.combatInFlight.add(uuid))
            return;
        this.lastCombatRequestTick.put(uuid, this.serverTick);

        analyzeSession(session.name, uuid, session.combatFrames(System.nanoTime()),
                getPlatform(uuid), null, true);
    }

    public void onSwing(Player player) {
        if (!this.plugin.isReady() || !this.pluginConfig.isExtrasEnabled()
                || !getPlatform(player.getUniqueId()).equals("java"))
            return;
        getOrCreate(player).noteSwing();
    }

    public void onAttackAttempt(Player player) {
        if (!this.plugin.isReady() || !this.pluginConfig.isExtrasEnabled()
                || !getPlatform(player.getUniqueId()).equals("java"))
            return;
        getOrCreate(player).noteAttack();
    }

    public void onPlayerQuit(UUID uuid) {
        this.sessions.remove(uuid);
        this.platformCache.remove(uuid);
        this.suspicionHistory.remove(uuid);
        this.combatInFlight.remove(uuid);
        this.lastCombatRequestTick.remove(uuid);

    }

    private void analyzeSession(String playerName, UUID uuid, List<Frame> frames,
                                String platform, CommandSender notifySender,
                                boolean releaseCombatSlot) {
        boolean observingAtSend = observeOnly();
        PlayerSession origin = this.sessions.get(uuid);
        if (origin == null) return;
        boolean track = study() && releaseCombatSlot;
        long bout = origin.fightStart;
        long sentEnd = origin.sequence();
        long sentAt = System.nanoTime();
        this.apiClient.analyzeAsync(frames, "combat", platform, playerName, origin.streamId, sentEnd,
                track ? uuid : null, bout)
                .whenComplete((result, error) -> this.plugin.runOnMainThread(() -> {
                    if (this.sessions.get(uuid) != origin) return;
                    if (releaseCombatSlot) this.combatInFlight.remove(uuid);
                    if (observingAtSend != observeOnly() || (track && bout != origin.fightStart)) return;
                    if (releaseCombatSlot && error == null && result != null && !result.noModel)
                        origin.acknowledgeCombat(sentEnd, sentAt);
                    if (error == null && result != null)
                        handleAnalysis(playerName, uuid, frames, platform, notifySender, result);
                }));
    }

    private void showAssessment(PlayerSession session, com.google.gson.JsonObject data) {
        String state = data.get("state").getAsString();
        boolean changed = !session.studyState.equals(state);
        session.studyState = state;
        long now = System.nanoTime();
        long repeat = Math.max(0, plugin.getConfig().getInt("study.repeat-seconds", 30)) * 1000000000L;
        String msg = CombatAlert.render(session.name, data, plugin.getMessages()::get);
        logger.info(org.bukkit.ChatColor.stripColor(msg));
        // Limit repeated chat alerts only. Keep every accepted assessment in the server log.
        if (!changed && session.lastAlertNanos != 0 && now-session.lastAlertNanos < repeat) return;
        session.lastAlertNanos = now;
        if (plugin.isAlertsEnabled())
            for (Player staff : plugin.getServer().getOnlinePlayers())
                if (staff.hasPermission("sinusac.alerts")) staff.sendMessage(msg);
    }

    private void handleAnalysis(String playerName, UUID uuid, List<Frame> frames,
                                String platform, CommandSender notifySender,
                                ApiClient.AnalysisResult result) {
            if (result == null || result.noModel || !this.pluginConfig.isCheckEnabled("combat"))
                return;

            if (study() && notifySender == null && result.assessment != null) {
                PlayerSession playerSession = this.sessions.get(uuid);
                if (playerSession == null) return;
                String state = result.assessment.get("state").getAsString();
                if (state.equals("duplicate")) return;
                showAssessment(playerSession, result.assessment);
                List<Double> scores = suspicionHistory.computeIfAbsent(uuid, k -> new ArrayList<>());
                scores.add(result.probability);
                if (scores.size() > 20) scores.remove(0);
                Player target = plugin.getServer().getPlayer(uuid);
                if (target != null && plugin.getHoloManager() != null && plugin.getHoloManager().hasViewers())
                    plugin.getHoloManager().update(target, new ArrayList<>(scores), result.probability);
                return;
            }
            if (result.buffering)
                return;

            boolean observe = observeOnly();
            double probability = observe ? result.streamMean : result.probability;
            double percentage = probability * 100.0D;

            PlayerSession session = this.sessions.get(uuid);
            if (session == null)
                return;

            List<Double> history = this.suspicionHistory.computeIfAbsent(uuid, k -> new ArrayList<>());
            history.add(probability);
            if (history.size() > 20)
                history.remove(0);

            double avgProb = history.stream().mapToDouble(Double::doubleValue).average().orElse(0.0D);

            if (this.plugin.getHoloManager() != null && this.plugin.getHoloManager().hasViewers()) {
                Player target = this.plugin.getServer().getPlayer(uuid);
                if (target != null) {
                    final List<Double> histSnap = new ArrayList<>(history);
                    final double avg = avgProb;
                    this.plugin.getHoloManager().update(target, histSnap, avg);
                }
            }

            double alertThreshold    = this.pluginConfig.getAlertThreshold("combat");
            double notifyThreshold   = this.pluginConfig.getNotifyThreshold("combat");
            double autoFlagThreshold = this.pluginConfig.getAutoFlagThreshold("combat");
            int maxVl                = this.pluginConfig.getMaxVl();

            boolean isVlPoint   = (probability >= notifyThreshold);
            boolean isAutoFlag  = (probability >= autoFlagThreshold);
            boolean shouldAlert = (probability >= alertThreshold);

            if (study()) {
                isVlPoint = false;
                isAutoFlag = false;
            }
            if (isVlPoint) {
                session.addVl();
            } else if (probability < 0.3D && session.getVl() > 0) {
                session.setVl(session.getVl() - 1);
            }

            int currentVl = session.getVl();

            String verdict;
            if (isAutoFlag) {
                verdict = "(" + this.plugin.getMessages().get("verdict.auto") + ")";
            } else if (currentVl >= maxVl) {
                verdict = "(" + this.plugin.getMessages().get("verdict.vl") + ")";
            } else if (isVlPoint) {
                verdict = "(" + this.plugin.getMessages().get("verdict.flag") + ")";
            } else {
                verdict = "(" + this.plugin.getMessages().get("verdict.legit") + ")";
            }

            this.logger.info(String.format("[%s | %s | %.1f%% | VL: %d/%d]",
                    playerName, verdict, percentage, currentVl, maxVl));

            if (shouldAlert || notifySender != null) {
                String msg = this.plugin.getMessages().get("notify.combat")
                        .replace("{player}", playerName)
                        .replace("{platform}", platform)
                        .replace("{verdict}", verdict)
                        .replace("{prob}", String.format("%.1f", percentage))
                        .replace("{vl}", String.valueOf(currentVl))
                        .replace("{max_vl}", String.valueOf(maxVl));

                if (this.plugin.isAlertsEnabled()) {
                    this.plugin.getServer().getOnlinePlayers().stream()
                            .filter(p -> p.hasPermission("sinusac.alerts"))
                            .forEach(p -> p.sendMessage(msg));
                }
                if (notifySender != null)
                    notifySender.sendMessage(msg);
            }

            if (observe) {
                if (isAutoFlag || currentVl >= maxVl) {
                    session.setVl(0);
                }
                return;
            }
            if (isAutoFlag || currentVl >= maxVl) {
                String reason = isAutoFlag ? "AUTO" : "VL";
                List<Frame> framesCopy = new ArrayList<>(frames);
                String platformFinal = platform;
                executePunishment(playerName, reason, currentVl, framesCopy, platformFinal, probability);
                session.setVl(0);
            }
    }

    private void executePunishment(String playerName, String reason, int vl,
                                   List<Frame> frames, String platform, double probability) {
        for (String cmd : this.pluginConfig.getPunishCommands()) {
            this.plugin.getServer().dispatchCommand(
                    this.plugin.getServer().getConsoleSender(),
                    cmd.replace("{player}", playerName)
                            .replace("{reason}", reason)
                            .replace("{vl}", String.valueOf(vl)));
        }
        this.logger.warning("[PUNISH] " + playerName + " | " + reason + " | " + String.format("%.1f%%", probability * 100));

        this.plugin.getServer().getScheduler().runTaskAsynchronously((Plugin) this.plugin, () ->
                this.apiClient.notifyBan(playerName, platform, reason, vl, probability, frames)
        );
    }

    public void forceAnalyze(Player player, CommandSender sender) {
        if (!"java".equals(getPlatform(player.getUniqueId()))) {
            sender.sendMessage(this.plugin.getMessages().get("java-only"));
            return;
        }
        PlayerSession session = getOrCreate(player);
        int have = session.getFrameCount();
        int need = this.pluginConfig.getMinFrames();
        if (have < need) {
            sender.sendMessage(this.plugin.getMessages().get("analysis.not-enough-frames")
                    .replace("{have}", String.valueOf(have))
                    .replace("{need}", String.valueOf(need))
                    .replace("{player}", player.getName()));
            return;
        }
        String platform = getPlatform(player.getUniqueId());
        sender.sendMessage(this.plugin.getMessages().get("analysis.analyzing")
                .replace("{player}", player.getName())
                .replace("{platform}", platform));
        analyzeSession(player.getName(), player.getUniqueId(),
                session.getFrames(), platform, sender, false);
    }

    public void flushAll() {
        if (this.tickTask != null)
            this.tickTask.cancel();
        this.sessions.clear();
        this.platformCache.clear();
        this.suspicionHistory.clear();
        this.combatInFlight.clear();
        this.lastCombatRequestTick.clear();
    }

    public int getActiveCount() {
        return this.sessions.size();
    }

    public List<String> listSessions() {
        List<String> result = new ArrayList<>();
        for (PlayerSession session : this.sessions.values()) {
            String label;
            label = "MONITORING";
            String platform = this.platformCache.getOrDefault(session.uuid, "java");
            List<Double> history = this.suspicionHistory.getOrDefault(session.uuid, List.of());
            double avg = history.stream().mapToDouble(Double::doubleValue).average().orElse(0.0D);

            result.add(String.format("%s [%s] | frames=%d | avg=%.1f%% | %s",
                    session.name, platform, session.getFrameCount(), avg * 100.0D, label));
        }
        return result;
    }

    public void updateConfig(PluginConfig config) {
        this.pluginConfig = config;
    }
}

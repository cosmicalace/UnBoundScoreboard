package com.unbound.scoreboard;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.lang.reflect.Method;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class UnBoundScoreboard extends JavaPlugin implements Listener {
    private final Map<UUID, Scoreboard> playerBoards = new HashMap<>();
    private final Map<UUID, List<Team>> playerLineTeams = new HashMap<>();
    private final Set<UUID> disabledPlayers = new HashSet<>();
    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0.00");

    private Object economyProvider;
    private Method economyBalanceMethod;
    private boolean vaultHookAttempted;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        tryHookVault();

        for (Player player : Bukkit.getOnlinePlayers()) {
            createBoard(player);
        }

        long interval = Math.max(1L, getConfig().getLong("settings.update-interval-ticks", 20L));
        Bukkit.getScheduler().runTaskTimer(this, this::updateAllBoards, 1L, interval);
        getLogger().info("UnBoundScoreboard enabled.");
    }

    @Override
    public void onDisable() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
        playerBoards.clear();
        playerLineTeams.clear();
        disabledPlayers.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            Player player = event.getPlayer();
            if (player.isOnline() && !disabledPlayers.contains(player.getUniqueId())) {
                createBoard(player);
            }
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        playerBoards.remove(id);
        playerLineTeams.remove(id);
        disabledPlayers.remove(id);
    }

    private void createBoard(Player player) {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) return;

        Scoreboard board = manager.getNewScoreboard();
        String title = color(getConfig().getString("scoreboard.title", "&3&l< UnBound >"));
        Objective objective = board.registerNewObjective("unbound", "dummy", title);
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        objective.numberFormat(NumberFormat.blank());

        List<String> lines = getConfig().getStringList("scoreboard.lines");
        List<Team> teams = new ArrayList<>();

        for (int i = 0; i < lines.size(); i++) {
            if (i >= ChatColor.values().length) {
                getLogger().warning("Scoreboard has more lines than supported unique entries.");
                break;
            }
            String entry = ChatColor.values()[i].toString();
            Team team = board.registerNewTeam("ub_line_" + i);
            team.addEntry(entry);
            team.setPrefix("");
            team.setSuffix("");
            objective.getScore(entry).setScore(lines.size() - i);
            teams.add(team);
        }

        UUID id = player.getUniqueId();
        playerBoards.put(id, board);
        playerLineTeams.put(id, teams);
        player.setScoreboard(board);
        updateBoard(player);
    }

    private void updateAllBoards() {
        if (economyProvider == null) tryHookVault();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (disabledPlayers.contains(player.getUniqueId())) continue;
            if (!playerBoards.containsKey(player.getUniqueId())) createBoard(player);
            else updateBoard(player);
        }
    }

    private void updateBoard(Player player) {
        UUID id = player.getUniqueId();
        Scoreboard board = playerBoards.get(id);
        List<Team> teams = playerLineTeams.get(id);
        if (board == null || teams == null) return;

        List<String> lines = getConfig().getStringList("scoreboard.lines");
        int count = Math.min(lines.size(), teams.size());
        for (int i = 0; i < count; i++) {
            teams.get(i).setPrefix(color(replacePlaceholders(lines.get(i), player)));
        }

        Objective objective = board.getObjective("unbound");
        if (objective != null) {
            objective.setDisplayName(color(getConfig().getString("scoreboard.title", "&3&l< UnBound >")));
            objective.numberFormat(NumberFormat.blank());
        }
    }

    private String replacePlaceholders(String input, Player player) {
        String balance = getBalance(player);
        String playtime = formatPlaytime(player.getStatistic(Statistic.PLAY_ONE_MINUTE));
        String serverName = getConfig().getString("settings.server-name", "UnBound");

        return input
                .replace("%player_name%", player.getName())
                .replace("%playtime%", playtime)
                .replace("%vault_balance%", balance)
                .replace("%player_kills%", String.valueOf(player.getStatistic(Statistic.PLAYER_KILLS)))
                .replace("%player_deaths%", String.valueOf(player.getStatistic(Statistic.DEATHS)))
                .replace("%player_ping%", String.valueOf(Math.max(0, player.getPing())))
                .replace("%server_online%", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("%server_max_players%", String.valueOf(Bukkit.getMaxPlayers()))
                .replace("%server_name%", serverName);
    }

    private String formatPlaytime(int ticks) {
        long totalMinutes = Math.max(0L, ticks) / 20L / 60L;
        long days = totalMinutes / 1440L;
        long hours = (totalMinutes % 1440L) / 60L;
        long minutes = totalMinutes % 60L;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + minutes + "m";
        return minutes + "m";
    }

    private String getBalance(OfflinePlayer player) {
        if (economyProvider == null || economyBalanceMethod == null) return "N/A";
        try {
            Object value = economyBalanceMethod.invoke(economyProvider, player);
            if (value instanceof Number number) return moneyFormat.format(number.doubleValue());
        } catch (ReflectiveOperationException exception) {
            getLogger().warning("Could not read a player's Vault balance: " + exception.getMessage());
        }
        return "N/A";
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void tryHookVault() {
        if (vaultHookAttempted && economyProvider != null) return;
        Plugin vault = Bukkit.getPluginManager().getPlugin("Vault");
        if (vault == null || !vault.isEnabled()) return;

        try {
            Class<?> economyClass = Class.forName(
                    "net.milkbowl.vault.economy.Economy", true, vault.getClass().getClassLoader());
            RegisteredServiceProvider registration =
                    Bukkit.getServicesManager().getRegistration((Class) economyClass);
            if (registration == null || registration.getProvider() == null) {
                vaultHookAttempted = true;
                return;
            }
            economyProvider = registration.getProvider();
            economyBalanceMethod = economyClass.getMethod("getBalance", OfflinePlayer.class);
            vaultHookAttempted = true;
            getLogger().info("Connected to the Vault economy provider.");
        } catch (ReflectiveOperationException | LinkageError exception) {
            vaultHookAttempted = true;
            getLogger().warning("Vault was found, but its economy provider could not be connected: "
                    + exception.getMessage());
        }
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    private String message(String key) {
        String prefix = getConfig().getString("messages.prefix", "&8[&3UnBound&8] &r");
        return color(prefix + getConfig().getString("messages." + key, ""));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("ubscoreboard")) return false;

        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("unboundscoreboard.admin")) {
                sender.sendMessage(message("no-permission"));
                return true;
            }
            reloadConfig();
            tryHookVault();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (!disabledPlayers.contains(online.getUniqueId())) createBoard(online);
            }
            sender.sendMessage(message("reloaded"));
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by a player.");
            return true;
        }
        if (!player.hasPermission("unboundscoreboard.use")) {
            player.sendMessage(message("no-permission"));
            return true;
        }

        if (args.length == 0) {
            if (disabledPlayers.remove(player.getUniqueId())) {
                createBoard(player);
                player.sendMessage(message("enabled"));
            } else {
                disableBoard(player);
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("on")) {
            disabledPlayers.remove(player.getUniqueId());
            createBoard(player);
            player.sendMessage(message("enabled"));
            return true;
        }
        if (args[0].equalsIgnoreCase("off")) {
            disableBoard(player);
            return true;
        }

        player.sendMessage(message("usage"));
        return true;
    }

    private void disableBoard(Player player) {
        disabledPlayers.add(player.getUniqueId());
        playerBoards.remove(player.getUniqueId());
        playerLineTeams.remove(player.getUniqueId());
        player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        player.sendMessage(message("disabled"));
    }
}

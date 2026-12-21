package org.enthusia.playtime.command;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.enthusia.playtime.PlayTimePlugin;
import org.enthusia.playtime.data.PlaytimeRepository;
import org.enthusia.playtime.service.PlaytimeRuntime;
import org.enthusia.playtime.util.PublicPresence;
import org.enthusia.playtime.util.TimeFormats;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class SeenCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = ChatColor.GOLD + "[Playtime] " + ChatColor.YELLOW;
    private static final int UNIQUE_MATCH_COUNT = 1;
    private static final int TARGET_ARG_COUNT = 1;

    private final PlayTimePlugin plugin;

    public SeenCommand(PlayTimePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("playtime.seen")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "You don't have permission to use this command.");
            return true;
        }

        PlaytimeRuntime runtime = plugin.runtime();
        if (runtime == null) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Playtime runtime is not available.");
            return true;
        }

        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /" + label + " <player>");
                return true;
            }
            showTargetSeen(sender, runtime, player.getUniqueId().toString());
            return true;
        }

        showTargetSeen(sender, runtime, args[0]);
        return true;
    }

    private void showTargetSeen(CommandSender sender, PlaytimeRuntime runtime, String targetName) {
        boolean canInspect = sender.hasPermission("enthusiastaff.inspect");
        UUID uuid = parseUuid(targetName);
        Player visible = uuid == null ? PublicPresence.visibleExact(sender, targetName) : null;
        UUID visibleMatch = visible == null ? null : visible.getUniqueId();
        if (!plugin.isEnabled()) return;
        try {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    var ids = uuid == null
                            ? runtime.repository().findPublicNameObservations(targetName).stream()
                            .map(PlaytimeRepository.NameObservation::uuid).distinct().toList()
                            : List.of(uuid);
                    var historyById = new java.util.LinkedHashMap<UUID, List<PlaytimeRepository.NameObservation>>();
                    for (UUID id : ids) historyById.put(id, runtime.repository().getPublicNameObservations(id));
                    boolean missing = visibleMatch == null && historyById.values().stream().allMatch(List::isEmpty);
                    if (missing) {
                        for (var row : runtime.repository().findLegacySeen(uuid, targetName)) {
                            historyById.put(row.uuid(), List.of(row));
                        }
                    }
                    boolean joinedOnly = missing && historyById.values().stream().allMatch(List::isEmpty)
                            && runtime.repository().hasJoinWithoutPublicHistory(uuid, targetName,
                                    uuid == null ? runtime.headCache().findUuidByName(targetName) : null);
                    Runnable result = () -> {
                        if (joinedOnly && !(uuid != null && PublicPresence.visibleTo(sender, Bukkit.getPlayer(uuid)))) {
                            sender.sendMessage(PREFIX + targetName + " has joined SMP. Last public activity unavailable.");
                        } else {
                            sendResult(sender, runtime, targetName, historyById);
                        }
                    };
                    if (canInspect && missing) {
                        var fallback = staffHistory(runtime.repository(), uuid, targetName);
                        Instant lastSeen = fallback.size() == UNIQUE_MATCH_COUNT
                                ? historicalLastSeen(runtime.repository(), fallback.getFirst()) : null;
                        deliver(sender, runtime, () -> {
                            if (!sender.hasPermission("enthusiastaff.inspect") || fallback.isEmpty()
                                    || (uuid != null && PublicPresence.visibleTo(sender, Bukkit.getPlayer(uuid)))) {
                                result.run();
                            } else if (fallback.size() > UNIQUE_MATCH_COUNT) {
                                sender.sendMessage(PREFIX + "Staff history | Multiple players used " + targetName
                                        + ". Use /seen <UUID>.");
                            } else {
                                var row = fallback.getFirst();
                                sendSeen(sender, runtime, "Staff history | " + row.username(), lastSeen);
                            }
                        });
                        return;
                    }
                    if (visibleMatch != null && !historyById.containsKey(visibleMatch)) {
                        var history = runtime.repository().getPublicNameObservations(visibleMatch);
                        deliver(sender, runtime, () -> {
                            // A player found only by live lookup must still be visible at delivery.
                            if (PublicPresence.visibleTo(sender, Bukkit.getPlayer(visibleMatch))) {
                                historyById.put(visibleMatch, history);
                            }
                            sendResult(sender, runtime, targetName, historyById);
                        });
                    } else {
                        deliver(sender, runtime, result);
                    }
                } catch (Exception failure) {
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Failed to load username history", failure);
                    deliver(sender, runtime, () -> sender.sendMessage(PREFIX + ChatColor.RED + "Could not load player history. Try again later."));
                }
            });
        } catch (IllegalPluginAccessException exception) {
            if (plugin.isEnabled()) throw exception;
        }
    }

    private Instant historicalLastSeen(PlaytimeRepository repository, PlaytimeRepository.NameObservation row) {
        return repository.getLastSeen(row.uuid()).filter(time -> time.isAfter(row.lastObserved()))
                .orElse(row.lastObserved());
    }

    // Use only the matching name and timestamp. Do not enumerate non-public aliases.
    private List<PlaytimeRepository.NameObservation> staffHistory(PlaytimeRepository repository,
                                                                 UUID uuid, String name) throws java.sql.SQLException {
        if (uuid != null) return repository.getNameObservations(uuid).stream().limit(1).toList();
        var matches = new java.util.LinkedHashMap<UUID, PlaytimeRepository.NameObservation>();
        for (var row : repository.findNameObservations(name)) {
            matches.putIfAbsent(row.uuid(), row);
        }
        return List.copyOf(matches.values());
    }

    private UUID parseUuid(String target) {
        try {
            UUID id = UUID.fromString(target);
            return id.toString().equalsIgnoreCase(target) ? id : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private void sendResult(CommandSender sender, PlaytimeRuntime runtime, String targetName,
                            java.util.Map<UUID, List<PlaytimeRepository.NameObservation>> historyById) {
        if (historyById.size() > UNIQUE_MATCH_COUNT) {
            var labels = historyById.entrySet().stream().map(entry -> {
                var history = entry.getValue();
                return (history.isEmpty() ? targetName : history.getFirst().username()) + " (" + entry.getKey() + ")";
            }).toList();
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "Multiple players used " + targetName + ": "
                    + String.join(", ", labels) + ". Use /seen <UUID>.");
            return;
        }
        var match = historyById.entrySet().stream().findFirst().orElse(null);
        Player current = match == null ? null : Bukkit.getPlayer(match.getKey());
        if (PublicPresence.visibleTo(sender, current)) {
            String liveName = current.getName();
            sender.sendMessage(PREFIX + ChatColor.AQUA + liveName + ChatColor.YELLOW + " is currently online.");
            showHistory(sender, runtime, match.getValue(), liveName);
        } else if (match == null || match.getValue().isEmpty()) {
            // Unknown, never publicly observed, or concealed with no public record.
            sender.sendMessage(PREFIX + ChatColor.RED + "No public last-seen record found for '" + targetName + "'.");
        } else {
            var history = match.getValue();
            var latest = history.getFirst();
            sendSeen(sender, runtime, latest.username(), latest.lastObserved());
            showHistory(sender, runtime, history, latest.username());
        }
    }

    private void deliver(CommandSender sender, PlaytimeRuntime runtime, Runnable result) {
        if (!plugin.isEnabled()) return;
        try {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (plugin.runtime() == runtime && sender.hasPermission("playtime.seen")
                        && (!(sender instanceof Player player) || player.isOnline())) result.run();
            });
        } catch (IllegalPluginAccessException exception) {
            if (plugin.isEnabled()) throw exception;
        }
    }

    private void showHistory(CommandSender sender, PlaytimeRuntime runtime,
                             List<PlaytimeRepository.NameObservation> history, String currentName) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.US)
                .withZone(runtime.config().joins().zoneId());
        var previous = history.stream().filter(row -> !row.username().equalsIgnoreCase(currentName))
                .map(row -> row.username() + " (observed " + formatter.format(row.firstObserved())
                        + " - " + formatter.format(row.lastObserved()) + ")").toList();
        if (!previous.isEmpty()) {
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "Previously seen as: " + ChatColor.AQUA + String.join(", ", previous));
        }
    }

    private void sendSeen(CommandSender sender, PlaytimeRuntime runtime, String name, Instant lastSeen) {
        Instant now = Instant.now();
        long agoMillis = Math.max(0L, Duration.between(lastSeen, now).toMillis());
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("MMM d, uuuu h:mm a z", Locale.US).withZone(runtime.config().joins().zoneId());

        sender.sendMessage(PREFIX + name + ChatColor.GRAY + " | "
                + ChatColor.YELLOW + "Last seen " + ChatColor.AQUA + TimeFormats.formatDurationMillis(agoMillis)
                + ChatColor.YELLOW + " ago "
                + ChatColor.GRAY + "(" + ChatColor.WHITE + formatter.format(lastSeen) + ChatColor.GRAY + ")");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != TARGET_ARG_COUNT || !sender.hasPermission("playtime.seen")) return List.of();
        return PublicPresence.matchingNames(sender, args[0], true);
    }
}

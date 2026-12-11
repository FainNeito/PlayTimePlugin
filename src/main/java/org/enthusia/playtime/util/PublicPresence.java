package org.enthusia.playtime.util;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;

import java.util.List;
import java.util.Locale;

/** Only access live Bukkit visibility on the server thread. */
public final class PublicPresence {
    private static final String STAFF_KEY = "enthusiastaff:hidden_presence";
    private static final String STAFF_PLUGIN = "EnthusiaStaff";

    private PublicPresence() { }

    public static Player visibleExact(CommandSender sender, String username) {
        Player player = Bukkit.getPlayerExact(username);
        return visibleTo(sender, player) ? player : null;
    }

    public static boolean visibleTo(CommandSender sender, Player target) {
        if (target == null || !target.isOnline()) return false;
        if (sender instanceof Player viewer && viewer.getUniqueId().equals(target.getUniqueId())) return true;
        return publiclyOnline(target) && (!(sender instanceof Player viewer) || viewer.canSee(target));
    }

    public static boolean recordable(Player target) {
        // A shared replayable sample cannot be published if it was hidden from any current viewer.
        return publiclyOnline(target) && Bukkit.getOnlinePlayers().stream()
                .allMatch(viewer -> viewer.getUniqueId().equals(target.getUniqueId()) || viewer.canSee(target));
    }

    private static boolean publiclyOnline(Player target) {
        if (!target.isOnline()) return false;
        try {
            boolean staffPresent = Bukkit.getPluginManager().isPluginEnabled(STAFF_PLUGIN);
            boolean staffReady = false;
            for (MetadataValue state : target.getMetadata(STAFF_KEY)) {
                if (state.getOwningPlugin() != null && STAFF_PLUGIN.equals(state.getOwningPlugin().getName())) {
                    staffReady = true;
                    // Anything except a known-false assertion is hidden.
                    if (!Boolean.FALSE.equals(state.value())) return false;
                }
            }
            if (staffPresent && !staffReady) return false;
            return target.getMetadata("vanished").stream().noneMatch(MetadataValue::asBoolean);
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    public static List<String> matchingNames(CommandSender sender, String prefix, boolean includeOthers) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream()
                .filter(target -> includeOthers || (sender instanceof Player viewer
                        && viewer.getUniqueId().equals(target.getUniqueId())))
                .filter(target -> visibleTo(sender, target))
                .map(Player::getName)
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(lower))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }
}

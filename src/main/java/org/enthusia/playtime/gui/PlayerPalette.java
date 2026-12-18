package org.enthusia.playtime.gui;

import org.bukkit.ChatColor;

/** Player-facing inventories only: title ink sits on grey; item text on dark tooltips. */
final class PlayerPalette {
    static final String TITLE = rgb("962019");
    static final String GOLD = rgb("FFCF1F");
    static final String CREAM = rgb("FFF6E0");
    static final String WARM = rgb("FFD0C6");
    static final String COPPER = rgb("AD914B");
    static final String LIGHT_GOLD = rgb("F2D887");

    private PlayerPalette() { }

    private static String rgb(String value) {
        StringBuilder code = new StringBuilder("&x");
        for (int i = 0; i < value.length(); i++) code.append('&').append(value.charAt(i));
        return ChatColor.translateAlternateColorCodes('&', code.toString());
    }
}

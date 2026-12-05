package dev.revivalo.playerwarps.util;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.UUID;

public final class PlayerUtil {
    public static OfflinePlayer getOfflinePlayer(final UUID uuid) {
        return Bukkit.getOfflinePlayer(uuid);
    }

    public static OfflinePlayer getOfflinePlayer(final String playerName) {
        return Bukkit.getOfflinePlayer(playerName);
    }

    /**
     * A player by the name somebody typed in. {@link Bukkit#getOfflinePlayer(String)} asks Mojang
     * for names the server does not know and holds the server up while it waits, so players who
     * are online and - on Paper - those in the server's cache are answered without it. Only the
     * rest still falls back to the lookup.
     */
    public static OfflinePlayer findPlayer(final String playerName) {
        final Player online = Bukkit.getPlayerExact(playerName);
        if (online != null) {
            return online;
        }

        if (CACHED_PLAYER_LOOKUP != null) {
            try {
                final Object cached = CACHED_PLAYER_LOOKUP.invoke(null, playerName);
                if (cached != null) {
                    return (OfflinePlayer) cached;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Falls through to the lookup every server has.
            }
        }

        return Bukkit.getOfflinePlayer(playerName);
    }

    /** Paper only, {@code null} on Spigot. */
    private static final Method CACHED_PLAYER_LOOKUP = findCachedPlayerLookup();

    private static Method findCachedPlayerLookup() {
        try {
            return Bukkit.class.getMethod("getOfflinePlayerIfCached", String.class);
        } catch (NoSuchMethodException | SecurityException ex) {
            return null;
        }
    }

    public static Player getPlayerFromName(String name) throws NullPointerException {
        Player player = Bukkit.getPlayerExact(name);
        if (player == null) throw new NullPointerException();
        return player;
    }

    public static void announce(String message, Player... except) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!Arrays.asList(except).contains(player)) {
                player.sendMessage(message);
            }
        }
    }

//    public static void sendMessage(Player player, String message) {
//        if (!message.isEmpty()) player.sendMessage(message);
//        dokončit a otestovat!
//    }

    public static void announce(String message) {
        announce(message, new Player[]{});
    }

    public static boolean isPlayerOnline(final UUID uuid) {
        return Bukkit.getPlayer(uuid) != null;
    }
}
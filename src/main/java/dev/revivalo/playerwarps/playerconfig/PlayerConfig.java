package dev.revivalo.playerwarps.playerconfig;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.logging.Level;

public class PlayerConfig extends YamlConfiguration {
    private static final Map<UUID, PlayerConfig> configs = new HashMap<>();

    public static PlayerConfig getConfig(Player player) {
        return getConfig(player.getUniqueId());
    }

    public static PlayerConfig getConfig(OfflinePlayer player) {
        UUID uuid = player.getUniqueId();
        if (!new File(PlayerWarpsPlugin.get().getDataFolder(), "userdata" + File.separator + uuid + ".yml").exists()) {
            return null;
        }
        return getConfig(uuid);
    }

    public static PlayerConfig getConfig(UUID uuid) {
        synchronized (configs) {
            if (configs.containsKey(uuid)) {
                return configs.get(uuid);
            }
            PlayerConfig config = new PlayerConfig(uuid);
            configs.put(uuid, config);
            return config;
        }
    }

    public static void removeConfigs() {
        Collection<PlayerConfig> oldConfs = new ArrayList<>(configs.values());
        synchronized (configs) {
            for (PlayerConfig config : oldConfs) {
                config.discard();
            }
        }
    }

    private File file = null;
    private final Object saveLock = new Object();
    private final UUID uuid;

    public PlayerConfig(UUID uuid) {
        super();
        file = new File(PlayerWarpsPlugin.get().getDataFolder(), "userdata" + File.separator + uuid.toString() + ".yml");
        this.uuid = uuid;
        reload();
    }

    private PlayerConfig() {
        uuid = null;
    }

    private void reload() {
        synchronized (saveLock) {
            if (!file.isFile()) {
                // Nothing was stored for the player yet.
                return;
            }

            try {
                load(file);
            } catch (Exception ex) {
                // The player starts over with nothing, and the next save writes that over the
                // file - so what could not be read is put aside first.
                final File broken = new File(file.getParentFile(), file.getName() + ".broken");
                PlayerWarpsPlugin.get().getLogger().log(Level.WARNING, "Cannot read " + file.getName()
                        + ", the player's favorite warps are lost. The file is kept as " + broken.getName() + ".", ex);
                try {
                    Files.copy(file.toPath(), broken.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception copyFailure) {
                    PlayerWarpsPlugin.get().getLogger().log(Level.WARNING, "Cannot keep a copy of " + file.getName() + ".", copyFailure);
                }
            }
        }
    }

    public void save() {
        synchronized (saveLock) {
            try {
                save(file);
            } catch (Exception ex) {
                PlayerWarpsPlugin.get().getLogger().log(Level.WARNING, "Cannot save " + file.getName() + ".", ex);
            }
        }
    }

    /**
     * Forgets the loaded data of a player, for example once they have left. Everything is
     * saved when it changes, so nothing is lost; it is read again the next time it is needed.
     */
    public static void unload(UUID uuid) {
        synchronized (configs) {
            configs.remove(uuid);
        }
    }

    public void discard() {
        discard(false);
    }

    public void discard(boolean save) {
        if (save) {
            save();
        }
        synchronized (configs) {
            configs.remove(uuid);
        }
    }
}
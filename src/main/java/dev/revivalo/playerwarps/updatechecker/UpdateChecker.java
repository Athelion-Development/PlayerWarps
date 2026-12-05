package dev.revivalo.playerwarps.updatechecker;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import org.bukkit.Bukkit;
import org.bukkit.util.Consumer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.Scanner;

public class UpdateChecker {
    private final PlayerWarpsPlugin playerWarpsPlugin;
    private final int RESOURCE_ID;
    private static final int TIMEOUT_MILLIS = 5000;

    public UpdateChecker(final PlayerWarpsPlugin playerWarpsPlugin, int RESOURCE_ID) {
        this.playerWarpsPlugin = playerWarpsPlugin;
        this.RESOURCE_ID = RESOURCE_ID;
    }

    public void getVersion(final Consumer<String> consumer) {
        Bukkit.getScheduler().runTaskAsynchronously(this.playerWarpsPlugin, () -> {
            try {
                final URLConnection connection = new URL("https://api.spigotmc.org/legacy/update.php?resource=" + this.RESOURCE_ID).openConnection();
                // Without these, a site that never answers would keep the thread forever.
                connection.setConnectTimeout(TIMEOUT_MILLIS);
                connection.setReadTimeout(TIMEOUT_MILLIS);

                try (InputStream inputStream = connection.getInputStream();
                     Scanner scanner = new Scanner(inputStream)) {
                    if (scanner.hasNext()) {
                        consumer.accept(scanner.next());
                    }
                }
            } catch (IOException exception) {
                this.playerWarpsPlugin.getLogger().info("Cannot look for updates: " + exception.getMessage());
            }
        });
    }
}

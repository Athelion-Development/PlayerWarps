package dev.revivalo.playerwarps.hook.register;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.configuration.file.Config;
import dev.revivalo.playerwarps.hook.Hook;
import fr.xyness.SimpleClaimSystem.API.SCS_API;
import fr.xyness.SimpleClaimSystem.API.SCS_API_Provider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * SimpleClaimSystem 2 (https://celestis.dev/plugins/simpleclaimsystem2).
 */
public class SimpleClaimSystemHook implements Hook<SCS_API> {
    private SCS_API api;
    private boolean isHooked;

    @Override
    public @NotNull String getName() {
        return "SimpleClaimSystem";
    }

    @Override
    public void register() {
        isHooked = false;
        if (!isPluginEnabled()) {
            return;
        }

        try {
            // SimpleClaimSystem 1 has no such API, the classes are missing there.
            if (!SCS_API_Provider.isRegistered()) {
                PlayerWarpsPlugin.get().getLogger().warning("SimpleClaimSystem is installed, but its API is not "
                        + "registered. Claim checks for it are disabled.");
                return;
            }
            api = SCS_API_Provider.get();
            isHooked = api != null;
        } catch (NoClassDefFoundError e) {
            PlayerWarpsPlugin.get().getLogger().warning("SimpleClaimSystem " + getVersion() + " is not supported, "
                    + "SimpleClaimSystem 2 is needed. Claim checks for it are disabled.");
        }
    }

    @Override
    public boolean isOn() {
        return isHooked;
    }

    @Override
    public Config getConfigPath() {
        return Config.SIMPLE_CLAIM_SYSTEM_HOOK_ENABLED;
    }

    @Override
    public @Nullable SCS_API getApi() {
        return api;
    }
}

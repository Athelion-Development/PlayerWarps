package dev.revivalo.playerwarps.warp.checker;

import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.hook.register.SimpleClaimSystemHook;
import fr.xyness.SimpleClaimSystem.API.SCS_API;
import fr.xyness.SimpleClaimSystem.Types.Claim;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;

public class SimpleClaimSystemChecker implements Checker {
    private final SCS_API api;

    public SimpleClaimSystemChecker(SimpleClaimSystemHook simpleClaimSystemHook) {
        this.api = simpleClaimSystemHook.getApi();
    }

    @Override
    public ClaimResult validate(Player player) {
        // Called from the main thread while the player types the command, so the sync lookup is fine.
        Optional<Claim> claimOptional = api.getClaim(player.getLocation().getChunk());
        if (claimOptional.isEmpty()) {
            return ClaimResult.UNCLAIMED;
        }

        final Claim claim = claimOptional.get();
        final UUID playerId = player.getUniqueId();
        // Members of any role (custom roles too) count as trusted; visitors and banned players do not.
        final boolean isOwner = playerId.equals(claim.getOwnerUuid());
        final boolean isTrusted = allowTrusted() && claim.isMember(playerId) && !claim.isBanned(playerId);
        if (!isOwner && !isTrusted) {
            player.sendMessage(Lang.TRIED_TO_CREATE_WARP_IN_FOREIGN_CLAIM.asColoredString());
            return ClaimResult.DENIED;
        }

        return ClaimResult.ALLOWED;
    }
}

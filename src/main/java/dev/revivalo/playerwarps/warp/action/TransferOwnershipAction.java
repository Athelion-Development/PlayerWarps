package dev.revivalo.playerwarps.warp.action;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.configuration.file.Config;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.util.PermissionUtil;
import dev.revivalo.playerwarps.warp.Warp;
import dev.revivalo.playerwarps.warp.WarpTransfer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Objects;

public class TransferOwnershipAction implements WarpAction<String> {
    @Override
    public boolean execute(Player player, Warp warp, String newOwnerName) {
        final Player newOwner = newOwnerName == null ? null : Bukkit.getPlayerExact(newOwnerName.trim());
        if (newOwner == null) {
            player.sendMessage(Lang.UNAVAILABLE_PLAYER.asColoredString());
            return false;
        }

        // The target is what matters here, not the player running the transfer - the owner
        // is normally the one doing it, so checking them rejected every ordinary transfer.
        if (Objects.equals(warp.getOwner(), newOwner.getUniqueId())) {
            player.sendMessage(Lang.ALREADY_OWNING.asColoredString());
            return false;
        }

        if (!PlayerWarpsPlugin.getWarpHandler().canHaveWarp(newOwner)) {
            player.sendMessage(Lang.LIMIT_REACHED_OTHER.asColoredString().replace("%player%", newOwner.getName()));
            return false;
        }

        // Staff moves warps between players without asking them.
        if (PermissionUtil.hasPermission(player, PermissionUtil.Permission.MANAGE_OTHERS)) {
            WarpTransfer.complete(player, newOwner, warp);
            return true;
        }

        if (!WarpTransfer.offer(player, newOwner, warp)) {
            player.sendMessage(Lang.TRANSFER_OFFER_PENDING.asColoredString().replace("%player%", newOwner.getName()));
        }

        // Nothing has changed yet, the new owner has to accept the warp first. So this is not
        // a success: the fee goes back, and is taken again once they accept.
        return false;
    }

    @Override
    public boolean hasInput() {
        return true;
    }

    @Override
    public PermissionUtil.Permission getPermission() {
        return PermissionUtil.Permission.TRANSFER_WARP;
    }

    @Override
    public Lang getMessage() {
        return Lang.OWNER_CHANGE_MSG;
    }

    @Override
    public int getFee() {
        return Config.TRANSFER_OWNERSHIP_FEE.asInteger();
    }
}

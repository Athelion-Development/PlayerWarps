package dev.revivalo.playerwarps.warp.action;

import dev.revivalo.playerwarps.menu.page.BlockedPlayersMenu;
import dev.revivalo.playerwarps.util.PermissionUtil;
import dev.revivalo.playerwarps.warp.Warp;
import org.bukkit.entity.Player;

/**
 * Opens the list of players blocked from a warp, where they can be added and removed.
 */
public class OpenBlockedPlayers implements WarpAction<Void> {
    @Override
    public boolean execute(Player player, Warp warp, Void data) {
        new BlockedPlayersMenu(warp).openFor(player);
        return true;
    }

    @Override
    public PermissionUtil.Permission getPermission() {
        return PermissionUtil.Permission.BLOCK_PLAYER;
    }
}

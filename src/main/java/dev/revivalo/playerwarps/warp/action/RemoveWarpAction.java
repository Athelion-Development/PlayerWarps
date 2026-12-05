package dev.revivalo.playerwarps.warp.action;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.configuration.file.Config;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.hook.HookRegister;
import dev.revivalo.playerwarps.hook.register.BlueMapHook;
import dev.revivalo.playerwarps.hook.register.DynmapHook;
import dev.revivalo.playerwarps.hook.register.SquaremapHook;
import dev.revivalo.playerwarps.util.EconomyUtil;
import dev.revivalo.playerwarps.util.PermissionUtil;
import dev.revivalo.playerwarps.util.PlayerUtil;
import dev.revivalo.playerwarps.warp.Warp;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class RemoveWarpAction implements WarpAction<Void> {
    @Override
    public boolean execute(Player player, Warp warp, Void data) {
        if (!warp.canManage(player)) {
            player.sendMessage(Lang.NOT_OWNING.asColoredString());
            return false;
        }

        // The confirmation menu holds on to the warp, which may have been removed or denied
        // meanwhile - it must not be refunded a second time.
        if (PlayerWarpsPlugin.getWarpHandler().getWarpByID(warp.getWarpID()).isEmpty()) {
            player.sendMessage(Lang.NON_EXISTING_WARP.asColoredString());
            return false;
        }

        PlayerWarpsPlugin.getWarpHandler().removeWarp(warp);
        // Written right away, the same as a new warp - a refund may have been paid for it.
        PlayerWarpsPlugin.getWarpHandler().saveWarps();

        HookRegister.ifEnabled(DynmapHook.class, dynmapHook -> dynmapHook.removeMarker(warp));
        HookRegister.ifEnabled(BlueMapHook.class, blueMapHook -> blueMapHook.removeMarker(warp));
        HookRegister.ifEnabled(SquaremapHook.class, squaremapHook -> squaremapHook.removeMarker(warp));

        final int refund = getRefund(warp);
        if (refund > 0 && EconomyUtil.isEnabled()) {
            final OfflinePlayer offlinePlayer = PlayerUtil.getOfflinePlayer(warp.getOwner());
            EconomyUtil.deposit(offlinePlayer, refund);
            player.sendMessage(Lang.WARP_REMOVED_WITH_REFUND.asColoredString().replace("%warp%", warp.getName()).replace("%refund%", String.valueOf(refund)));
        } else {
            player.sendMessage(Lang.WARP_REMOVED.asColoredString().replace("%warp%", warp.getName()));
        }

        return true;
    }

    /**
     * What the owner gets back for the removed warp: delete-warp-refund, but never more than
     * they paid for creating it. A warp created for free would otherwise pay out money every
     * time it is created and removed again. Warps created before the price was stored with
     * them still get the whole refund.
     */
    private static int getRefund(Warp warp) {
        final int refund = Config.DELETE_WARP_REFUND.asInteger();
        return warp.hasKnownCreationPrice() ? Math.min(refund, warp.getCreationPrice()) : refund;
    }

    @Override
    public boolean savesWarps() {
        return true;
    }

    public boolean execute(CommandSender sender, Warp warp) {
        PlayerWarpsPlugin.getWarpHandler().removeWarp(warp);
        // Written right away, the same as a new warp - a refund may have been paid for it.
        PlayerWarpsPlugin.getWarpHandler().saveWarps();
        HookRegister.ifEnabled(DynmapHook.class, dynmapHook -> dynmapHook.removeMarker(warp));
        HookRegister.ifEnabled(BlueMapHook.class, blueMapHook -> blueMapHook.removeMarker(warp));
        HookRegister.ifEnabled(SquaremapHook.class, squaremapHook -> squaremapHook.removeMarker(warp));
        sender.sendMessage(Lang.WARP_REMOVED.asColoredString().replace("%warp%", warp.getName()));

        return true;
    }

    @Override
    public PermissionUtil.Permission getPermission() {
        return PermissionUtil.Permission.REMOVE_WARP;
    }
}

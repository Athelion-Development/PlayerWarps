package dev.revivalo.playerwarps.commandmanager.subcommand;

import dev.revivalo.playerwarps.commandmanager.SubCommand;
import dev.revivalo.playerwarps.util.PermissionUtil;
import dev.revivalo.playerwarps.warp.WarpTransfer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;

public class AcceptCommand implements SubCommand {
    @Override
    public String getName() {
        return "accept";
    }

    @Override
    public String getDescription() {
        return "Accepts a warp another player is handing over to you";
    }

    @Override
    public String getSyntax() {
        return "/pwarp accept";
    }

    /**
     * Everybody may answer an offer made to them, the one making it needs the permission.
     */
    @Override
    public PermissionUtil.Permission getPermission() {
        return null;
    }

    @Override
    public List<String> getTabCompletion(CommandSender sender, int index, String[] args) {
        return Collections.emptyList();
    }

    @Override
    public void perform(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("[PlayerWarps] Only a player can be offered a warp!");
            return;
        }

        WarpTransfer.accept(player);
    }
}

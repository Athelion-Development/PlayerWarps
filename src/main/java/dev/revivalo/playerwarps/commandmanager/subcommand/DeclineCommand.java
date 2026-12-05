package dev.revivalo.playerwarps.commandmanager.subcommand;

import dev.revivalo.playerwarps.commandmanager.SubCommand;
import dev.revivalo.playerwarps.util.PermissionUtil;
import dev.revivalo.playerwarps.warp.WarpTransfer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;

public class DeclineCommand implements SubCommand {
    @Override
    public String getName() {
        return "decline";
    }

    @Override
    public String getDescription() {
        return "Turns down a warp another player is handing over to you";
    }

    @Override
    public String getSyntax() {
        return "/pwarp decline";
    }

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

        WarpTransfer.decline(player);
    }
}

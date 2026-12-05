package dev.revivalo.playerwarps.commandmanager;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.util.PermissionUtil;
import dev.revivalo.playerwarps.warp.Warp;
import dev.revivalo.playerwarps.warp.action.PreTeleportToWarpAction;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.stream.Collectors;

public abstract class MainCommand implements TabExecutor {
    protected final Set<SubCommand> subCommands = new HashSet<>();

    protected final Lang noPermMessage;
    protected final ArgumentMatcher argumentMatcher;

    public MainCommand(Lang noPermissionMessage, ArgumentMatcher argumentMatcher) {
        this.noPermMessage = noPermissionMessage;
        this.argumentMatcher = argumentMatcher;

        registerSubCommands();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (args.length < 1) {
            perform(sender);
            return true;
        }

        SubCommand subCommand = subCommands.stream().filter(sc -> sc.getName().equalsIgnoreCase(args[0])).findAny().orElse(getDefaultSyntax());

        if (subCommand == null) {
            Optional<Warp> warpOptional = PlayerWarpsPlugin.getWarpHandler().getWarpFromName(args[0]);
            if (warpOptional.isEmpty()) {
                sender.sendMessage(Lang.NON_EXISTING_WARP.asColoredString());
                return true;
            }

            Player player = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
            if (player == null) {
                // Nobody else was named, or they are not online.
                if (!(sender instanceof Player)) {
                    sender.sendMessage("[PlayerWarps] Name an online player to teleport: /" + label + " " + args[0] + " <player>");
                    return true;
                }

                player = (Player) sender;
            }

            if (!player.equals(sender)) {
                if (!sender.hasPermission("playerwarps.teleport.others")) {
                    sender.sendMessage(Lang.INSUFFICIENT_PERMISSIONS.asColoredString().replace("%permission%", "playerwarps.teleport.others"));
                    return false;
                }
            }

            new PreTeleportToWarpAction().proceed(player, warpOptional.get());
            return true;
        }

        // Through PermissionUtil, so playerwarps.admin covers every subcommand.
        if (subCommand.getPermission() == null || PermissionUtil.hasPermission(sender, subCommand.getPermission())) {
            subCommand.perform(sender, Arrays.copyOfRange(args, 1, args.length));
        } else {
            sender.sendMessage(noPermMessage.asColoredString().replace("%permission%", subCommand.getPermission().asString()));
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String[] args) {
        if (args.length == 0) {
            return null;
        }

        if (args.length == 1) {
            List<String> subCommandsTC = subCommands.stream().filter(sc -> sc.getPermission() == null || PermissionUtil.hasPermission(sender, sc.getPermission())).map(SubCommand::getName).collect(Collectors.toList());

            ArrayList<String> accessibleWarps = new ArrayList<>(PlayerWarpsPlugin.getWarpHandler().getWarps().stream()
                    .filter(Warp::isAccessible)
                    .map(Warp::getName)
                    .toList());

            subCommandsTC.addAll(accessibleWarps);

            return getMatchingStrings(subCommandsTC, args[args.length - 1], argumentMatcher);
        }

        SubCommand subCommand = subCommands.stream().filter(sc -> sc.getName().equalsIgnoreCase(args[0])).findAny().orElse(null);

        if (subCommand == null) {
            return null;
        }

        List<String> subCommandTB = subCommand.getTabCompletion(sender, args.length - 2, args);

        return getMatchingStrings(subCommandTB, args[args.length - 1], argumentMatcher);
    }

    private static List<String> getMatchingStrings(List<String> tabCompletions, String arg, ArgumentMatcher argumentMatcher) {
        if (tabCompletions == null || arg == null) {
            return null;
        }

        List<String> result = argumentMatcher.filter(tabCompletions, arg);

        Collections.sort(result);

        return result;
    }

    public void registerMainCommand(JavaPlugin main, String cmdName) {
        PluginCommand cmd = main.getCommand(cmdName);

        if (cmd == null) {
            PlayerWarpsPlugin.get().getLogger().info("Command " + cmdName + " isn't registered in plugin.yml!");
            return;
        }

        cmd.setExecutor(this);
        cmd.setTabCompleter(this);
        //cmd.setPermissionMessage(noPermMessage);
    }

    protected abstract void registerSubCommands();

    protected abstract void perform(CommandSender sender);

    protected SubCommand getDefaultSyntax() {
        return subCommands.stream().filter(sc -> sc.getName().equalsIgnoreCase("default")).findAny().orElse(null);
    }

    /**
     * Whether the name belongs to a subcommand. "/pwarp <name>" always runs the subcommand,
     * so a warp of that name could not be reached that way.
     */
    public boolean isSubCommand(String name) {
        return name != null && subCommands.stream().anyMatch(sc -> sc.getName().equalsIgnoreCase(name));
    }

    @SuppressWarnings("unused")
    public Set<SubCommand> getSubCommands() {
        return new HashSet<>(subCommands);
    }
}
package dev.revivalo.playerwarps.util;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.Locale;

public final class PermissionUtil {
    public static boolean hasPermission(CommandSender commandSender, Permission permission){
        if (commandSender.isOp())
            return true;

        else if (commandSender.hasPermission(Permission.ADMIN.asString()))
            return true;

        else
            return commandSender.hasPermission(permission.asString());
    }

    /**
     * How many warps the player may have: the highest {@code playerwarps.limit.<number>} they
     * were given, or the default when they have none. A rank can so be given fewer warps than
     * the default as well.
     */
    public static int getLimit(Player player, int defaultValue) {
        final String permissionPrefix = "playerwarps.limit.";
        int highest = -1;

        for (PermissionAttachmentInfo attachmentInfo : player.getEffectivePermissions()) {
            // A negated node takes the limit away from the player, it does not give it to them.
            if (!attachmentInfo.getValue()) {
                continue;
            }

            final String permission = attachmentInfo.getPermission().toLowerCase(Locale.ROOT);
            if (!permission.startsWith(permissionPrefix)) {
                continue;
            }

            final String amount = permission.substring(permissionPrefix.length());
            if (amount.equals("unlimited")) {
                // Checked by its own, see WarpManager#canHaveWarp.
                continue;
            }

            try {
                highest = Math.max(highest, Integer.parseInt(amount));
            } catch (NumberFormatException e) {
                PlayerWarpsPlugin.get().getLogger().warning("Invalid limit permission: " + attachmentInfo.getPermission());
            }
        }

        return highest >= 0 ? highest : defaultValue;
    }

    public enum Permission {
        VOID(""),
        ADMIN("playerwarps.admin"),
        ABOUT("playerwarps.about"),
        OPEN("playerwarps.open"),
        OPEN_OTHERS("playerwarps.open.others"),
        MY_WARPS("playerwarps.mywarps"),
        RELOAD_PLUGIN("playerwarps.reload"),
        VERIFY("playerwarps.verify"),
        USE("playerwarps.use"),
        MANAGE("playerwarps.manage"),
        FEATURE("playerwarps.feature"),
        HELP("playerwarps.help"),
        FAVORITE_WARP("playerwarps.favorite"),
        REVIEW_WARP("playerwarps.review"),
        CREATE_WARP("playerwarps.create"),
        REMOVE_WARP("playerwarps.remove"),
        TRANSFER_WARP("playerwarps.transfer"),
        RENAME_WARP("playerwarps.rename"),
        RELOCATE_WARP("playerwarps.relocate"),
        SET_WARP_TYPE("playerwarps.settings.settype"),
        SET_PREVIEW_ITEM("playerwarps.settings.setitem"),
        SET_DESCRIPTION("playerwarps.settings.setdescription"),
        SET_ADMISSION("playerwarps.settings.setadmission"),
        SET_STATUS("playerwarps.settings.setstatus"),
        BLOCK_PLAYER("playerwarps.settings.blockPlayer"),
        CHANGE_DISPLAY_NAME("playerwarps.settings.changedisplayname"),
        BYPASS_TELEPORT_DELAY("playerwarps.delay.bypass"),
        MANAGE_OTHERS("playerwarps.manage.others");

        private final String permission;
        Permission(String permission) {
            this.permission = permission;
        }

        public String asString() {
            return permission;
        }
    }
}

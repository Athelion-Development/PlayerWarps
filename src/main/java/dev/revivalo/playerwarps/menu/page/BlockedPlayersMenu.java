package dev.revivalo.playerwarps.menu.page;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.configuration.file.Config;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.input.PlayerInput;
import dev.revivalo.playerwarps.util.ItemUtil;
import dev.revivalo.playerwarps.warp.Warp;
import dev.revivalo.playerwarps.warp.action.BlockPlayerAction;
import dev.triumphteam.gui.builder.item.ItemBuilder;
import dev.triumphteam.gui.guis.BaseGui;
import dev.triumphteam.gui.guis.Gui;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * The players who cannot visit a warp. Clicking one of them lets them in again.
 */
public class BlockedPlayersMenu extends Menu {
    private static final int ROWS = 6;
    /**
     * The bottom row holds the buttons, the rows above it the blocked players. Players that do
     * not fit in are still blocked, they are only not listed.
     */
    private static final int PLAYER_SLOTS = (ROWS - 1) * 9;
    private static final int BACK_SLOT = PLAYER_SLOTS;
    private static final int ADD_SLOT = PLAYER_SLOTS + 4;

    private final Warp warp;

    private Player player;
    private Gui gui;

    public BlockedPlayersMenu(Warp warp) {
        this.warp = warp;
    }

    /**
     * Built on first use rather than in the constructor. The title shows how many players are
     * blocked, and this menu is handed to the block action as the menu to open once it has run -
     * created up front, it would still show the number from before.
     */
    private Gui gui() {
        if (gui == null) {
            gui = Gui.gui()
                    .disableAllInteractions()
                    .rows(getRows())
                    .title(Component.text(getMenuTitle().replace("%amount%", String.valueOf(warp.getBlockedPlayers().size()))))
                    .create();
        }

        return gui;
    }

    @Override
    public void fill() {
        final BlockPlayerAction blockAction = new BlockPlayerAction();

        int slot = 0;
        for (UUID uuid : warp.getBlockedPlayers()) {
            if (slot >= PLAYER_SLOTS) {
                break;
            }

            final OfflinePlayer blockedPlayer = Bukkit.getOfflinePlayer(uuid);
            gui().setItem(slot++, ItemBuilder
                    .from(Material.PLAYER_HEAD)
                    .setName(Lang.BLOCKED_PLAYER_MANAGE.asColoredString().replace("%player%", blockedPlayer.getName() == null ? "Unknown" : blockedPlayer.getName()))
                    .setLore(Lang.BLOCKED_PLAYER_MANAGE_LORE.asReplacedList())
                    .asGuiItem(event -> {
                        // The warp may have got another owner while the menu was open.
                        if (!blockAction.isAllowed(player, warp)) {
                            player.closeInventory();
                            return;
                        }

                        warp.unblock(blockedPlayer);
                        // A new menu, as the title and the list are built once per menu.
                        PlayerWarpsPlugin.get().runSync(() -> new BlockedPlayersMenu(warp).openFor(player));
                    }));
        }

        gui().setItem(ADD_SLOT, ItemBuilder
                .from(Material.CONDUIT)
                .setName(Lang.BLOCKED_PLAYER_ADD.asColoredString())
                .asGuiItem(event -> PlayerInput.request(player, warp, blockAction, new BlockedPlayersMenu(warp))
                        .thenAccept(input -> blockAction.proceed(player, warp, input, new BlockedPlayersMenu(warp)))));

        gui().setItem(BACK_SLOT, ItemUtil.getItem(Config.BACK_ITEM.asString())
                .setName(Lang.BACK_NAME.asColoredString())
                .asGuiItem(event -> new ManageMenu(warp).openFor(player)));
    }

    @Override
    public Player getPlayer() {
        return player;
    }

    @Override
    public BaseGui getBaseGui() {
        return gui();
    }

    @Override
    public short getRows() {
        return ROWS;
    }

    @Override
    public String getMenuTitle() {
        return Lang.BLOCKED_PLAYERS_TITLE.asColoredString();
    }

    @Override
    public void open(Player player) {
        this.player = player;

        fill();

        gui().open(player);
    }
}

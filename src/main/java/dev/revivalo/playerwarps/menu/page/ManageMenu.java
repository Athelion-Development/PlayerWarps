package dev.revivalo.playerwarps.menu.page;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.configuration.file.Config;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.input.PlayerInput;
import dev.revivalo.playerwarps.menu.ActionsExecutor;
import dev.revivalo.playerwarps.menu.MenuItem;
import dev.revivalo.playerwarps.util.DateUtil;
import dev.revivalo.playerwarps.util.NumberUtil;
import dev.revivalo.playerwarps.util.TextUtil;
import dev.revivalo.playerwarps.warp.Warp;
import dev.revivalo.playerwarps.warp.action.OpenCategorySelection;
import dev.revivalo.playerwarps.warp.action.OpenStatusSelection;
import dev.revivalo.playerwarps.warp.action.WarpAction;
import dev.triumphteam.gui.guis.BaseGui;
import dev.triumphteam.gui.guis.Gui;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.*;

public class ManageMenu extends Menu {
    private final Warp warp;

    private Gui gui;
    private Player player;

    public ManageMenu(Warp warp) {
        this.warp = warp;
    }

    /**
     * Built on first use rather than in the constructor. The title is baked into the GUI when it
     * is created, and this menu is handed to an action as the menu to reopen once the action has
     * run - created up front, it would come back carrying the name the warp had before a rename.
     */
    private Gui gui() {
        if (gui == null) {
            gui = Gui.gui()
                    .title(Component.text(getMenuTitle().replace("%warp%", warp.getName())))
                    .rows(getRows())
                    .disableAllInteractions()
                    .create();
        }

        return gui;
    }

    @Override
    public void fill() {
        for (MenuItem<?> item : getTemplate().getItems()) {
            gui().setItem(
                    item.getSlots(),
                    item.draw(getPlaceholders())
                            .asGuiItem(event -> {
                                if (!item.getClickActions().isEmpty()) {
                                    ActionsExecutor.executeActions(player, item.getClickActions(), this);
                                }

                                if (!item.hasAction()) return;
                                final WarpAction<?> action = item.getAction();
                                if (action.hasInput()) {
                                    PlayerInput.request(player, warp, action, new ManageMenu(warp))
                                            .thenAccept(input -> proceedAction(player, warp, input, item.getAction()));
                                } else if (action.hasToBeConfirmed()) {
                                    openConfirmationMenu(player, warp, item.getAction());
                                } else if (action instanceof OpenCategorySelection) {
                                    new ChangeTypeMenu(warp).openFor(player);
                                } else if (action instanceof OpenStatusSelection) {
                                    new SetStatusMenu(warp).openFor(player);
                                } else {
                                    item.execute(player, warp);
                                }
                            })
            );
        }

        if (getTemplate().getLayout() != null) setLayout(getPlayer(), this);
    }

    private Map<String, String> getPlaceholders() {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("%warp%", warp.getName());
        //placeholders.put("%icon%", warp.getMenuItem())
        placeholders.put("%player%", player.getName());
        placeholders.put("%category%", warp.getCategory() == null ? "-" : warp.getCategory().getName());
        placeholders.put("%creationDate%", DateUtil.getFormatter().format(warp.getDateCreated()));
        placeholders.put("%world%", String.valueOf(warp.getWorldName()));
        placeholders.put("%voters%", String.valueOf(warp.getReviewers().size()));
        placeholders.put("%blocked%", String.valueOf(warp.getBlockedPlayers().size()));
        placeholders.put("%price%", warp.getAdmission() == 0
                ? Lang.FREE_OF_CHARGE.asColoredString()
                : NumberUtil.formatNumber(warp.getAdmission()) + " " + Config.CURRENCY_SYMBOL.asString());
        placeholders.put("%today%", String.valueOf(warp.getTodayVisits()));
        placeholders.put("%status%", warp.getStatusText());
        placeholders.put("%ratings%", String.valueOf(NumberUtil.round(warp.getConvertedRating(), 1)));
        placeholders.put("%stars%", TextUtil.createRatingFormat(warp));
        placeholders.put("%lore%", warp.getDescription() == null
                ? Lang.NO_DESCRIPTION.asColoredString()
                : warp.getDescription());
        placeholders.put("%visits%", String.valueOf(warp.getVisits()));
        placeholders.put("%unique_visits%", String.valueOf(warp.getUniqueVisits()));
        placeholders.put("%owner-name%", warp.getOwnerName());
        placeholders.put("%feature-price%", Config.FEATURE_WARP_FEE.asString());
        return placeholders;
    }

    @SuppressWarnings("unchecked")
    private <T> void proceedAction(Player player, Warp warp, Object input, WarpAction<?> action) {
        WarpAction<T> typedAction = (WarpAction<T>) action;
        typedAction.proceed(player, warp, (T) input, new ManageMenu(warp));
    }

    private <T> void openConfirmationMenu(Player player, Warp warp, WarpAction<T> action) {
        new ConfirmationMenu<T>(warp)
                .open(player, action);
    }

    @Override
    public BaseGui getBaseGui() {
        return gui();
    }

    @Override
    public short getRows() {
        return (short) getTemplate().getRows();
    }

    @Override
    public String getMenuTitle() {
        return TextUtil.colorize(getTemplate().getTitle());
    }

    @Override
    public void open(Player player) {
        this.player = player;

        fill();
        gui().open(player);
    }

    @Override
    public Player getPlayer() {
        return player;
    }
}
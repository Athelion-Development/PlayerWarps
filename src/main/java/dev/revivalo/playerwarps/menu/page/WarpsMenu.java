package dev.revivalo.playerwarps.menu.page;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.category.Category;
import dev.revivalo.playerwarps.category.CategoryManager;
import dev.revivalo.playerwarps.configuration.file.Config;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.menu.ActionsExecutor;
import dev.revivalo.playerwarps.menu.MenuItem;
import dev.revivalo.playerwarps.menu.sort.Sortable;
import dev.revivalo.playerwarps.util.*;
import dev.revivalo.playerwarps.input.PlayerInput;
import dev.revivalo.playerwarps.warp.Warp;
import dev.revivalo.playerwarps.warp.WarpApproval;
import dev.revivalo.playerwarps.warp.action.SaveWarpAction;
import dev.revivalo.playerwarps.warp.action.PreTeleportToWarpAction;
import dev.triumphteam.gui.builder.item.ItemBuilder;
import dev.triumphteam.gui.guis.BaseGui;
import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import dev.triumphteam.gui.guis.PaginatedGui;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public class WarpsMenu extends Menu {
    private int page = 1;
    private final PaginatedGui paginatedGui;
    private Player player;
    private String categoryName;
    private Sortable sortType;
    private List<Warp> foundWarps;

    /**
     * The warps of every page, in the order they are shown. Only the items of the page the
     * player is looking at exist - with thousands of warps, building an item for each of them on
     * every opening and sorting would hold the server up.
     */
    private List<Warp> shownWarps = Collections.emptyList();
    /** The page number the title of the inventory shows at the moment. */
    private int titledPage = page;
    /** Set while the warps are being collected, the menu cannot be sorted again until then. */
    private volatile boolean loading;

    public WarpsMenu() {
        this.paginatedGui = Gui.paginated()
                .pageSize(getPageSize())
                .rows(getTemplate().getRows())
                .title(Component.text(getTitleOfPage(page)))
                .disableAllInteractions()
                .create();
    }

    @Override
    public void fill(/*List<Warp> foundWarps*/) {
        render(collectWarps());
    }

    private int getPageSize() {
        final int pageSize = getTemplate().getPageSize();
        return pageSize > 0 ? pageSize : getTemplate().getRows() * 9;
    }

    private int getPageCount() {
        return Math.max(1, (int) Math.ceil((double) shownWarps.size() / getPageSize()));
    }

    private String getTitleOfPage(int page) {
        return getTemplate().getTitle().replace("%page%", String.valueOf(page));
    }

    /**
     * Shows the page that many pages further, or back when negative.
     *
     * @return {@code false} when there is no such page
     */
    public boolean turnPage(int by) {
        final int target = page + by;
        if (loading || target < 1 || target > getPageCount()) {
            return false;
        }

        page = target;
        drawPage();
        retitle();
        return true;
    }

    /**
     * Puts the page number into the title. The inventory is created anew for that, which also
     * opens it again, with the items of the page, for the players looking at it.
     */
    private void retitle() {
        titledPage = page;
        paginatedGui.updateTitle(getTitleOfPage(page));
    }

    /**
     * Gathers and sorts the warps to display. Pure data work - it must not touch the Bukkit
     * API so that it can run off the main thread.
     */
    private List<Warp> collectWarps() {
        if (foundWarps != null) {
            return foundWarps;
        }

        final Category openedCategory = CategoryManager.getCategoryFromName(categoryName);

        final List<Warp> warps = new ArrayList<>();

        switch (this) {
            case DefaultWarpsMenu ignored -> {
                if (openedCategory == null || openedCategory.isDefaultCategory()) {
                    warps.addAll(getWarpHandler().getWarps().stream()
                            .filter(Warp::isAccessible)
                            .toList());
                } else {
                    warps.addAll(getWarpHandler().getWarps().stream()
                            .filter(warp -> warp.isAccessible() && (warp.getCategory() == null || warp.getCategory().getType().equalsIgnoreCase(categoryName)))
                            .toList());
                }

                getWarpHandler().getSortingManager().sortWarps(warps, sortType);
            }
            case MyWarpsMenu ignored ->
                    warps.addAll(getWarpHandler().getWarps().stream().filter(warp -> warp.isOwner(player)).toList());
            case FavoriteWarpsMenu ignored -> warps.addAll(getWarpHandler().getPlayerFavoriteWarps(player));
            case ApprovalsMenu ignored -> warps.addAll(WarpApproval.getPendingWarps());
            default -> {
            }
        }

        return warps;
    }

    /**
     * Builds the items and puts them into the inventory. Touches the Bukkit API, so it has to
     * run on the main thread.
     */
    private void render(final List<Warp> warps) {
        for (MenuItem<?> item : getTemplate().getItems()) {
            getBaseGui().setItem(
                    item.getSlots(),
                    item.draw()
                            .asGuiItem(event -> {
                                if (!item.getClickActions().isEmpty()) {
                                    ActionsExecutor.executeActions(player, item.getClickActions());
                                }
                            })
            );
        }

        shownWarps = warps;
        // The warps may have got fewer since the page was chosen.
        page = Math.min(Math.max(page, 1), getPageCount());

        drawPage();
    }

    /**
     * Replaces the warp items with those of the current page. The paginated GUI only ever holds
     * this one page, turning the pages is done by {@link #turnPage}.
     */
    private void drawPage() {
        paginatedGui.clearPageItems();

        final int pageSize = getPageSize();
        final int from = Math.min((page - 1) * pageSize, shownWarps.size());
        final List<Warp> warps = shownWarps.subList(from, Math.min(from + pageSize, shownWarps.size()));

        final Lang warpLore = this instanceof MyWarpsMenu ? Lang.OWN_WARP_LORE
                : this instanceof ApprovalsMenu ? Lang.APPROVAL_WARP_LORE
                : Lang.WARP_LORE;

        GuiItem guiItem;
        if (warps.isEmpty()) { //TODO: When empty - add info that no warps are found
//            if (this instanceof MyWarpsMenu && Config.ENABLE_HINTS.asBoolean()) {
//                guiItem = new GuiItem(
//                        ItemUtil.getItem(Config.HELP_ITEM.asUppercase())
//                                .setName(Lang.HELP_DISPLAY_NAME.asColoredString())
//                                .setLore(Lang.HELP_LORE.asReplacedList())
//                                .build()
//                );
//                paginatedGui.setItem(Config.WARP_LISTING_MENU_SIZE.asInteger() - 32, guiItem);
//            } else {
//                guiItem = new GuiItem(
//                        ItemUtil.getItem(Config.NO_WARP_FOUND_ITEM.asUppercase())
//                                .setName(Lang.NO_WARP_FOUND.asColoredString())
//                                .build()
//                );
//                paginatedGui.setItem(Config.WARP_LISTING_MENU_SIZE.asInteger() - 32, guiItem);
//            }
        } else {
            for (Warp warp : warps) {
                if (warp.getLocation() == null) {
                    guiItem = new GuiItem(ItemBuilder
                            .from(Material.BARRIER)
                            .setName(warp.getDisplayName())
                            .setLore(Lang.WARP_IN_DELETED_WORLD.asColoredString())
                            .build());

                    // The warp cannot be visited, but its owner still has to be able to relocate or
                    // remove it.
                    guiItem.setAction(event -> {
                        if (this instanceof ApprovalsMenu approvalsMenu) {
                            approvalsMenu.handleClick(event.getClick(), warp);
                            return;
                        }

                        if (event.isRightClick() && warp.canManage(player)
                                && player.hasPermission("playerwarps.settings")) {
                            new ManageMenu(warp).openFor(player);
                        }
                    });
                } else {
                    List<String> lore = warpLore.asReplacedList(player, new HashMap<>() {{
                                put("%creationDate%", DateUtil.getFormatter().format(warp.getDateCreated()));
                                put("%category%", warp.getCategory() == null ? "-" : warp.getCategory().getDisplayName());
                                put("%world%", warp.getLocation().getWorld().getName());
                                put("%voters%", String.valueOf(warp.getReviewers().size()));
                                put("%price%", warp.getAdmission() == 0
                                        ? Lang.FREE_OF_CHARGE.asColoredString()
                                        : NumberUtil.formatNumber(warp.getAdmission()) + " " + Config.CURRENCY_SYMBOL.asString());
                                put("%today%", String.valueOf(warp.getTodayVisits()));
                                put("%status%", warp.getStatusText());
                                put("%ratings%", String.valueOf(NumberUtil.round(warp.getConvertedRating(), 1)));
                                put("%stars%", TextUtil.createRatingFormat(warp));
//                                        put("%lore%", warp.getDescription() == null
//                                                ? Lang.NO_DESCRIPTION.asColoredString()
//                                                : TextUtil.splitLoreIntoLines(warp.getDescription(), 5));
                                put("%visits%", String.valueOf(warp.getVisits()));
                                put("%unique_visits%", String.valueOf(warp.getUniqueVisits()));
                                put("%owner-name%", warp.getOwnerName());
                                put("%x%", String.valueOf(warp.getLocation().getBlockX()));
                                put("%y%", String.valueOf(warp.getLocation().getBlockY()));
                                put("%z%", String.valueOf(warp.getLocation().getBlockZ()));
                            }}
                    );

                    guiItem = (warp.getMenuItem() == null
                                    ? ItemUtil.getItem(Config.DEFAULT_WARP_ITEM.asString())//, warp.getOwner())
                                    : ItemUtil.getItem(warp.getMenuItem()))
                            .setName(TextUtil.colorize(Config.WARP_NAME_FORMAT.asString().replace("%warpName%", warp.getDisplayName())))
                            .setLore(TextUtil.colorize(TextUtil.insertListIntoList(
                                            lore,
                                            TextUtil.splitByWords(warp.getDescription() == null ? Lang.NO_DESCRIPTION.asColoredString() : warp.getDescription(), 5, Config.WARP_DESCRIPTION_COLOR.asString())
                                    )
                            )).asGuiItem();

                    guiItem.setAction(event -> {
                        if (this instanceof ApprovalsMenu approvalsMenu) {
                            approvalsMenu.handleClick(event.getClick(), warp);
                            return;
                        }

                        if (getWarpHandler().areWarps()) {
                            switch (event.getClick()) {
                                case LEFT:
                                case SHIFT_LEFT:
                                    player.closeInventory();
                                    new PreTeleportToWarpAction().proceed(player, warp);
                                    break;
                                case RIGHT:
                                case SHIFT_RIGHT:
                                    if (this instanceof MyWarpsMenu) {
                                        if (!player.hasPermission("playerwarps.settings")) {
                                            player.sendMessage(Lang.INSUFFICIENT_PERMISSIONS.asColoredString().replace("%permission%", "playerwarps.settings"));
                                            return;
                                        }
                                        new ManageMenu(warp).openFor(player);
                                    } else {
                                        if (Config.ENABLE_WARP_RATING.asBoolean()) {
                                            //user.setData(DataSelectorType.ACTUAL_PAGE, page);
                                            new ReviewMenu(warp).openFor(player);
                                        }
                                    }
                                    break;
                                case SWAP_OFFHAND:
                                    //Menu actualMenu = (Menu) user.getData(DataSelectorType.ACTUAL_MENU);
                                    if (this instanceof FavoriteWarpsMenu) {
                                        forceUpdate();
                                    }
                                    new SaveWarpAction().proceed(player, warp, null, null, page);
                                    break;
                            }
                        }
                    });
                }

                paginatedGui.addItem(guiItem);
            }
        }
    }

    /**
     * Sorting collects and draws the warps again, so it waits until the previous run is done.
     */
    public boolean canSort() {
        return !loading;
    }

    @Override
    public BaseGui getBaseGui() {
        return this.paginatedGui;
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
        open(player, "all", getWarpHandler().getSortingManager().getDefaultSortType(), null);
    }

    @Override
    public void open(Player player, String categoryName) {
        open(player, categoryName, getDefaultSortType());
    }

    public void open(Player player, String categoryName, Sortable sortType) {
        open(player, categoryName, sortType, null);
    }

    public void open(Player player, String categoryName, Sortable sortType, List<Warp> foundWarps) {
        this.player = player;
        this.categoryName = categoryName;
        this.sortType = sortType;
        this.foundWarps = foundWarps;

        loading = true;

        shownWarps = Collections.emptyList();
        paginatedGui.clearPageItems();

        // Only the collecting and sorting runs asynchronously - drawing the items and updating
        // the inventory has to happen back on the main thread.
        CompletableFuture.supplyAsync(this::collectWarps, MENU_EXECUTOR)
                .thenAccept(warps -> PlayerWarpsPlugin.get().runSync(() -> {
                    loading = false;
                    render(warps);
                    if (getTemplate().getLayout() != null) setLayout(getPlayer(), this);
                    if (page != titledPage) {
                        // The page asked for does not exist any more.
                        retitle();
                    } else {
                        getBaseGui().update();
                    }
                }))
                .exceptionally(throwable -> {
                    loading = false;
                    PlayerWarpsPlugin.get().getLogger().log(Level.SEVERE, "Failed to build the warps menu", throwable);
                    return null;
                });

        final boolean alreadyOpen = paginatedGui.getInventory().getViewers().contains(player);
        if (page != titledPage) {
            retitle();
            if (alreadyOpen) {
                return;
            }
        }

        paginatedGui.open(player);
    }

    public WarpsMenu setPage(int page) {
        this.page = page;
        return this;
    }

    public int getPage() {
        return page;
    }

    public PaginatedGui getPaginatedGui() {
        return paginatedGui;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public Sortable getSortType() {
        return sortType;
    }

    public List<Warp> getFoundWarps() {
        return foundWarps;
    }

    @Override
    public Player getPlayer() {
        return player;
    }

    public static class MyWarpsMenu extends WarpsMenu {

        @Override
        public String getMenuTitle() {
            return TextUtil.colorize(getTemplate().getTitle());
        }

        @Override
        public short getRows() {
            return (short) getTemplate().getRows();
        }
    }

    public static class FavoriteWarpsMenu extends WarpsMenu {

        @Override
        public String getMenuTitle() {
            return TextUtil.colorize(getTemplate().getTitle());
        }

        @Override
        public short getRows() {
            return (short) getTemplate().getRows();
        }
    }

    /**
     * Warps waiting for approval. Left click visits the warp, right click approves it and
     * shift + right click denies it, asking for a reason first.
     */
    public static class ApprovalsMenu extends WarpsMenu {

        void handleClick(ClickType click, Warp warp) {
            final Player player = getPlayer();
            if (!PermissionUtil.hasPermission(player, PermissionUtil.Permission.VERIFY)) {
                player.closeInventory();
                player.sendMessage(Lang.INSUFFICIENT_PERMISSIONS.asColoredString()
                        .replace("%permission%", PermissionUtil.Permission.VERIFY.asString()));
                return;
            }

            switch (click) {
                case LEFT, SHIFT_LEFT -> {
                    if (warp.getLocation() == null) {
                        return;
                    }
                    player.closeInventory();
                    new PreTeleportToWarpAction().proceed(player, warp);
                }
                case RIGHT -> {
                    WarpApproval.approve(player, warp);
                    reopen(player);
                }
                case SHIFT_RIGHT -> PlayerInput.request(player, Lang.ENTER_DENIAL_REASON, this)
                        .thenAccept(reason -> {
                            WarpApproval.deny(player, warp, reason);
                            reopen(player);
                        });
                default -> {
                }
            }
        }

        private void reopen(Player player) {
            PlayerWarpsPlugin.get().runSync(() -> new ApprovalsMenu().openFor(player));
        }

        @Override
        public String getMenuTitle() {
            return TextUtil.colorize(getTemplate().getTitle());
        }

        @Override
        public short getRows() {
            return (short) getTemplate().getRows();
        }
    }

    public static class DefaultWarpsMenu extends WarpsMenu {

        @Override
        public String getMenuTitle() {
            return TextUtil.colorize(getTemplate().getTitle());
        }

        @Override
        public short getRows() {
            return (short) getTemplate().getRows();
        }
    }
}

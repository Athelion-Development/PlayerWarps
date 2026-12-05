package dev.revivalo.playerwarps.menu.page;

import dev.revivalo.playerwarps.category.Category;
import dev.revivalo.playerwarps.category.CategoryManager;
import dev.revivalo.playerwarps.configuration.file.Config;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.menu.ActionsExecutor;
import dev.revivalo.playerwarps.menu.MenuItem;
import dev.revivalo.playerwarps.util.DateUtil;
import dev.revivalo.playerwarps.util.ItemUtil;
import dev.revivalo.playerwarps.util.NumberUtil;
import dev.revivalo.playerwarps.util.TextUtil;
import dev.revivalo.playerwarps.warp.Warp;
import dev.revivalo.playerwarps.warp.action.PreTeleportToWarpAction;
import dev.revivalo.playerwarps.warp.action.SaveWarpAction;
import dev.revivalo.playerwarps.warp.action.ShowFeaturedWarp;
import dev.revivalo.playerwarps.warp.action.ShowRecommendedWarp;
import dev.triumphteam.gui.guis.BaseGui;
import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class CategoriesMenu extends Menu {
    private final Gui gui;
    private Player player;
    private Map<String, String> placeholders;

    public CategoriesMenu() {
        this.gui = Gui.gui()
                .rows(getRows())
                .title(Component.text(getMenuTitle()))
                .disableAllInteractions()
                .create();
    }

    @Override
    public void fill() {
        // The numbers of an earlier filling are out of date.
        placeholders = null;

        final List<MenuItem<?>> featuredSlots = new ArrayList<>();
        final List<MenuItem<?>> recommendedSlots = new ArrayList<>();

        for (MenuItem<?> item : getTemplate().getItems()) {
            if (item.getAction() instanceof ShowFeaturedWarp) {
                featuredSlots.add(item);
            } else if (item.getAction() instanceof ShowRecommendedWarp) {
                recommendedSlots.add(item);
            } else {
                gui.setItem(item.getSlots(), drawTemplateItem(item));
            }
        }

        fillWarpSlots(featuredSlots, getWarpHandler().getFeaturedWarps());
        fillWarpSlots(recommendedSlots, getWarpHandler().getRecommendedWarps());
    }

    /**
     * Hands the warps out to the configured slots, best one first. The template returns its
     * items in an undefined order, so the slots are sorted to keep the ranking visible.
     */
    private void fillWarpSlots(final List<MenuItem<?>> slots, final List<Warp> warps) {
        slots.sort(Comparator.comparingInt(slot -> slot.getSlots().stream().min(Integer::compareTo).orElse(Integer.MAX_VALUE)));

        int position = 0;
        for (MenuItem<?> item : slots) {
            final Warp warp = position < warps.size() ? warps.get(position) : null;

            gui.setItem(item.getSlots(), warp == null ? drawTemplateItem(item) : drawWarpItem(warp));

            ++position;
        }
    }

    /**
     * The item as it is written in the menu file, used for the categories and for warp slots
     * that have nothing to show yet.
     */
    private GuiItem drawTemplateItem(final MenuItem<?> item) {
        return item.draw(getPlaceholders()).asGuiItem(event -> {
            if (!item.getClickActions().isEmpty()) {
                ActionsExecutor.executeActions(player, item.getClickActions(), this);
            }
        });
    }

    private GuiItem drawWarpItem(final Warp warp) {
        final List<String> lore = Lang.WARP_LORE.asReplacedList(player, new HashMap<>(getPlaceholders()) {{
                    put("%creationDate%", DateUtil.getFormatter().format(warp.getDateCreated()));
                    put("%category%", warp.getCategory() == null ? "" : warp.getCategory().getDisplayName());
                    put("%world%", String.valueOf(warp.getWorldName()));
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
                    put("%recent_visits%", String.valueOf(warp.getRecentVisits(Config.RECOMMENDED_WARPS_PERIOD.asInteger())));
                    put("%owner-name%", warp.getOwnerName());
                }}
        );

        return (warp.getMenuItem() == null
                        ? ItemUtil.getItem(Config.DEFAULT_WARP_ITEM.asString())//, warp.getOwner())
                        : ItemUtil.getItem(warp.getMenuItem()))
                .setName(TextUtil.colorize(Config.WARP_NAME_FORMAT.asReplacedString(new HashMap<>(getPlaceholders()) {{
                    put("%warpName%", warp.getDisplayName());
                }})))
                .setLore(TextUtil.colorize(TextUtil.insertListIntoList(
                                lore,
                                TextUtil.splitByWords(warp.getDescription() == null ? Lang.NO_DESCRIPTION.asColoredString() : warp.getDescription(), 5, Config.WARP_DESCRIPTION_COLOR.asString())
                        )
                )).asGuiItem(event -> {
                    switch (event.getClick()) {
                        case LEFT:
                        case SHIFT_LEFT:
                            player.closeInventory();
                            new PreTeleportToWarpAction().setMenuToOpen(this).proceed(player, warp);
                            break;
                        case RIGHT:
                        case SHIFT_RIGHT:
                            if (Config.ENABLE_WARP_RATING.asBoolean()) {
                                //user.setData(DataSelectorType.ACTUAL_PAGE, page);
                                new ReviewMenu(warp).openFor(player);
                            }
                            break;
                        case SWAP_OFFHAND:
                            //Menu actualMenu = (Menu) user.getData(DataSelectorType.ACTUAL_MENU);
                            new SaveWarpAction().proceed(player, warp, null);
                            break;
                    }
                });
    }

    @Override
    public void open(Player player) {
        this.player = player;

        fill();

        gui.open(player);
    }

    /**
     * Counted once for the whole menu - every count walks through all the warps, and every item
     * of the menu asks for the placeholders.
     */
    private Map<String, String> getPlaceholders() {
        if (placeholders == null) {
            placeholders = countWarps();
        }

        return placeholders;
    }

    private Map<String, String> countWarps() {
        final Map<String, Integer> perCategory = new HashMap<>();
        int accessible = 0;
        int owned = 0;
        for (Warp warp : getWarpHandler().getWarps()) {
            if (warp.isOwner(player)) {
                ++owned;
            }

            if (!warp.isAccessible()) {
                continue;
            }

            ++accessible;
            if (warp.getCategory() != null && warp.getCategory().getType() != null) {
                perCategory.merge(warp.getCategory().getType().toLowerCase(Locale.ROOT), 1, Integer::sum);
            }
        }

        final Map<String, String> counts = new HashMap<>();
        for (Category category : CategoryManager.getCategories()) {
            final String type = category.getType();
            counts.put("%amount_" + type + "%", String.valueOf(type.equalsIgnoreCase("all")
                    ? accessible
                    : perCategory.getOrDefault(type.toLowerCase(Locale.ROOT), 0)));
        }
        counts.put("%amount_saved%", String.valueOf(getWarpHandler().getPlayerFavoriteWarps(player).size()));
        counts.put("%amount_owned%", String.valueOf(owned));

        return counts;
    }

    @Override
    public BaseGui getBaseGui() {
        return this.gui;
    }

    @Override
    public short getRows() {
        return (short) getTemplate().getRows();
    }

    @Override
    public String getMenuTitle() {
        return getTemplate().getTitle();
    }

    @Override
    public Player getPlayer() {
        return player;
    }
}

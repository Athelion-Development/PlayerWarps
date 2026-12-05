package dev.revivalo.playerwarps.warp;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.util.EconomyUtil;
import dev.revivalo.playerwarps.util.NumberUtil;
import dev.revivalo.playerwarps.warp.action.TransferOwnershipAction;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Handing a warp over to another player. The warp counts towards the limit of its owner, so
 * the new owner is asked first - otherwise anybody could fill up somebody else's limit with
 * warps they do not want. Offers are only kept in memory and are gone after a restart.
 */
public final class WarpTransfer {
    private static final int OFFER_SECONDS = 60;

    /** The open offers, by the player they were made to. Main thread only. */
    private static final Map<UUID, Offer> OFFERS = new HashMap<>();

    private WarpTransfer() {
    }

    /**
     * Asks the player whether they want the warp. Nothing changes and nothing is paid until
     * they accept.
     *
     * @return false when the player is still deciding about another warp
     */
    public static boolean offer(Player sender, Player recipient, Warp warp) {
        final Offer pending = OFFERS.get(recipient.getUniqueId());
        if (pending != null && !pending.isExpired()) {
            return false;
        }

        final Offer offer = new Offer(warp.getWarpID(), sender.getUniqueId(), sender.getName(), warp.getName(),
                System.currentTimeMillis() + OFFER_SECONDS * 1000L);
        OFFERS.put(recipient.getUniqueId(), offer);

        sender.sendMessage(Lang.TRANSFER_OFFER_SENT.asColoredString()
                .replace("%player%", recipient.getName())
                .replace("%warp%", warp.getName())
                .replace("%seconds%", String.valueOf(OFFER_SECONDS)));
        recipient.sendMessage(Lang.TRANSFER_OFFER_RECEIVED.asColoredString()
                .replace("%player%", sender.getName())
                .replace("%warp%", warp.getName())
                .replace("%seconds%", String.valueOf(OFFER_SECONDS)));

        final UUID recipientId = recipient.getUniqueId();
        final String recipientName = recipient.getName();
        PlayerWarpsPlugin.get().runDelayed(() -> {
            // Only if it is still this offer - it may have been answered and followed by another.
            if (OFFERS.remove(recipientId, offer)) {
                tellSender(offer, Lang.TRANSFER_OFFER_DECLINED.asColoredString()
                        .replace("%player%", recipientName)
                        .replace("%warp%", offer.warpName()));
            }
        }, OFFER_SECONDS * 20L);

        return true;
    }

    public static void accept(Player recipient) {
        final Offer offer = takeOffer(recipient);
        if (offer == null) {
            return;
        }

        // Everything is checked again: a minute has passed, in which the warp may have been
        // removed or sold, and its owner may have left or spent the fee.
        final Optional<Warp> found = PlayerWarpsPlugin.getWarpHandler().getWarpByID(offer.warpID());
        final Player sender = Bukkit.getPlayer(offer.senderID());
        final TransferOwnershipAction action = new TransferOwnershipAction();
        if (found.isEmpty() || sender == null || !action.isAllowed(sender, found.get())) {
            recipient.sendMessage(Lang.TRANSFER_OFFER_CANCELLED.asColoredString().replace("%warp%", offer.warpName()));
            return;
        }

        final Warp warp = found.get();
        if (!PlayerWarpsPlugin.getWarpHandler().canHaveWarp(recipient)) {
            recipient.sendMessage(Lang.TRANSFER_OFFER_CANCELLED.asColoredString().replace("%warp%", offer.warpName()));
            sender.sendMessage(Lang.LIMIT_REACHED_OTHER.asColoredString().replace("%player%", recipient.getName()));
            return;
        }

        final int fee = action.hasFee() ? action.getFee() : 0;
        if (!EconomyUtil.withdraw(sender, fee)) {
            recipient.sendMessage(Lang.TRANSFER_OFFER_CANCELLED.asColoredString().replace("%warp%", offer.warpName()));
            sender.sendMessage(Lang.INSUFFICIENT_BALANCE_FOR_ACTION.asColoredString()
                    .replace("%price%", NumberUtil.formatNumber(fee)));
            return;
        }

        complete(sender, recipient, warp);

        // Not left to the next autosave, the warp has a new owner and may have been paid for.
        PlayerWarpsPlugin.getWarpHandler().saveWarps();
    }

    public static void decline(Player recipient) {
        final Offer offer = takeOffer(recipient);
        if (offer == null) {
            return;
        }

        recipient.sendMessage(Lang.TRANSFER_OFFER_REFUSED.asColoredString().replace("%warp%", offer.warpName()));
        tellSender(offer, Lang.TRANSFER_OFFER_DECLINED.asColoredString()
                .replace("%player%", recipient.getName())
                .replace("%warp%", offer.warpName()));
    }

    /**
     * Makes the player the owner of the warp and tells both about it. Checks nothing.
     */
    public static void complete(Player sender, Player newOwner, Warp warp) {
        warp.setOwner(newOwner.getUniqueId());
        warp.setOwnerName(newOwner.getName());
        PlayerWarpsPlugin.getWarpHandler().showOnMaps(warp);

        sender.sendMessage(Lang.OWNERSHIP_TRANSFER_SUCCESSFUL.asColoredString()
                .replace("%player%", newOwner.getName())
                .replace("%warp%", warp.getName()));
        newOwner.sendMessage(Lang.OWNERSHIP_TRANSFER_INFO.asColoredString()
                .replace("%player%", sender.getName())
                .replace("%warp%", warp.getName()));
    }

    /**
     * @return the offer made to the player, or null after telling them that there is none
     */
    private static Offer takeOffer(Player recipient) {
        final Offer offer = OFFERS.remove(recipient.getUniqueId());
        if (offer == null || offer.isExpired()) {
            recipient.sendMessage(Lang.TRANSFER_OFFER_NONE.asColoredString());
            return null;
        }

        return offer;
    }

    private static void tellSender(Offer offer, String message) {
        final Player sender = Bukkit.getPlayer(offer.senderID());
        if (sender != null) {
            sender.sendMessage(message);
        }
    }

    private record Offer(UUID warpID, UUID senderID, String senderName, String warpName, long expiresAt) {
        boolean isExpired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }
}

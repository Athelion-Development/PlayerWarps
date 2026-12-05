package dev.revivalo.playerwarps.warp;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.category.Category;
import dev.revivalo.playerwarps.category.CategoryManager;
import dev.revivalo.playerwarps.configuration.file.Config;
import dev.revivalo.playerwarps.configuration.file.Lang;
import dev.revivalo.playerwarps.util.ItemUtil;
import dev.revivalo.playerwarps.util.PermissionUtil;
import dev.revivalo.playerwarps.util.TextUtil;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class Warp implements ConfigurationSerializable {
    public static final String UNKNOWN_OWNER = "Unknown";
    private static final int UNKNOWN_CREATION_PRICE = -1;
    private static final Pattern VALID_NAME = Pattern.compile("[\\p{L}\\p{N}_-]+");

    private static final long DAY_IN_MILLIS = 24L * 60 * 60 * 1000;

    /**
     * How many days of per-day visit counts are kept. It caps the size of the map in data.yml
     * and is independent of the configured trending window, which only has to stay below it.
     */
    public static final int RECENT_VISITS_RETENTION_DAYS = 30;
    /**
     * Keys of the world in a serialized location: Spigot stores its name, newer Paper versions
     * its namespaced key.
     */
    private static final String WORLD_NAME = "world";
    private static final String WORLD_KEY = "world_key";

    private UUID warpID;
    private UUID owner;
    private String ownerName;
    private WarpStatus status;
    private boolean verificationNeeded;
    /**
     * What the owner paid for creating a warp that still waits for approval, given back when
     * the warp is denied. Zero once the warp is approved.
     */
    private int approvalFee;
    /**
     * What the owner paid for creating the warp, which caps the refund for removing it.
     * Negative for warps created before this was stored, whose price is not known.
     */
    private int creationPrice = UNKNOWN_CREATION_PRICE;
    private String name;
    private String displayName;
    private String password;
    private String description;
    private String stars;
    private Location location;
    /**
     * The stored location of a warp whose world is not loaded, exactly as it was read from
     * data.yml. It is written back unchanged, so the warp keeps its location until the world
     * is loaded again instead of losing it on the next save.
     */
    private Map<String, Object> unresolvedLocation;
    private boolean locationRestoreFailed;
    private int rating;
    private int visits;
    private int todayVisits;
    private int admission;
    private long dateCreated;
    private long lastActivity;
    private long featuredTimestamp;
    private Set<UUID> reviewers = new HashSet<>();
    private Set<UUID> uniqueVisitors = new HashSet<>();
    // Written when a player arrives and read while a menu is built, which need not be the
    // same thread, so iteration must not throw a ConcurrentModificationException.
    private Map<Long, Integer> recentVisits = new ConcurrentHashMap<>();
    private Set<UUID> blockedPlayers = new HashSet<>();
    private Category category;
    private ItemStack menuItem;
    /**
     * Goes up with every change of a stored value and is not stored itself. The SQL storage
     * remembers it, to find the warps changed since they were last written without comparing
     * every value of every warp.
     */
    private final AtomicInteger revision = new AtomicInteger();
    private boolean storedFormOutdated;
    /**
     * The players whose visit was already counted on {@link #countedDay}. Not stored - after a
     * restart a player can be counted once more that day, which does no harm.
     */
    private final Set<UUID> countedVisitors = ConcurrentHashMap.newKeySet();
    private volatile long countedDay;

    public Warp(Map<String, Object> map) {
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            // One unreadable value must not cost the whole warp. It is skipped and reported,
            // and the warp keeps the default for that field.
            try {
                readValue(entry.getKey(), entry.getValue());
            } catch (RuntimeException ex) {
                PlayerWarpsPlugin.get().getLogger().warning(String.format("Warp %s: ignoring invalid value of '%s' (%s): %s",
                        map.getOrDefault("name", map.get("uuid")), entry.getKey(), entry.getValue(), ex));
            }
        }

        if (status == null) {
            status = WarpStatus.OPENED;
        }

        // Resolved once after the whole map is read, not per key. A name stored with the warp
        // wins, because the server's user cache expires after about a month and would otherwise
        // turn every owner who has not logged in recently into "Unknown".
        if (ownerName == null || ownerName.isEmpty()) {
            ownerName = lookupOwnerName();
        }

        // A display name equal to the warp name means the owner never customized it, so it is
        // dropped to let getDisplayName() fall back to the name and follow renames.
        if (Objects.equals(displayName, name)) {
            displayName = null;
        }

        stars = TextUtil.createRatingFormat(this);
    }

    @SuppressWarnings("unchecked")
    private void readValue(String key, Object value) {
        switch (key) {
            case "uuid": warpID = value == null ? null : UUID.fromString(String.valueOf(value)); break;
            case "name": setName(value == null ? null : String.valueOf(value)); break;
            case "display-name": setDisplayName(value == null ? null : String.valueOf(value)); break;
            case "owner-id": setOwner(value == null ? null : UUID.fromString(String.valueOf(value))); break;
            case "owner-name": setOwnerName(value == null ? null : String.valueOf(value)); break;
            case "need-verification": setVerificationNeeded(Boolean.parseBoolean(String.valueOf(value))); break;
            case "approval-fee": setApprovalFee(toInt(value)); break;
            case "creation-price": if (value != null) setCreationPrice(toInt(value)); break;
            case "loc":
                if (value instanceof Location) {
                    setLocation((Location) value);
                } else if (value instanceof Map) {
                    setUnresolvedLocation((Map<String, Object>) value);
                }
                break;
            case "lore": setDescription(value == null ? null : String.valueOf(value)); break;
            case "type": // category in old versions
            case "category": setCategory(CategoryManager.getCategoryFromName(value == null ? null : String.valueOf(value))); break;
            case "item":
                if (value instanceof String) {
                    setMenuItem(ItemUtil.getItem((String) value).build());
                } else if (value instanceof ItemStack) {
                    setMenuItem((ItemStack) value);
                }
                break;
            case "ratings": setRating(toInt(value)); break;
            case "reviewers": setReviewers(toUuidSet(value)); break;
            case "blocked-players": setBlockedPlayers(toUuidSet(value)); break;
            case "unique-visitors": setUniqueVisitors(toUuidSet(value)); break;
            case "visits": setVisits(toInt(value)); break;
            case "recent-visits": setRecentVisits(readRecentVisits(value)); break;
            case "status": setStatus(value == null ? null : WarpStatus.valueOf(String.valueOf(value).toUpperCase(Locale.ENGLISH))); break;
            // A missing password is stored as null and must not turn into the text "null".
            case "password": setStoredPassword(value == null ? null : String.valueOf(value)); break;
            case "admission": setAdmission(toInt(value)); break;
            case "date-created": setDateCreated(toLong(value)); break;
            case "last-activity": setLastActivity(toLong(value)); break;
            case "featured": setFeaturedTimestamp(toLong(value)); break;
        }
    }

    private static int toInt(Object value) {
        if (value == null) return 0;
        return value instanceof Number number ? number.intValue() : Integer.parseInt(String.valueOf(value).trim());
    }

    private static long toLong(Object value) {
        if (value == null) return 0;
        return value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value).trim());
    }

    /**
     * Invalid entries are dropped one by one, so a single bad UUID keeps the rest of the list.
     */
    private static Set<UUID> toUuidSet(Object value) {
        final Set<UUID> result = new HashSet<>();
        if (!(value instanceof Collection<?> collection)) {
            return result;
        }

        for (Object entry : collection) {
            try {
                result.add(UUID.fromString(String.valueOf(entry)));
            } catch (IllegalArgumentException ignored) {
            }
        }

        return result;
    }

    /**
     * Whether the warp has everything it needs to be used and saved. Warps missing their ID,
     * owner or name are not loaded, but kept in data.yml as they are.
     */
    public boolean isComplete() {
        return warpID != null && owner != null && name != null;
    }

    @NotNull
    @Override
    public Map<String, Object> serialize() {
        return new HashMap<String, Object>() {{
            put("uuid", getWarpID().toString());
            put("name", getName());
            put("display-name", getRawDisplayName());
            put("owner-id", getOwner() == null ? null : getOwner().toString());
            // Never persist the placeholder, so the name is looked up again next time.
            put("owner-name", UNKNOWN_OWNER.equals(ownerName) ? null : ownerName);
            put("loc", getLocation() != null ? getLocation() : unresolvedLocation);
            put("lore", getDescription());
            put("item", getMenuItem());
            put("ratings", getRating());
            put("need-verification", isVerificationNeeded());
            put("approval-fee", getApprovalFee());
            // Left out while unknown, so it does not turn into "created for free" on the next load.
            put("creation-price", hasKnownCreationPrice() ? creationPrice : null);
            put("reviewers", getReviewers().stream().map(UUID::toString).collect(Collectors.toList()));
            put("blocked-players", getBlockedPlayers().stream().map(UUID::toString).collect(Collectors.toList()));
            put("unique-visitors", getUniqueVisitors().stream().map(UUID::toString).collect(Collectors.toList()));
            put("category", getCategory() == null ? "all" : getCategory().getType());
            put("password", getPassword());
            put("visits", getVisits());
            put("recent-visits", serializeRecentVisits());
            put("status", getStatus().name());
            put("admission", getAdmission());
            put("date-created", getDateCreated());
            put("last-activity", getLastActivity());
            put("featured", getFeaturedTimestamp());
        }};
    }

    /**
     * Takes over every stored value of another version of this warp, for example one changed
     * by another server. The object itself stays, as menus and players may hold on to it.
     */
    public void updateFrom(Warp other) {
        owner = other.owner;
        ownerName = other.ownerName;
        status = other.status;
        verificationNeeded = other.verificationNeeded;
        approvalFee = other.approvalFee;
        creationPrice = other.creationPrice;
        name = other.name;
        displayName = other.displayName;
        password = other.password;
        description = other.description;
        stars = other.stars;
        location = other.location;
        unresolvedLocation = other.unresolvedLocation;
        locationRestoreFailed = other.locationRestoreFailed;
        rating = other.rating;
        visits = other.visits;
        admission = other.admission;
        dateCreated = other.dateCreated;
        lastActivity = other.lastActivity;
        featuredTimestamp = other.featuredTimestamp;
        reviewers = other.reviewers;
        uniqueVisitors = other.uniqueVisitors;
        recentVisits = other.recentVisits;
        blockedPlayers = other.blockedPlayers;
        category = other.category;
        menuItem = other.menuItem;
        markChanged();
    }

//    public SkullBuilder getItem() {
//        if (tempItem == null) {
//            PlayerWarpsPlugin.get().getLogger().info("Temp item");
//            tempItem = ItemBuilder.skull().owner(PlayerWarpsPlugin.get().getServer().getOfflinePlayer(owner));
//            //tempItem = ItemUtil.getItem(Config.DEFAULT_WARP_ITEM.asString(), owner);
//        }
//
//        return tempItem;
//    }

    /**
     * Has to be called by everything that changes a value {@link #serialize()} writes.
     */
    private void markChanged() {
        revision.incrementAndGet();
    }

    /**
     * A number that is different after the warp was changed.
     */
    public int getRevision() {
        return revision.get();
    }

    public float getConvertedRating() {
        return (float) getRating() / getReviewers().size();
    }

    /**
     * Whether a new warp may be called like this. Names are typed in by players and put into
     * menus and messages, so color codes ({@code &c}, {@code <#ff0000>}) and placeholders
     * ({@code %player_name%}) must not get through. Letters and digits of any alphabet are fine.
     */
    public static boolean isValidName(String name) {
        return name != null && VALID_NAME.matcher(name).matches();
    }

    /**
     * Whether the warp gets a marker on the web maps. A warp behind a password or an admission
     * only does when {@code show-protected-warps-on-maps} is enabled - the marker gives away
     * where it is, so players could walk there without the password or paying.
     */
    public boolean isShownOnMaps() {
        if (!isAccessible()) {
            return false;
        }

        return (!isPasswordProtected() && !hasAdmission()) || Config.SHOW_PROTECTED_WARPS_ON_MAPS.asBoolean();
    }

    public boolean isPasswordProtected(){
        return getStatus() == WarpStatus.PASSWORD_PROTECTED;
    }

    public boolean isVerified() {
        return !verificationNeeded;
    }

    public boolean isAccessible(){
        return isVerified() && getStatus() != WarpStatus.CLOSED;
    }

    /**
     * Whether the player may approve or deny this warp. Only warps waiting for approval can be.
     */
    public boolean canBeApprovedBy(Player player) {
        return isVerificationNeeded() && PermissionUtil.hasPermission(player, PermissionUtil.Permission.VERIFY);
    }

    /**
     * The status shown in menus. A warp waiting for approval is hidden whatever its status is,
     * so that is shown instead.
     */
    public String getStatusText() {
        return isVerificationNeeded() ? Lang.AWAITING_APPROVAL_STATUS.asColoredString() : getStatus().getText();
    }

    public boolean canManage(Player player){
        return PermissionUtil.hasPermission(player, PermissionUtil.Permission.MANAGE_OTHERS)
            || Objects.equals(player.getUniqueId(), getOwner());
    }

    public boolean isBlocked(UUID playerUuid) {
        return blockedPlayers.contains(playerUuid);
    }

    public void block(OfflinePlayer player) {
        blockedPlayers.add(player.getUniqueId());
        markChanged();
    }

    public void unblock(OfflinePlayer player) {
        blockedPlayers.remove(player.getUniqueId());
        markChanged();
    }

    public boolean isBlocked(OfflinePlayer player) {
        return isBlocked(player.getUniqueId());
    }

    public boolean isOwner(Player player) {
        return Objects.equals(owner, player.getUniqueId());
    }

    public UUID getWarpID() {
        return warpID;
    }

    public void setWarpID(UUID warpID) {
        this.warpID = warpID;
        markChanged();
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
        markChanged();
    }

    public String getDisplayName() {
        return displayName == null ? name : TextUtil.colorize(displayName);
    }

    /**
     * Display name as it was entered by the owner (with &amp; color codes).
     * Used for serialization so the stored value survives a save/load cycle unchanged.
     */
    public String getRawDisplayName() {
        return displayName == null ? name : displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
        markChanged();
    }

    public String getPassword() {
        return password;
    }

    public boolean validatePassword(String passwordToValidate) {
        return WarpPassword.matches(password, passwordToValidate);
    }

    /**
     * @param password the password as the owner typed it. It is only kept as a hash, so it
     *                 cannot be read from data.yml or the database - players reuse passwords.
     */
    public void setPassword(String password) {
        this.password = password == null ? null : WarpPassword.hash(password);
        markChanged();
    }

    /**
     * Takes the password as it was stored. Versions before the hashing stored it as it was
     * typed; such a password is hashed here and written that way with the next save.
     */
    private void setStoredPassword(String stored) {
        if (stored == null || WarpPassword.isHashed(stored)) {
            this.password = stored;
            return;
        }

        this.password = WarpPassword.hash(stored);
        storedFormOutdated = true;
    }

    /**
     * Whether the warp was read from a form older than the one it is written in, so it has to
     * be written again even though none of its values changed since.
     */
    public boolean isStoredFormOutdated() {
        return storedFormOutdated;
    }

    public UUID getOwner() {
        return owner;
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
        markChanged();
    }

    /**
     * @return the location, or null while the warp's world is not loaded
     */
    public Location getLocation() {
        if (location == null && unresolvedLocation != null && !locationRestoreFailed) {
            resolveLocation();
        }

        return location;
    }

    public void setLocation(Location location) {
        if (location == null) {
            return;
        }

        if (location.getWorld() == null) {
            return;
        }

        if (PlayerWarpsPlugin.get().getServer().getWorld(location.getWorld().getName()) == null) {
            return;
        }

        this.location = location;
        this.unresolvedLocation = null;
        markChanged();
    }

    /**
     * Keeps the serialized location of a warp whose world could not be found. Once the world is
     * loaded, {@link #getLocation()} turns it into a real location.
     */
    public void setUnresolvedLocation(Map<String, Object> serializedLocation) {
        if (serializedLocation == null || location != null) {
            return;
        }

        this.unresolvedLocation = new LinkedHashMap<>(serializedLocation);
        markChanged();
        resolveLocation();
    }

    public boolean hasUnresolvedLocation() {
        return location == null && unresolvedLocation != null;
    }

    /**
     * Name of the warp's world, also while that world is not loaded. Null if the warp has no
     * location at all.
     */
    public String getWorldName() {
        final Location resolved = getLocation();
        if (resolved != null && resolved.getWorld() != null) {
            return resolved.getWorld().getName();
        }

        if (unresolvedLocation == null) {
            return null;
        }

        Object worldName = unresolvedLocation.get(WORLD_KEY);
        if (worldName == null) {
            worldName = unresolvedLocation.get(WORLD_NAME);
        }

        return worldName == null ? null : String.valueOf(worldName);
    }

    private void resolveLocation() {
        if (findWorld(unresolvedLocation) == null) {
            return;
        }

        try {
            location = Location.deserialize(unresolvedLocation);
            unresolvedLocation = null;
            markChanged();
        } catch (RuntimeException ex) {
            // Still kept and saved as it is, only no longer retried on every access.
            locationRestoreFailed = true;
            PlayerWarpsPlugin.get().getLogger().warning("Cannot restore the location of warp " + name + ": " + ex.getMessage());
        }
    }

    /**
     * The loaded world a serialized location points to, or null. Spigot stores the world's
     * name, newer Paper versions its key instead (for example minecraft:overworld).
     */
    private static World findWorld(Map<String, Object> serializedLocation) {
        final Object worldKey = serializedLocation.get(WORLD_KEY);
        if (worldKey != null) {
            for (World world : PlayerWarpsPlugin.get().getServer().getWorlds()) {
                if (world.getKey().toString().equals(String.valueOf(worldKey))) {
                    return world;
                }
            }

            return null;
        }

        final Object worldName = serializedLocation.get(WORLD_NAME);
        return worldName == null ? null : PlayerWarpsPlugin.get().getServer().getWorld(String.valueOf(worldName));
    }

    public int getRating() {
        return rating;
    }

    public double getReview() {
        return (double) rating / (getReviewers().isEmpty() ? 1 : getReviewers().size());
    }

    public void setRating(int rating) {
        this.rating = rating;
        markChanged();
    }

    public Set<UUID> getReviewers() {
        return reviewers;
    }

    public void setReviewers(Set<UUID> reviewers) {
        this.reviewers = reviewers == null ? new HashSet<>() : reviewers;
        markChanged();
    }

    public void addReviewer(UUID playerUuid) {
        reviewers.add(playerUuid);
        markChanged();
    }

    public Set<UUID> getBlockedPlayers() {
        return blockedPlayers == null ? Collections.emptySet() : blockedPlayers;
    }

    public void setBlockedPlayers(Set<UUID> blockedPlayers) {
        this.blockedPlayers = blockedPlayers == null ? new HashSet<>() : blockedPlayers;
        markChanged();
    }

    public int getVisits() {
        return visits;
    }

    public void setVisits(int visits) {
        this.visits = visits;
        markChanged();
    }

    public Set<UUID> getUniqueVisitors() {
        return uniqueVisitors == null ? Collections.emptySet() : uniqueVisitors;
    }

    public void setUniqueVisitors(Set<UUID> uniqueVisitors) {
        this.uniqueVisitors = uniqueVisitors == null ? new HashSet<>() : uniqueVisitors;
        markChanged();
    }

    /**
     * Number of distinct players that have visited this warp.
     */
    public int getUniqueVisits() {
        return getUniqueVisitors().size();
    }

    /**
     * Records a visitor. Returns true if this was their first visit of this warp.
     */
    public boolean addUniqueVisitor(UUID playerUuid) {
        if (uniqueVisitors == null) {
            uniqueVisitors = new HashSet<>();
        }

        final boolean firstVisit = uniqueVisitors.add(playerUuid);
        if (firstVisit) {
            markChanged();
        }

        return firstVisit;
    }

    public Map<Long, Integer> getRecentVisits() {
        return recentVisits == null ? Collections.emptyMap() : recentVisits;
    }

    public void setRecentVisits(Map<Long, Integer> recentVisits) {
        this.recentVisits = recentVisits == null ? new ConcurrentHashMap<>() : recentVisits;
        markChanged();
    }

    /**
     * Adds one visit to today's bucket and drops buckets that fell out of the retention window,
     * so the map stays bounded no matter how long the warp lives.
     */
    public void recordVisit(UUID visitor) {
        if (recentVisits == null) {
            recentVisits = new ConcurrentHashMap<>();
        }

        final long today = currentDay();
        if (countedDay != today) {
            countedVisitors.clear();
            countedDay = today;
        }

        // A player counts once a day. The recommended warps are picked by these numbers, and
        // teleporting to a warp over and over must not be a way to get it there.
        if (!countedVisitors.add(visitor)) {
            return;
        }

        recentVisits.merge(today, 1, Integer::sum);
        recentVisits.keySet().removeIf(day -> day <= today - RECENT_VISITS_RETENTION_DAYS);
        markChanged();
    }

    /**
     * Number of visits over the last {@code days} days, today included.
     */
    public int getRecentVisits(int days) {
        if (days <= 0) {
            return 0;
        }

        final long oldestDay = currentDay() - (days - 1);
        int sum = 0;
        for (Map.Entry<Long, Integer> entry : getRecentVisits().entrySet()) {
            if (entry.getKey() >= oldestDay) {
                sum += entry.getValue();
            }
        }

        return sum;
    }

    /**
     * Day number the visit counters are bucketed by, counted from the epoch in UTC.
     */
    public static long currentDay() {
        return System.currentTimeMillis() / DAY_IN_MILLIS;
    }

    /**
     * Visit buckets keyed by day, as strings, because YAML mappings are read back with string
     * keys. Returns null when there is nothing to store, to keep data.yml free of empty maps.
     */
    private Map<String, Object> serializeRecentVisits() {
        if (getRecentVisits().isEmpty()) {
            return null;
        }

        // Buckets past the retention window are left out, so a warp nobody visits any more
        // stops taking up room in the file without serialize() having to change state.
        final long oldestDay = currentDay() - RECENT_VISITS_RETENTION_DAYS;

        final Map<String, Object> serialized = new HashMap<>();
        for (Map.Entry<Long, Integer> entry : getRecentVisits().entrySet()) {
            if (entry.getKey() > oldestDay) {
                serialized.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }

        return serialized.isEmpty() ? null : serialized;
    }

    /**
     * Reads the visit buckets back. The value arrives either as a plain map or as a section,
     * depending on whether the warp was deserialized while loading the file or afterwards.
     */
    private static Map<Long, Integer> readRecentVisits(Object value) {
        final Map<Long, Integer> parsed = new ConcurrentHashMap<>();

        final Map<?, ?> raw;
        if (value instanceof ConfigurationSection section) {
            raw = section.getValues(false);
        } else if (value instanceof Map<?, ?> map) {
            raw = map;
        } else {
            return parsed;
        }

        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            try {
                parsed.put(Long.parseLong(String.valueOf(entry.getKey())), Integer.parseInt(String.valueOf(entry.getValue())));
            } catch (NumberFormatException ignored) {
                // A hand-edited data.yml should not keep the whole warp from loading.
            }
        }

        return parsed;
    }

    public int getTodayVisits() {
        return todayVisits;
    }

    public void setTodayVisits(int todayVisits) {
        this.todayVisits = todayVisits;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
        markChanged();
    }

    public boolean hasAdmission() {
        return admission > 0;
    }

    public int getAdmission() {
        return admission;
    }

    public void setAdmission(int admission) {
        this.admission = admission;
        markChanged();
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
        markChanged();
    }

    public WarpStatus getStatus() {
        return status;
    }

    public void setStatus(WarpStatus status) {
        this.status = status == null ? WarpStatus.OPENED : status;
        markChanged();
    }

    public long getDateCreated() {
        return dateCreated;
    }

    public void setDateCreated(long dateCreated) {
        this.dateCreated = dateCreated;
        markChanged();
    }

    public long getLastActivity() {
        return lastActivity;
    }

    public void setLastActivity(long lastActivity) {
        this.lastActivity = lastActivity;
        markChanged();
    }

    public ItemStack getMenuItem() {
        return menuItem;
    }

    public void setMenuItem(ItemStack menuItem) {
        this.menuItem = menuItem;
        markChanged();
    }

    public String getStars() {
        return stars;
    }

    public void setStars(String stars) {
        this.stars = stars;
    }

    @Override
    public String toString(){return warpID.toString();}

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Warp warp = (Warp) o;
        return Objects.equals(warpID, warp.warpID);
    }

    @Override
    public int hashCode() {
        return Objects.hash(warpID);
    }

    public boolean isVerificationNeeded() {
        return verificationNeeded;
    }

    public void setVerificationNeeded(boolean verificationNeeded) {
        this.verificationNeeded = verificationNeeded;
        markChanged();
    }

    public int getApprovalFee() {
        return approvalFee;
    }

    public void setApprovalFee(int approvalFee) {
        this.approvalFee = Math.max(0, approvalFee);
        markChanged();
    }

    /**
     * False for warps created before the price was stored.
     */
    public boolean hasKnownCreationPrice() {
        return creationPrice >= 0;
    }

    public int getCreationPrice() {
        return Math.max(0, creationPrice);
    }

    public void setCreationPrice(int creationPrice) {
        this.creationPrice = Math.max(0, creationPrice);
        markChanged();
    }

    public long getFeaturedTimestamp() {
        return featuredTimestamp;
    }

    public void setFeaturedTimestamp(long featuredTimestamp) {
        this.featuredTimestamp = featuredTimestamp;
        markChanged();
    }

    public String getOwnerName() {
        return ownerName == null ? UNKNOWN_OWNER : ownerName;
    }

    public boolean hasKnownOwnerName() {
        return ownerName != null && !ownerName.isEmpty() && !ownerName.equals(UNKNOWN_OWNER);
    }

    /**
     * Re-reads the owner name from the server. Call from the main thread only.
     */
    public void refreshOwnerName() {
        final String resolved = lookupOwnerName();
        if (!UNKNOWN_OWNER.equals(resolved)) {
            ownerName = resolved;
            markChanged();
        }
    }

    private String lookupOwnerName() {
        if (owner == null) {
            return UNKNOWN_OWNER;
        }

        final Player onlineOwner = PlayerWarpsPlugin.get().getServer().getPlayer(owner);
        if (onlineOwner != null) {
            return onlineOwner.getName();
        }

        final OfflinePlayer offlinePlayer = PlayerWarpsPlugin.get().getServer().getOfflinePlayer(owner);
        return offlinePlayer.getName() != null ? offlinePlayer.getName() : UNKNOWN_OWNER;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
        markChanged();
    }
}
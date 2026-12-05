package dev.revivalo.playerwarps.util;

import dev.revivalo.playerwarps.PlayerWarpsPlugin;
import dev.revivalo.playerwarps.hook.HookRegister;
import dev.revivalo.playerwarps.hook.register.PlaceholderApiHook;
import dev.revivalo.playerwarps.menu.ActionType;
import dev.revivalo.playerwarps.menu.ClickAction;
import dev.revivalo.playerwarps.warp.Warp;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.List;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TextUtil {
    private static Method COLOR_FROM_CHAT_COLOR;
    private static Method CHAT_COLOR_FROM_COLOR;
    private static final boolean hexSupport;
    private static final Pattern gradient = Pattern.compile("<(#[A-Fa-f0-9]{6})>(.*?)</(#[A-Fa-f0-9]{6})>");
    ;
    private static final Pattern singleHexColor = Pattern.compile("<(#[A-Fa-f0-9]{6})>(.*?)");
    private static final Pattern legacyGradient = Pattern.compile("<(&[A-Za-z0-9])>(.*?)</(&[A-Za-z0-9])>");
    ;
    private static final Pattern rgb = Pattern.compile("&\\{(#[A-Fa-f0-9]{6})}");
    ;
    /** {@code &#ff8800}, the way most other plugins write a hex color. */
    private static final Pattern ampersandHex = hexAfter('&');

    private static Pattern hexAfter(char colorSymbol) {
        return Pattern.compile(Pattern.quote(String.valueOf(colorSymbol)) + "(#[A-Fa-f0-9]{6})");
    }

    static {
        try {
            COLOR_FROM_CHAT_COLOR = ChatColor.class.getDeclaredMethod("getColor");
            CHAT_COLOR_FROM_COLOR = ChatColor.class.getDeclaredMethod("of", Color.class);
        } catch (NoSuchMethodException e) {
            COLOR_FROM_CHAT_COLOR = null;
            CHAT_COLOR_FROM_COLOR = null;
        }
        hexSupport = CHAT_COLOR_FROM_COLOR != null;
    }

    public static String colorize(String text) {
        return colorize(text, '&');
    }

    public static List<String> colorize(List<String> list) {
        List<String> coloredList = new ArrayList<>();
        for (String line : list) {
            coloredList.add(colorize(line));
        }

        return coloredList;
    }

    public static String colorize(String text, char colorSymbol) {
        if (text == null) {
            text = "Not found";
        }

        // Warp names and descriptions end up here, so text typed by a player must never be
        // able to fail the whole menu it is drawn in.
        try {
            text = applyHexColors(text, colorSymbol);
        } catch (RuntimeException ignored) {
        }

        return ChatColor.translateAlternateColorCodes(colorSymbol, text);
    }

    private static String applyHexColors(String text, char colorSymbol) {
        Matcher g = gradient.matcher(text);
        Matcher l = legacyGradient.matcher(text);
        Matcher r = rgb.matcher(text);
        Matcher s = singleHexColor.matcher(text);

        while (g.find()) {
            Color start = Color.decode(g.group(1));
            String between = g.group(2);
            Color end = Color.decode(g.group(3));
            if (hexSupport) text = text.replace(g.group(0), rgbGradient(between, start, end, colorSymbol));
            else text = text.replace(g.group(0), between);
        }
        while (l.find()) {
            char first = l.group(1).charAt(1);
            String between = l.group(2);
            char second = l.group(3).charAt(1);
            ChatColor firstColor = ChatColor.getByChar(first);
            ChatColor secondColor = ChatColor.getByChar(second);
            if (firstColor == null) firstColor = ChatColor.WHITE;
            if (secondColor == null) secondColor = ChatColor.WHITE;
            if (hexSupport)
                text = text.replace(l.group(0), rgbGradient(between, fromChatColor(firstColor), fromChatColor(secondColor), colorSymbol));
            else text = text.replace(l.group(0), between);
        }
        while (r.find()) {
            if (hexSupport) {
                ChatColor color = fromColor(Color.decode(r.group(1)));
                text = text.replace(r.group(0), color + "");
            } else {
                text = text.replace(r.group(0), "");
            }
        }
        while (s.find()) {
            Color color = Color.decode(s.group(1));
            String content = s.group(2);
            if (hexSupport) {
                ChatColor chatColor = fromColor(color);
                text = text.replace(s.group(0), chatColor + content);
            } else {
                text = text.replace(s.group(0), content);
            }
        }

        // Last, so the gradients above still find their own &-codes untouched.
        final Matcher a = (colorSymbol == '&' ? ampersandHex : hexAfter(colorSymbol)).matcher(text);
        final StringBuilder result = new StringBuilder();
        while (a.find()) {
            a.appendReplacement(result, hexSupport
                    ? Matcher.quoteReplacement(fromColor(Color.decode(a.group(1))).toString())
                    : "");
        }
        a.appendTail(result);

        return result.toString();
    }

    public static String removeColors(String text) {
        return ChatColor.stripColor(text);
    }

    public static List<Character> charactersWithoutColors(String text) {
        text = removeColors(text);
        final List<Character> result = new ArrayList<>();
        for (char var : text.toCharArray()) {
            result.add(var);
        }
        return result;
    }

    public static List<String> charactersWithColors(String text) {
        return charactersWithColors(text, '§');
    }

    public static List<String> charactersWithColors(String text, char colorSymbol) {
        final List<String> result = new ArrayList<>();
        StringBuilder colors = new StringBuilder();
        boolean colorInput = false;
        boolean reading = false;
        for (char var : text.toCharArray()) {
            if (colorInput) {
                colors.append(var);
                colorInput = false;
            } else {
                if (var == colorSymbol) {
                    if (!reading) {
                        colors = new StringBuilder();
                    }
                    colorInput = true;
                    reading = true;
                    colors.append(var);
                } else {
                    reading = false;
                    result.add(colors.toString() + var);
                }
            }
        }
        return result;
    }

    private static String rgbGradient(String text, Color start, Color end, char colorSymbol) {
        final StringBuilder builder = new StringBuilder();
        text = ChatColor.translateAlternateColorCodes(colorSymbol, text);
        final List<String> characters = charactersWithColors(text);
        final double[] red = linear(start.getRed(), end.getRed(), characters.size());
        final double[] green = linear(start.getGreen(), end.getGreen(), characters.size());
        final double[] blue = linear(start.getBlue(), end.getBlue(), characters.size());
        if (text.length() == 1) {
            return fromColor(end) + text;
        }
        for (int i = 0; i < characters.size(); i++) {
            String currentText = characters.get(i);
            ChatColor current = fromColor(new Color((int) Math.round(red[i]), (int) Math.round(green[i]), (int) Math.round(blue[i])));
            builder.append(current).append(currentText.replace("§r", ""));
        }
        return builder.toString();
    }

    private static double[] linear(double from, double to, int max) {
        final double[] res = new double[max];
        for (int i = 0; i < max; i++) {
            res[i] = from + i * ((to - from) / (max - 1));
        }
        return res;
    }

    private static Color fromChatColor(ChatColor color) {
        try {
            return (Color) COLOR_FROM_CHAT_COLOR.invoke(color);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new RuntimeException(e);
        }
    }

    private static ChatColor fromColor(Color color) {
        try {
            return (ChatColor) CHAT_COLOR_FROM_COLOR.invoke(null, color);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new RuntimeException(e);
        }
    }

    public static String replaceString(String messageToReplace, final Map<String, String> definitions) {
        final String[] keys = definitions.keySet().toArray(new String[0]);
        final String[] values = definitions.values().toArray(new String[0]);

        return replaceEach(messageToReplace, keys, values);
    }

    /**
     * Replaces every key by the value at the same index, in one pass over the text. What a
     * value brings in is not looked at again - a warp description saying %owner-name% stays
     * that text instead of being filled in.
     */
    private static String replaceEach(String text, String[] keys, String[] values) {
        if (text == null || text.isEmpty() || keys.length == 0) {
            return text;
        }

        // Where each key is found next: -2 not looked for yet, -1 not in the rest of the text.
        final int[] next = new int[keys.length];
        Arrays.fill(next, -2);

        final StringBuilder result = new StringBuilder(text.length() + 32);
        int position = 0;
        while (position < text.length()) {
            int found = -1;
            for (int i = 0; i < keys.length; i++) {
                if (keys[i] == null || keys[i].isEmpty() || values[i] == null || next[i] == -1) {
                    continue;
                }

                if (next[i] < position) {
                    next[i] = text.indexOf(keys[i], position);
                }

                if (next[i] >= 0 && (found < 0 || next[i] < next[found])) {
                    found = i;
                }
            }

            if (found < 0) {
                break;
            }

            result.append(text, position, next[found]).append(values[found]);
            position = next[found] + keys[found].length();
        }

        return result.append(text, position, text.length()).toString();
    }

    public static String capitalize(String text) {
        return text == null || text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    public static String createRatingFormat(final Warp warp) {
        StringBuilder ratings = new StringBuilder();
        int reviewers = warp.getReviewers().size();
        double numberOfStars = (double) warp.getRating() / reviewers;

        for (int i = 0; i < 5; i++) {
            if (numberOfStars >= 1) {
                ratings.append("★");
            } else if (numberOfStars >= 0.6) {
                ratings.append("☆");
            } else {
                ratings.append("☆");
            }
            numberOfStars--;
        }

        return ratings.toString();
    }

    public static List<String> replaceList(List<String> lore, Map<String, String> definitions) {
        List<String> newLore = new ArrayList<>(lore.size());
        final String[] keys = definitions.keySet().toArray(new String[0]);
        final String[] values = definitions.values().toArray(new String[0]);

        for (String line : lore) {
            newLore.add(replaceString(line, keys, values));
        }
        return newLore;
    }

    public static String replaceString(String message, String[] keys, String[] values) {
        return replaceEach(message, keys, values);
    }

    public static List<String> splitByWords(String input, int wordsPerChunk, String prefix) {
        List<String> result = new ArrayList<>();
        if (input == null || input.isEmpty()) {
            return result;
        }

        String[] words = input.split("\\s+");
        StringBuilder chunk = new StringBuilder();

        int wordCount = 0;
        for (String word : words) {
            if (wordCount > 0) {
                chunk.append(" ");
            }
            chunk.append(word);
            wordCount++;

            if (wordCount == wordsPerChunk) {
                result.add(prefix + chunk);
                chunk.setLength(0);
                wordCount = 0;
            }
        }

        if (!chunk.isEmpty()) {
            result.add(prefix + chunk);
        }

        return result;
    }

    public static List<String> insertListIntoList(List<String> source, List<String> add) {
        List<String> newLore = new ArrayList<>();
        for (String line : source) {
            if (line.contains("%lore%")) {
                newLore.addAll(add);
            } else newLore.add(line);
        }

        return newLore;
    }

    /**
     * Resolves PlaceholderAPI placeholders. Has to be called from the main thread, as third
     * party expansions are not required to be thread-safe.
     */
    public static String applyPlaceholdersToString(Player player, String text) {
        if (player == null || text == null) {
            return text;
        }

        return HookRegister.mapIfEnabled(PlaceholderApiHook.class, hook -> hook.setPlaceholders(player, text), text);
    }

    public static List<String> applyPlaceholdersToList(Player player, List<String> list) {
        if (player == null || list == null) {
            return list;
        }

        return HookRegister.mapIfEnabled(PlaceholderApiHook.class, hook -> hook.setPlaceholders(player, list), list);
    }

    public static List<ClickAction> findAndReturnActions(@Nullable List<String> actions) {
        try {
            final List<ClickAction> actionList = new ArrayList<>();
            for (String line : actions) {
                int startIndex = line.indexOf("[") + 1;
                int endIndex = line.indexOf("]");
                String action = line.substring(startIndex, endIndex);
                String statement = line.replace("[" + action + "]", "").trim();

                try {
                    actionList.add(ClickAction.builder()
                            .setAction(ActionType.valueOf(action.toUpperCase(Locale.ENGLISH)))
                            .setStatement(statement)
                            .build());
                } catch (IllegalArgumentException ignored) {
                    PlayerWarpsPlugin.get().getLogger().log(Level.INFO, statement + " reward action isn't valid!");
                }
            }
            return actionList;
        } catch (NullPointerException | StringIndexOutOfBoundsException ex) {
            return Collections.emptyList();
        }
    }
}

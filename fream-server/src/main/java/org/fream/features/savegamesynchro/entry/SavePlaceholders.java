package org.fream.features.savegamesynchro.entry;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Placeholders of the execution plans as far as save entries and path variables are concerned, the names must
 * match the client, client/src-tauri/src/library/execution.rs, ExecutionContext::to_variable_map
 */
public final class SavePlaceholders {

    /**
     * Built in placeholders a save path or path variable may use
     * Known whenever saves sync, before start, after end or by hand, and same between runs
     */
    public static final Set<String> SAVE_PATH_BUILTINS = Set.of("GAME_DIR", "EXE_DIR", "PREFIX_PATH", "HOME", "USER_ID");

    /**
     * Other built-in names: not usable in save paths, they only exist at launch or change, never a path variable
     */
    private static final Set<String> OTHER_BUILTINS = Set.of(
            "GAME_EXE", "USER_NUMID", "USERNAME", "VIRTUAL_IP", "VIRTUAL_BROADCAST", "FREAM_BRIDGE", "LOBBY_NAME",
            "LOBBY_HOST_IP", "LAUNCH_OPTIONS", "USER_AVATAR");

    /**
     * Families of built-in names, {RUNTIME_PATH_0}, {LOBBY_LIST_IP_"\n"}, {USERNAME_1_10_}.
     */
    private static final List<String> BUILTIN_FAMILIES = List.of(
            "RUNTIME_PATH", "DOWNLOADED_ENTITY", "LOBBY_LIST_", "USERNAME_", "LOBBY_NAME_");

    private SavePlaceholders() {
    }

    /**
     * True if name is a built-in placeholder, or one of its families and cannot be a path variable
     */
    public static boolean isBuiltin(String name) {
        if (SAVE_PATH_BUILTINS.contains(name) || OTHER_BUILTINS.contains(name)) {
            return true;
        }
        return BUILTIN_FAMILIES.stream().anyMatch(name::startsWith);
    }

    /**
     * A placeholder found in a text
     *
     * @param name: String its name, without braces
     * @param textOption: boolean written with options, {@code {USERNAME_1_10_""_"_"}}, not as a plain {@code {NAME}}
     */
    public record Found(String name, boolean textOption) {
    }

    /**
     * All placeholders of text: {@code {NAME}} with NAME in upper case, digits and underscores allowed
     * {@code ${VAR}}, shell syntax and lower case braces are not placeholders, same rule as the client
     */
    public static List<Found> find(String text) {
        List<Found> found = new ArrayList<>();
        if (text == null) {
            return found;
        }
        for (int open = text.indexOf('{'); open >= 0; open = text.indexOf('{', open + 1)) {
            if (open > 0 && text.charAt(open - 1) == '$') {
                continue;
            }
            int end = open + 1;
            while (end < text.length() && isNameChar(text.charAt(end))) {
                end++;
            }
            if (end == open + 1 || !Character.isUpperCase(text.charAt(open + 1)) || end >= text.length()) {
                continue;
            }
            char next = text.charAt(end);
            if (next == '}') {
                found.add(new Found(text.substring(open + 1, end), false));
            } else if (next == '"' && text.charAt(end - 1) == '_') {
                found.add(new Found(text.substring(open + 1, end - 1), true));
            }
        }
        return found;
    }

    /**
     * Helper Method: Character allowed in a placeholder name
     * @param c: char to check
     * @return true for A-Z, 0-9 and underscore
     */
    private static boolean isNameChar(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }
}

package org.fream.features.savegamesynchro.entry;

import org.fream.features.savegamesynchro.entry.SaveConfigException.Code;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Checks save entries and path variables when a game or execution plan is saved
 * Client resolves everything, here only made sure it will be able to
 * No unknown placeholders, no cycles, no placeholders that only exist at launch
 */
public final class SaveConfigValidator {

    /**
     * Entry names and share keys: lower case, digits, '-' and '_', they end up in archive identities
     */
    private static final Pattern KEY = Pattern.compile("[a-z0-9][a-z0-9_-]{0,39}");
    /**
     * Path variables: like built-in placeholders
     */
    private static final Pattern VARIABLE = Pattern.compile("[A-Z][A-Z0-9_]{0,39}");

    private SaveConfigValidator() {
    }

    /**
     * Checks the path variables of a plan: valid names that are not built-in, values that only use save path
     * placeholders or other path variables, no cycles
     */
    public static void validatePathVariables(Map<String, String> variables) {
        if (variables == null) {
            return;
        }
        for (Map.Entry<String, String> variable : variables.entrySet()) {
            String name = variable.getKey();
            if (name == null || !VARIABLE.matcher(name).matches()) {
                throw new SaveConfigException(Code.VARIABLE_NAME_INVALID, name, null);
            }
            if (SavePlaceholders.isBuiltin(name)) {
                throw new SaveConfigException(Code.VARIABLE_RESERVED, name, null);
            }
            if (variable.getValue() == null || variable.getValue().isBlank()) {
                throw new SaveConfigException(Code.VARIABLE_EMPTY, name, null);
            }
            checkPlaceholders(name, variable.getValue(), variables.keySet());
        }
        Map<String, List<String>> references = new HashMap<>();
        for (Map.Entry<String, String> variable : variables.entrySet()) {
            List<String> refs = new ArrayList<>();
            for (SavePlaceholders.Found found : SavePlaceholders.find(variable.getValue())) {
                if (variables.containsKey(found.name())) {
                    refs.add(found.name());
                }
            }
            references.put(variable.getKey(), refs);
        }
        Set<String> done = new HashSet<>();
        for (String name : variables.keySet().stream().sorted().toList()) {
            findCycle(name, references, new LinkedHashSet<>(), done);
        }
    }

    /**
     * Helper Method: Depth search for a cycle in the path variables
     * @param name: String variable to visit
     * @param references: Map variable to the variables it uses
     * @param path: LinkedHashSet current way, for the error
     * @param done: Set of variables without cycle
     * @throws SaveConfigException on a cycle
     */
    private static void findCycle(String name, Map<String, List<String>> references, LinkedHashSet<String> path,
                                  Set<String> done) {
        if (done.contains(name)) {
            return;
        }
        if (!path.add(name)) {
            List<String> chain = new ArrayList<>(path);
            List<String> cycle = new ArrayList<>(chain.subList(chain.indexOf(name), chain.size()));
            cycle.add(name);
            throw new SaveConfigException(Code.VARIABLE_CYCLE, name, String.join(" -> ", cycle));
        }
        for (String ref : references.getOrDefault(name, List.of())) {
            findCycle(ref, references, path, done);
        }
        path.remove(name);
        done.add(name);
    }

    /**
     * Checks a list of save entries
     *
     * @param entries: List<SaveEntry> the entries
     * @param knownVariables: Set<String> path variables that may be used besides the built-in save path placeholders
     * @param allowGlobal: boolean GLOBAL binding allowed, only in execution plans
     */
    public static void validateEntries(List<SaveEntry> entries, Set<String> knownVariables, boolean allowGlobal) {
        if (entries == null) {
            return;
        }
        Set<String> names = new HashSet<>();
        for (SaveEntry entry : entries) {
            String name = entry.name();
            if (name == null || !KEY.matcher(name).matches()) {
                throw new SaveConfigException(Code.ENTRY_NAME_INVALID, name, null);
            }
            if (!names.add(name)) {
                throw new SaveConfigException(Code.ENTRY_NAME_DUPLICATE, name, null);
            }
            String path = entry.path();
            if (path == null || path.isEmpty()) {
                throw new SaveConfigException(Code.PATH_EMPTY, name, null);
            }
            List<SavePlaceholders.Found> found = SavePlaceholders.find(path);
            if (found.isEmpty() || !path.startsWith("{" + found.getFirst().name() + "}")) {
                throw new SaveConfigException(Code.PATH_NOT_ANCHORED, name, path);
            }
            for (String segment : path.split("[/\\\\]")) {
                if (segment.equals("..")) {
                    throw new SaveConfigException(Code.PATH_PARENT_SEGMENT, name, path);
                }
            }
            checkPlaceholders(name, path, knownVariables);
            if (entry.binding() == SaveBinding.GLOBAL && !allowGlobal) {
                throw new SaveConfigException(Code.GLOBAL_NOT_ALLOWED, name, null);
            }
            if (entry.binding() == SaveBinding.GLOBAL && entry.shareKey() == null) {
                throw new SaveConfigException(Code.SHARE_KEY_REQUIRED, name, null);
            }
            if (entry.shareKey() != null && !KEY.matcher(entry.shareKey()).matches()) {
                throw new SaveConfigException(Code.SHARE_KEY_INVALID, name, entry.shareKey());
            }
        }
    }

    /**
     * Helper Method: Every placeholder of a text is known and allowed in save paths
     * @param subject: String entry or variable for the error
     * @param text: String path or value
     * @param knownVariables: Set of allowed names
     * @throws SaveConfigException unknown or not allowed placeholder
     */
    private static void checkPlaceholders(String subject, String text, Set<String> knownVariables) {
        for (SavePlaceholders.Found found : SavePlaceholders.find(text)) {
            String placeholder = "{" + found.name() + "}";
            if (found.textOption()) {
                throw new SaveConfigException(Code.TEXT_OPTION_NOT_ALLOWED, subject, placeholder);
            }
            if (SavePlaceholders.SAVE_PATH_BUILTINS.contains(found.name())
                    || (knownVariables != null && knownVariables.contains(found.name()))) {
                continue;
            }
            if (SavePlaceholders.isBuiltin(found.name())) {
                throw new SaveConfigException(Code.PLACEHOLDER_NOT_ALLOWED, subject, placeholder);
            }
            throw new SaveConfigException(Code.UNKNOWN_PLACEHOLDER, subject, placeholder);
        }
    }
}

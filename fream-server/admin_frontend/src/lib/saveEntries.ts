/**
 * Save entries of games and execution plans, backend `SaveEntry`, and the path placeholders they may use
 * The client resolves everything, the backend checks names, placeholders and cycles when saving
 */

export type SaveBinding = 'GAME' | 'GROUP' | 'GLOBAL';
export type SaveEntryKind = 'DIRECTORY' | 'FILE';
export type SaveEntriesMode = 'MERGE' | 'REPLACE';

/**
 * Save entry as the backend stores it
 */
export type SaveEntry = {
    name: string;
    path: string;
    kind: SaveEntryKind;
    binding: SaveBinding;
    shareKey: string | null;
    perDevice: boolean;
};

/**
 * New entry with defaults
 * @return SaveEntry entry
 */
export function emptySaveEntry(): SaveEntry {
    return { name: '', path: '{GAME_DIR}/', kind: 'DIRECTORY', binding: 'GAME', shareKey: null, perDevice: false };
}

/**
 * Fills the defaults of an entry as the backend sends / expects it
 * @param e: Partial<SaveEntry>
 * @return SaveEntry
 */
export function normalizeSaveEntry(e: Partial<SaveEntry>): SaveEntry {
    return {
        name: e.name ?? '',
        path: e.path ?? '',
        kind: e.kind ?? 'DIRECTORY',
        binding: e.binding ?? 'GAME',
        shareKey: e.shareKey && e.shareKey.trim() ? e.shareKey.trim() : null,
        perDevice: !!e.perDevice
    };
}

/**
 * Built-in placeholders usable in save paths and path variables, with an example value for the preview
 */
export const SAVE_PATH_BUILTINS: { name: string; description: string; example: string }[] = [
    { name: 'GAME_DIR', description: 'Installation folder of the game', example: '/home/player/Fream/games/<game>' },
    { name: 'EXE_DIR', description: 'Folder of the game executable', example: '/home/player/Fream/games/<game>/bin' },
    { name: 'PREFIX_PATH', description: 'Prefix folder of game + executor (only with "prefix per game")', example: '/home/player/Fream/prefixes/<game>_<executor>' },
    { name: 'HOME', description: "The player's home folder", example: '/home/player' },
    { name: 'USER_ID', description: 'Fream user ID', example: '<user-id>' }
];

/**
 * Entry names and share keys, they end up in archive identities
 */
export const KEY_PATTERN = /^[a-z0-9][a-z0-9_-]{0,39}$/;
/**
 * Path variable names
 */
export const VARIABLE_PATTERN = /^[A-Z][A-Z0-9_]{0,39}$/;

/**
 * Example of a path on a player's machine with built in example values and the path variables
 * Variables resolved among themselves, unknown placeholders stay as they are
 * @param path: string
 * @param variables: Record<string, string>
 * @return string
 */
export function previewPath(path: string, variables: Record<string, string>): string {
    const values: Record<string, string> = {};
    for (const b of SAVE_PATH_BUILTINS) values[b.name] = b.example;
    /**
     * Replaces placeholders, variables up to depth 10
     * @param text: string path
     * @param depth: number nesting so far
     * @return string resolved path
     */
    const resolve = (text: string, depth: number): string =>
        text.replace(/\{([A-Z][A-Z0-9_]*)\}/g, (whole, name: string) => {
            if (name in values) return values[name];
            if (name in variables && depth < 10) return resolve(variables[name], depth + 1);
            return whole;
        });
    return resolve(path, 0);
}

const CODE_TEXT: Record<string, string> = {
    ENTRY_NAME_INVALID: 'Invalid entry name (lower case letters, digits, "-" and "_", max. 40)',
    ENTRY_NAME_DUPLICATE: 'Two entries have the same name',
    PATH_EMPTY: 'The path is empty',
    PATH_NOT_ANCHORED: 'The path must start with a placeholder, e.g. {GAME_DIR}/saves',
    PATH_PARENT_SEGMENT: 'The path must not contain ".."',
    UNKNOWN_PLACEHOLDER: 'Unknown placeholder',
    PLACEHOLDER_NOT_ALLOWED: 'Placeholder not usable in save paths (only exists at launch or changes)',
    TEXT_OPTION_NOT_ALLOWED: 'Text options are not usable in save paths',
    SHARE_KEY_REQUIRED: 'GLOBAL needs a share key',
    SHARE_KEY_INVALID: 'Invalid share key (lower case letters, digits, "-" and "_")',
    GLOBAL_NOT_ALLOWED: 'GLOBAL is only possible in execution plans, not at a game',
    VARIABLE_NAME_INVALID: 'Invalid path variable name (upper case letters, digits and "_")',
    VARIABLE_RESERVED: 'Built-in placeholder names cannot be redefined',
    VARIABLE_EMPTY: 'The path variable has no value',
    VARIABLE_CYCLE: 'Path variables refer to each other in a cycle'
};

/**
 * Readable text of a refused save, the backend `SAVE_CONFIG_INVALID` body inside the API error message
 * Null for other errors
 * @param message: string
 * @return string | null
 */
export function saveConfigErrorText(message: string): string | null {
    const start = message.indexOf('{');
    if (start < 0) return null;
    try {
        const body = JSON.parse(message.slice(start));
        if (body?.error !== 'SAVE_CONFIG_INVALID') return null;
        const text = CODE_TEXT[body.code] ?? body.code;
        const subject = body.subject ? ` "${body.subject}"` : '';
        const detail = body.detail ? `: ${body.detail}` : '';
        return `${text}${subject}${detail}`;
    } catch {
        return null;
    }
}

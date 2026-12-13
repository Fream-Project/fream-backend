import {apiFetch} from './api';
import type {SaveEntriesMode, SaveEntry} from '$lib/saveEntries';

/**
 * Represents the different phases during which execution steps can occur
 */
export type StepPhase =
    | 'ON_RUNTIME_INSTALL'
    | 'ON_GAME_INSTALL'
    | 'ON_GAME_START'
    | 'ON_MULTIPLAYER_LOBBY_CHANGE'
    | 'ON_GAME_CLOSE'
    | 'ON_GAME_UNINSTALL'
    | 'ON_RUNTIME_UNINSTALL';

/**
 * Represents the different types of execution steps that can be performed
 */
export type StepType =
    | 'CREATE_DIRECTORY'
    | 'DELETE_DIRECTORY'
    | 'EXECUTE_COMMAND'
    | 'INSTALL_REDISTRIBUTABLE'
    | 'UNPACK_ARCHIVE'
    | 'CREATE_TEXT_FILE';

/**
 * Represents a single execution step in an execution plan
 */
/**
 * When a step runs, depending on the player's connected Fream lobby
 */
export type RunOn = 'ALWAYS' | 'IN_LOBBY' | 'NO_LOBBY' | 'LOBBY_HOST' | 'LOBBY_GUEST';

/**
 * Step of an execution plan as the backend sends it
 */
export type ExecutionStepForm = {
    phase: StepPhase;
    type: StepType;
    commandOrPath: string;
    workingDirectory?: string | null;
    content?: string | null;
    /**
     * Missing = ALWAYS
     */
    runOn?: RunOn;
    /**
     * EXECUTE_COMMAND in ON_GAME_START: started next to the game, e.g. a room server, ended with it
     */
    background?: boolean;
};

/**
 * Represents an execution plan for a GameExecutor
 */
export type ExecutionPlanForm = {
    environmentVariables: Record<string, string>;
    steps: ExecutionStepForm[];
    /**
     * The client keeps a prefix folder per game, {PREFIX_PATH}, e.g. a Wine prefix, missing = true
     */
    usesPrefix?: boolean;
    /**
     * Placeholders the plan defines, name -> value with placeholders, for save paths and steps
     */
    pathVariables?: Record<string, string>;
    saveEntries?: SaveEntry[];
    /**
     * MERGE: with the game's entries, same name replaces, REPLACE: only the plan's, missing = MERGE
     */
    saveEntriesMode?: SaveEntriesMode;
};

/**
 * Represents an executor with its associated properties, linked runtimes, and execution plan
 */
export type Executor = {
    id: string;
    name: string;
    operatorName: string;
    operatorType: 'NativeOperator' | 'CompatibilityRuntimeOperator' | string;
    /**
     * System of the client the executor runs on, LINUX, WINDOWS, MAC_OS, CUSTOM
     */
    hostOs?: string;
    /**
     * Game platforms the executor suits, a hint
     */
    platformIds?: string[];
    tag?: string;
    runtimeIds?: string[];
    runtimeNames?: string[];
    executionPlan?: ExecutionPlanForm | null;
    gameUUIDs?: string[];
};

/**
 * Represents the payload required to add or update an executor
 */
export type ExecutorPayload = {
    name: string;
    operatorType: 'NativeOperator' | 'CompatibilityRuntimeOperator';
    hostOs: string;
    platformIds: string[];
    runtimeIds?: string[];
    runtimeNames?: string[];
    tag?: string;
    executionPlan?: ExecutionPlanForm | null;
};

/**
 * Represents an installed runtime with its associated properties
 */
export type InstalledRuntime = {
    id: string;
    name: string;
    versionTag: string;
    category: string;
    archiveFilename?: string;
    sizeBytes?: number;
};

/**
 * Creates an executor manager to handle the state and operations related to executors and their execution plans
 */
export function createExecutorManager() {
    let executors = $state<Record<string, Executor>>({});
    let installedRuntimes = $state<InstalledRuntime[]>([]);
    let isLoading = $state(true);
    let errorMessage = $state<string | null>(null);

    /**
     * Loads all executors
     */
    async function fetchExecutors() {
        isLoading = true;
        errorMessage = null;
        try {
            const data = await apiFetch<Record<string, Executor>>('/gm/executor');
            executors = data || {};
        } catch (e: any) {
            console.error(e);
            errorMessage = e.message || 'Error while loading the executors.';
        } finally {
            isLoading = false;
        }
    }

    /**
     * Loads one executor
     * @param id: string executor id
     * @return Promise<Executor | null> executor, null if missing
     */
    async function getExecutorById(id: string): Promise<Executor | null> {
        try {
            return await apiFetch<Executor>(`/gm/executor/${id}`);
        } catch (e: any) {
            console.error(`Failed to fetch executor ${id}:`, e);
            return null;
        }
    }

    /**
     * Loads the installed runtimes
     */
    async function fetchInstalledRuntimes() {
        try {
            const data = await apiFetch<InstalledRuntime[]>('/gm/runtimes/installed');
            installedRuntimes = data || [];
        } catch (e: any) {
            console.error('Failed to load installed runtimes:', e);
        }
    }

    /**
     * Deletes an executor
     * @param uuid: string executor id
     * @return Promise<{ success: boolean, error?: string }> result
     */
    async function deleteExecutor(uuid: string): Promise<{ success: boolean; error?: string }> {
        try {
            const params = new URLSearchParams({ executerUUID: uuid });
            await apiFetch(`/gm/executor/remove?${params.toString()}`, { method: 'POST' });
            await fetchExecutors();
            return { success: true };
        } catch (e: any) {
            console.error(e);
            return {
                success: false,
                error: e.message || 'Connection error while deleting the executor.'
            };
        }
    }

    /**
     * Creates an executor
     * @param payload: ExecutorPayload form data
     * @return Promise<object> result with the executor
     */
    async function addExecutor(payload: ExecutorPayload): Promise<{ success: boolean; data?: Executor; error?: string }> {
        try {
            const created = await apiFetch<Executor>('/gm/executor/add', {
                method: 'POST',
                body: JSON.stringify(payload)
            });
            await fetchExecutors();
            return { success: true, data: created };
        } catch (e: any) {
            console.error(e);
            return {
                success: false,
                error: e.message || 'Failed to add the game executor.'
            };
        }
    }

    /**
     * Saves an executor
     * @param id: string executor id
     * @param payload: ExecutorPayload form data
     * @return Promise<object> result with the executor
     */
    async function updateExecutor(id: string, payload: ExecutorPayload): Promise<{ success: boolean; data?: Executor; error?: string }> {
        try {
            const updated = await apiFetch<Executor>(`/gm/executor/${id}`, {
                method: 'PUT',
                body: JSON.stringify(payload)
            });
            await fetchExecutors();
            return { success: true, data: updated };
        } catch (e: any) {
            console.error(e);
            return {
                success: false,
                error: e.message || 'Failed to update the game executor.'
            };
        }
    }

    /**
     * Saves only the plan of an executor
     * @param id: string executor id
     * @param plan: ExecutionPlanForm new plan
     * @return Promise<{ success: boolean, error?: string }> result
     */
    async function updateExecutionPlan(id: string, plan: ExecutionPlanForm): Promise<{ success: boolean; error?: string }> {
        try {
            await apiFetch(`/gm/executor/${id}/execution-plan`, {
                method: 'PUT',
                body: JSON.stringify(plan)
            });
            await fetchExecutors();
            return { success: true };
        } catch (e: any) {
            console.error(e);
            return {
                success: false,
                error: e.message || 'Failed to update execution plan.'
            };
        }
    }

    return {
        get executors() { return executors; },
        get installedRuntimes() { return installedRuntimes; },
        get isLoading() { return isLoading; },
        get errorMessage() { return errorMessage; },

        fetchExecutors,
        getExecutorById,
        fetchInstalledRuntimes,
        deleteExecutor,
        addExecutor,
        updateExecutor,
        updateExecutionPlan
    };
}
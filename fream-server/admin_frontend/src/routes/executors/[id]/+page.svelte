<script lang="ts">
    /**
     * One executor with its runtimes and execution plan
     */
    import PlatformChooser from '$lib/PlatformChooser.svelte';
    import { ensurePlatforms } from '$lib/platforms.svelte';
    import {onMount} from 'svelte';
    import {page} from '$app/state';
    import {
        createExecutorManager,
        type ExecutionPlanForm,
        type ExecutionStepForm,
        type Executor,
        type StepPhase
    } from '$lib/executors.svelte';
    import SaveEntriesEditor from '$lib/SaveEntriesEditor.svelte';
    import PathVariablesEditor from '$lib/PathVariablesEditor.svelte';
    import {normalizeSaveEntry, saveConfigErrorText, type SaveEntriesMode, type SaveEntry} from '$lib/saveEntries';

    const em = createExecutorManager();
    const executorId = page.params.id ?? '';

    let executor = $state<Executor | null>(null);
    let isLoading = $state(true);
    let isSaving = $state(false);
    let saveMessage = $state<string | null>(null);

    // Executor Metadata & Linked Runtimes
    let formName = $state('');
    let formOperatorType = $state<'NativeOperator' | 'CompatibilityRuntimeOperator'>('NativeOperator');
    let formOs = $state('LINUX');
    let formPlatforms = $state<string[]>([]);
    let formTag = $state('');
    let selectedRuntimeIds = $state<string[]>([]);
    let runtimePickerId = $state('');

    // Execution Plan State
    let envVars = $state<{ key: string; value: string }[]>([]);
    // The client keeps a prefix folder per game, {PREFIX_PATH}, off for emulators etc. that need none
    let usesPrefix = $state(true);
    // Save entries of the plan and the placeholders it defines for them, and for the steps
    let pathVariables = $state<{ key: string; value: string }[]>([]);
    let saveEntries = $state<SaveEntry[]>([]);
    let saveEntriesMode = $state<SaveEntriesMode>('MERGE');
    const pathVariableMap = $derived(
        Object.fromEntries(pathVariables.filter((v) => v.key.trim()).map((v) => [v.key.trim(), v.value]))
    );

    // Categorized Steps by Phase
    let runtimeInstallSteps = $state<ExecutionStepForm[]>([]);
    let gameInstallSteps = $state<ExecutionStepForm[]>([]);
    let gameStartSteps = $state<ExecutionStepForm[]>([]);
    let multiplayerLobbySteps = $state<ExecutionStepForm[]>([]);
    let gameCloseSteps = $state<ExecutionStepForm[]>([]);
    let gameUninstallSteps = $state<ExecutionStepForm[]>([]);
    let runtimeUninstallSteps = $state<ExecutionStepForm[]>([]);

    let selectedPresetExecutorId = $state('');

    // Track which phases are currently expanded, open
    let expandedPhases = $state<Record<string, boolean>>({});

    const phases: { key: StepPhase; title: string; description: string; badge?: string }[] = [
        {
            key: 'ON_RUNTIME_INSTALL',
            title: 'On Runtime Installation',
            description: 'Executed once when the client finishes downloading the linked runtime package(s)'
        },
        {
            key: 'ON_GAME_INSTALL',
            title: 'On Game Install',
            description: 'Executed when a game is installed or initialized (e.g. create prefix directory, install redistributables)'
        },
        {
            key: 'ON_GAME_START',
            title: 'On Game Start',
            description: 'Executed before every game start (e.g. create Username .txt file). The last "Execute Command" step that applies (Runs) and is not in the background is executed as the main game launch process!',
            badge: 'Launch Phase'
        },
        {
            key: 'ON_MULTIPLAYER_LOBBY_CHANGE',
            title: 'On Multiplayer Lobby Change',
            description: 'Executed when peers join or leave the Virtual LAN'
        },
        {
            key: 'ON_GAME_CLOSE',
            title: 'On Game Close',
            description: 'Executed every time the game process exits (e.g. cleanup temporary files or kill background processes)'
        },
        {
            key: 'ON_GAME_UNINSTALL',
            title: 'On Game Uninstallation',
            description: 'Executed when a game using this executor is uninstalled from the client'
        },
        {
            key: 'ON_RUNTIME_UNINSTALL',
            title: 'On Runtime Deletion',
            description: 'Executed when the runtime package itself is removed from the local client machine'
        }
    ];

    /**
     * {RUNTIME_PATH_n} per chosen runtime
     * @return string[] placeholders
     */
    function getRuntimePathPlaceholders(): string[] {
        if (formOperatorType !== 'CompatibilityRuntimeOperator') return [];
        return selectedRuntimeIds.map((_, idx) => `{RUNTIME_PATH_${idx}}`);
    }

    /**
     * {DOWNLOADED_ENTITY_n} per chosen runtime
     * @return string[] placeholders
     */
    function getDownloadedEntityPlaceholders(): string[] {
        if (formOperatorType !== 'CompatibilityRuntimeOperator') return [];
        return selectedRuntimeIds.map((_, idx) => `{DOWNLOADED_ENTITY_${idx}}`);
    }

    /**
     * Without a prefix, {PREFIX_PATH} does not exist, the plan's path variables are usable everywhere
     * @param placeholders: string[]
     * @return string[]
     */
    function withPrefixSetting(placeholders: string[]): string[] {
        const available = usesPrefix ? placeholders : placeholders.filter(p => p !== '{PREFIX_PATH}');
        return [...available, ...Object.keys(pathVariableMap).map(name => `{${name}}`)];
    }

    /**
     * Placeholders usable in env vars
     * @return string[] placeholders
     */
    function getEnvPlaceholders(): string[] {
        return withPrefixSetting([
            '{GAME_EXE}',
            '{EXE_DIR}',
            '{GAME_DIR}',
            '{PREFIX_PATH}',
            '{LAUNCH_OPTIONS}',
            '{USERNAME}',
            '{USERNAME_<min>_<max>_"<forbidden>"_"<fill>"}',
            '{USER_ID}',
            '{USER_NUMID}',
            '{VIRTUAL_IP}',
            '{VIRTUAL_BROADCAST}',
            '{LOBBY_NAME}',
            '{LOBBY_HOST_IP}',
            '{FREAM_BRIDGE}',
            ...getRuntimePathPlaceholders()
        ]);
    }

    /**
     * Placeholders usable in a phase, prefix setting applied
     * @param phase: StepPhase phase
     * @return string[] placeholders
     */
    function getPhasePlaceholders(phase: StepPhase): string[] {
        return withPrefixSetting(getAllPhasePlaceholders(phase));
    }

    /**
     * All placeholders of a phase
     * @param phase: StepPhase phase
     * @return string[] placeholders
     */
    function getAllPhasePlaceholders(phase: StepPhase): string[] {
        const rtPaths = getRuntimePathPlaceholders();
        switch (phase) {
            case 'ON_RUNTIME_INSTALL':
                return [...rtPaths, ...getDownloadedEntityPlaceholders()];
            case 'ON_RUNTIME_UNINSTALL':
                return [...rtPaths];
            case 'ON_GAME_INSTALL':
            case 'ON_GAME_UNINSTALL':
                return [
                    '{GAME_EXE}',
                    '{EXE_DIR}',
                    '{GAME_DIR}',
                    '{PREFIX_PATH}',
                    '{LAUNCH_OPTIONS}',
                    '{USER_ID}',
                    '{USER_NUMID}',
                    ...rtPaths
                ];
            case 'ON_MULTIPLAYER_LOBBY_CHANGE':
                return [
                    '{GAME_EXE}',
                    '{EXE_DIR}',
                    '{GAME_DIR}',
                    '{PREFIX_PATH}',
                    '{USERNAME}',
                    '{USER_ID}',
                    '{USER_NUMID}',
                    '{VIRTUAL_IP}',
                    '{VIRTUAL_BROADCAST}',
                    '{LOBBY_NAME}',
                    '{LOBBY_HOST_IP}',
                    '{LOBBY_LIST_<IP|UUID|NUMID|NAME>_"\\n"}',
                    '{LOBBY_LIST_<F1>_<F2>_"="_"\\n"}',
                    ...rtPaths
                ];
            case 'ON_GAME_START':
            case 'ON_GAME_CLOSE':
                return [
                    '{GAME_EXE}',
                    '{EXE_DIR}',
                    '{GAME_DIR}',
                    '{PREFIX_PATH}',
                    '{LAUNCH_OPTIONS}',
                    '{USERNAME}',
                    '{USER_ID}',
                    '{USER_NUMID}',
                    '{USER_AVATAR}',
                    '{VIRTUAL_IP}',
                    '{VIRTUAL_BROADCAST}',
                    '{LOBBY_NAME}',
                    '{LOBBY_HOST_IP}',
                    '{USERNAME_<min>_<max>_"<forbidden>"_"<fill>"}',
                    '{FREAM_BRIDGE}',
                    '{LOBBY_LIST_<IP|UUID|NUMID|NAME>_"\\n"}',
                    '{LOBBY_LIST_<F1>_<F2>_"="_"\\n"}',
                    ...rtPaths
                ];
        }
    }

    onMount(async () => {
        ensurePlatforms();
        await Promise.all([em.fetchExecutors(), em.fetchInstalledRuntimes()]);
        if (!executorId) return;

        const data = await em.getExecutorById(executorId);
        if (data) {
            executor = data;
            formName = data.name ?? '';
            formOperatorType = data.operatorType === 'CompatibilityRuntimeOperator'
                ? 'CompatibilityRuntimeOperator'
                : 'NativeOperator';
            formOs = data.hostOs || 'LINUX';
            formPlatforms = data.platformIds ? [...data.platformIds] : [];
            formTag = data.tag ?? '';
            selectedRuntimeIds = data.runtimeIds ? [...data.runtimeIds] : [];

            if (data.executionPlan) {
                populatePlanForm(data.executionPlan);
            }
        }
        isLoading = false;
    });

    /**
     * Fills the form from a plan
     * @param plan: ExecutionPlanForm plan
     */
    function populatePlanForm(plan: ExecutionPlanForm) {
        usesPrefix = plan.usesPrefix ?? true;
        pathVariables = plan.pathVariables
            ? Object.entries(plan.pathVariables).map(([key, value]) => ({ key, value }))
            : [];
        saveEntries = (plan.saveEntries ?? []).map(normalizeSaveEntry);
        saveEntriesMode = plan.saveEntriesMode ?? 'MERGE';
        envVars = plan.environmentVariables
            ? Object.entries(plan.environmentVariables).map(([key, value]) => ({ key, value }))
            : [];

        const allSteps = (plan.steps ? [...plan.steps] : []).map(s => ({
            ...s,
            workingDirectory: s.workingDirectory ?? null,
            content: s.content ?? null,
            runOn: s.runOn ?? 'ALWAYS',
            background: s.background ?? false
        }));

        runtimeInstallSteps = allSteps.filter(s => s.phase === 'ON_RUNTIME_INSTALL');
        gameInstallSteps = allSteps.filter(s => s.phase === 'ON_GAME_INSTALL');
        gameStartSteps = allSteps.filter(s => s.phase === 'ON_GAME_START');
        multiplayerLobbySteps = allSteps.filter(s => s.phase === 'ON_MULTIPLAYER_LOBBY_CHANGE');
        gameCloseSteps = allSteps.filter(s => s.phase === 'ON_GAME_CLOSE');
        gameUninstallSteps = allSteps.filter(s => s.phase === 'ON_GAME_UNINSTALL');
        runtimeUninstallSteps = allSteps.filter(s => s.phase === 'ON_RUNTIME_UNINSTALL');

        expandedPhases = {
            'ON_RUNTIME_INSTALL': runtimeInstallSteps.length > 0,
            'ON_GAME_INSTALL': gameInstallSteps.length > 0,
            'ON_GAME_START': gameStartSteps.length > 0,
            'ON_MULTIPLAYER_LOBBY_CHANGE': multiplayerLobbySteps.length > 0,
            'ON_GAME_CLOSE': gameCloseSteps.length > 0,
            'ON_GAME_UNINSTALL': gameUninstallSteps.length > 0,
            'ON_RUNTIME_UNINSTALL': runtimeUninstallSteps.length > 0
        };
    }

    /**
     * Steps of a phase
     * @param phase: StepPhase phase
     * @return ExecutionStepForm[] steps
     */
    function getStepsForPhase(phase: StepPhase): ExecutionStepForm[] {
        switch (phase) {
            case 'ON_RUNTIME_INSTALL': return runtimeInstallSteps;
            case 'ON_GAME_INSTALL': return gameInstallSteps;
            case 'ON_GAME_START': return gameStartSteps;
            case 'ON_MULTIPLAYER_LOBBY_CHANGE': return multiplayerLobbySteps;
            case 'ON_GAME_CLOSE': return gameCloseSteps;
            case 'ON_GAME_UNINSTALL': return gameUninstallSteps;
            case 'ON_RUNTIME_UNINSTALL': return runtimeUninstallSteps;
        }
    }

    /**
     * Opens or closes a phase
     * @param phase: string phase
     */
    function togglePhase(phase: string) {
        expandedPhases[phase] = !expandedPhases[phase];
    }

    /**
     * Plan from the form
     * @return ExecutionPlanForm plan
     */
    function constructPlanForm(): ExecutionPlanForm {
        const envMap: Record<string, string> = {};
        for (const item of envVars) {
            if (item.key.trim()) {
                envMap[item.key.trim()] = item.value;
            }
        }

        const normalize = (steps: ExecutionStepForm[], phase: StepPhase): ExecutionStepForm[] =>
            steps.map(step => ({
                phase,
                type: step.type,
                commandOrPath: step.commandOrPath,
                workingDirectory: step.workingDirectory || null,
                content: step.type === 'CREATE_TEXT_FILE' ? (step.content ?? '') : null,
                runOn: step.runOn ?? 'ALWAYS',
                // Only meaningful for a command before the game starts
                background: phase === 'ON_GAME_START' && step.type === 'EXECUTE_COMMAND' && !!step.background
            }));

        const combinedSteps: ExecutionStepForm[] = [
            ...normalize(runtimeInstallSteps, 'ON_RUNTIME_INSTALL'),
            ...normalize(gameInstallSteps, 'ON_GAME_INSTALL'),
            ...normalize(gameStartSteps, 'ON_GAME_START'),
            ...normalize(multiplayerLobbySteps, 'ON_MULTIPLAYER_LOBBY_CHANGE'),
            ...normalize(gameCloseSteps, 'ON_GAME_CLOSE'),
            ...normalize(gameUninstallSteps, 'ON_GAME_UNINSTALL'),
            ...normalize(runtimeUninstallSteps, 'ON_RUNTIME_UNINSTALL')
        ];

        return {
            environmentVariables: envMap,
            steps: combinedSteps,
            usesPrefix,
            pathVariables: pathVariableMap,
            saveEntries: saveEntries.map(normalizeSaveEntry),
            saveEntriesMode
        };
    }

    /**
     * Saves executor and plan
     */
    async function handleSave() {
        if (!executorId) return;
        if (formOperatorType === 'CompatibilityRuntimeOperator' && selectedRuntimeIds.length === 0) {
            alert('Please link at least one runtime for a Compatibility Executor.');
            return;
        }

        isSaving = true;
        saveMessage = null;

        const plan = constructPlanForm();
        const runtimeNames = selectedRuntimeIds.map(id => {
            const rt = em.installedRuntimes.find(r => r.id === id);
            return rt ? `${rt.name} ${rt.versionTag}` : id;
        });

        const res = await em.updateExecutor(executorId, {
            name: formName,
            operatorType: formOperatorType,
            hostOs: formOs,
            platformIds: formPlatforms,
            tag: formTag,
            runtimeIds: formOperatorType === 'CompatibilityRuntimeOperator' ? selectedRuntimeIds : [],
            runtimeNames: formOperatorType === 'CompatibilityRuntimeOperator' ? runtimeNames : [],
            executionPlan: plan
        });

        if (res.success) {
            if (res.data) executor = res.data;
            saveMessage = 'Executor & Execution Plan saved successfully!';
            setTimeout(() => { saveMessage = null; }, 3000);
        } else {
            alert(`Error saving executor: ${saveConfigErrorText(res.error ?? '') ?? res.error}`);
        }
        isSaving = false;
    }

    /**
     * Adds the chosen runtime to the list
     */
    function addSelectedRuntime() {
        if (!runtimePickerId) return;
        if (!selectedRuntimeIds.includes(runtimePickerId)) {
            selectedRuntimeIds.push(runtimePickerId);
        }
        runtimePickerId = '';
    }

    /**
     * Removes a runtime from the list
     * @param index: number position
     */
    function removeSelectedRuntime(index: number) {
        selectedRuntimeIds.splice(index, 1);
    }

    /**
     * Moves a runtime one step
     * @param index: number position
     * @param direction: -1 | 1 up -1, down 1
     */
    function moveRuntime(index: number, direction: -1 | 1) {
        const target = index + direction;
        if (target < 0 || target >= selectedRuntimeIds.length) return;
        const temp = selectedRuntimeIds[index];
        selectedRuntimeIds[index] = selectedRuntimeIds[target];
        selectedRuntimeIds[target] = temp;
    }

    /**
     * Name and version of a runtime
     * @param id: string runtime id
     * @return string label
     */
    function getRuntimeLabel(id: string): string {
        const rt = em.installedRuntimes.find(r => r.id === id);
        return rt ? `[${rt.category}] ${rt.name} ${rt.versionTag}` : id;
    }

    /**
     * Adds an empty env var
     */
    function addEnvVar() {
        envVars.push({ key: '', value: '' });
    }

    /**
     * Removes an env var
     * @param index: number row
     */
    function removeEnvVar(index: number) {
        envVars.splice(index, 1);
    }

    /**
     * Adds an empty step
     * @param phase: StepPhase phase
     */
    function addStep(phase: StepPhase) {
        const newStep: ExecutionStepForm = {
            phase,
            type: phase === 'ON_GAME_START' ? 'EXECUTE_COMMAND' : (phase === 'ON_RUNTIME_INSTALL' ? 'UNPACK_ARCHIVE' : 'CREATE_DIRECTORY'),
            commandOrPath: phase === 'ON_RUNTIME_INSTALL' ? '{DOWNLOADED_ENTITY_0}' : '',
            workingDirectory: phase === 'ON_GAME_START' ? '{EXE_DIR}' : null,
            content: null,
            runOn: 'ALWAYS',
            background: false
        };
        getStepsForPhase(phase).push(newStep);
        expandedPhases[phase] = true;
    }

    /**
     * Removes a step
     * @param phase: StepPhase phase
     * @param index: number position
     */
    function removeStep(phase: StepPhase, index: number) {
        getStepsForPhase(phase).splice(index, 1);
    }

    /**
     * Moves a step one place
     * @param phase: StepPhase phase
     * @param index: number position
     * @param direction: -1 | 1 up -1, down 1
     */
    function moveStep(phase: StepPhase, index: number, direction: -1 | 1) {
        const list = getStepsForPhase(phase);
        const target = index + direction;
        if (target < 0 || target >= list.length) return;
        const temp = list[index];
        list[index] = list[target];
        list[target] = temp;
    }

    /**
     * Copies the plan of another executor into the form
     */
    function applyPreset() {
        if (!selectedPresetExecutorId) return;
        const targetExecutor = em.executors[selectedPresetExecutorId];

        if (targetExecutor && targetExecutor.executionPlan) {
            populatePlanForm(targetExecutor.executionPlan);
            alert(`Execution plan preset copied from "${targetExecutor.name}"!`);
        } else {
            alert('Selected executor does not have an execution plan preset.');
        }
    }

    /**
     * Downloads the plan as JSON
     */
    function exportJson() {
        const plan = constructPlanForm();
        const jsonStr = JSON.stringify(plan, null, 2);
        const blob = new Blob([jsonStr], { type: 'application/json' });
        const url = URL.createObjectURL(blob);

        const a = document.createElement('a');
        a.href = url;
        a.download = `execution-plan-${formName || 'executor'}.json`;
        a.click();
        URL.revokeObjectURL(url);
    }

    /**
     * Loads a plan from a JSON file
     * @param event: Event file input change
     */
    function handleJsonImport(event: Event) {
        const input = event.target as HTMLInputElement;
        if (!input.files || input.files.length === 0) return;

        const file = input.files[0];
        const reader = new FileReader();

        reader.onload = (e) => {
            try {
                const importedPlan = JSON.parse(e.target?.result as string) as ExecutionPlanForm;
                populatePlanForm(importedPlan);
                alert('Execution plan imported successfully from JSON file!');
            } catch {
                alert('Failed to parse JSON file. Please verify the format.');
            }
        };

        reader.readAsText(file);
        input.value = '';
    }
</script>

<div class="mb-8 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
    <div class="flex items-center gap-4">
        <!-- svelte-ignore a11y_consider_explicit_label -->
        <a href="/executors" class="p-2 text-gray-400 hover:text-white bg-[#0f1924] hover:bg-white/10 rounded-lg transition-colors border border-white/10">
            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-5 h-5">
                <path stroke-linecap="round" stroke-linejoin="round" d="M10.5 19.5L3 12m0 0l7.5-7.5M3 12h18" />
            </svg>
        </a>
        <div>
            <h1 class="text-3xl font-bold text-white tracking-tight flex items-center gap-3">
                Executor & Execution Plan
                {#if executor}
                    <span class="text-sm font-normal text-indigo-400 bg-indigo-500/10 border border-indigo-500/20 px-3 py-1 rounded-md">
                        {executor.name}
                    </span>
                {/if}
            </h1>
            <p class="text-gray-400 mt-1">Configure linked runtimes, environment variables, and lifecycle steps (including OnGameStart & text file creation).</p>
        </div>
    </div>

    <div class="flex flex-wrap items-center gap-3 shrink-0">
        <label class="h-9 inline-flex items-center justify-center whitespace-nowrap leading-none bg-white/5 hover:bg-white/10 text-gray-300 px-4 rounded-lg text-sm font-medium border border-white/10 cursor-pointer transition-colors">
            Import JSON
            <input type="file" accept=".json" onchange={handleJsonImport} class="hidden" />
        </label>

        <button
                type="button"
                onclick={exportJson}
                class="h-9 inline-flex items-center justify-center whitespace-nowrap leading-none bg-white/5 hover:bg-white/10 text-gray-300 px-4 rounded-lg text-sm font-medium border border-white/10 transition-colors"
        >
            Export JSON
        </button>

        <button
                type="button"
                onclick={handleSave}
                disabled={isSaving}
                class="h-9 inline-flex items-center justify-center whitespace-nowrap leading-none bg-indigo-600 hover:bg-indigo-500 text-white px-5 rounded-lg text-sm font-medium transition-colors shadow-lg shadow-indigo-500/20 disabled:opacity-50 border border-transparent"
        >
            {isSaving ? 'Saving...' : 'Save Changes'}
        </button>
    </div>
</div>

{#if saveMessage}
    <div class="mb-6 bg-emerald-500/10 border border-emerald-500/20 rounded-lg p-4 text-emerald-400 text-sm font-medium animate-in fade-in">
        {saveMessage}
    </div>
{/if}

{#if isLoading}
    <div class="flex justify-center py-20">
        <div class="animate-spin rounded-full h-10 w-10 border-t-2 border-b-2 border-indigo-500"></div>
    </div>
{:else if !executor}
    <div class="bg-red-500/10 border border-red-500/20 rounded-lg p-6 text-red-400 text-center">
        Executor not found.
    </div>
{:else}
    <div class="space-y-6">

        <div class="bg-[#0f1924] border border-white/10 rounded-xl p-6 space-y-5">
            <h2 class="text-lg font-bold text-white border-b border-white/10 pb-3">Executor Settings & Linked Runtimes</h2>

            <div class="grid grid-cols-1 md:grid-cols-4 gap-4">
                <div class="md:col-span-2">
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-xs font-medium text-gray-300 mb-1">Executor Name</label>
                    <input
                            type="text"
                            bind:value={formName}
                            required
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
                    />
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-xs font-medium text-gray-300 mb-1">Execution Type</label>
                    <select
                            bind:value={formOperatorType}
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
                    >
                        <option value="NativeOperator">Native Execution</option>
                        <option value="CompatibilityRuntimeOperator">Compatibility / Emulator</option>
                    </select>
                </div>

                <div>
                    <!-- svelte-ignore a11y_label_has_associated_control -->
                    <label class="block text-xs font-medium text-gray-300 mb-1">Runs on (client system)</label>
                    <select
                            bind:value={formOs}
                            class="w-full bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
                    >
                        <option value="LINUX">Linux</option>
                        <option value="WINDOWS">Windows</option>
                        <option value="MAC_OS">MacOS</option>
                        <option value="CUSTOM">Custom</option>
                    </select>
                </div>
            </div>

            <div>
                <!-- svelte-ignore a11y_label_has_associated_control -->
                <label class="block text-xs font-medium text-gray-300 mb-1">Suited for game platforms (optional)</label>
                <PlatformChooser bind:selected={formPlatforms} hint="Only a hint when choosing executors for a game." />
            </div>

            <div>
                <!-- svelte-ignore a11y_label_has_associated_control -->
                <label class="block text-xs font-medium text-gray-300 mb-1">Tag Override (Optional)</label>
                <input
                        type="text"
                        bind:value={formTag}
                        placeholder="e.g. Proton, Native"
                        class="w-full md:w-1/2 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
                />
            </div>

            {#if formOperatorType === 'CompatibilityRuntimeOperator'}
                <div class="border-t border-white/10 pt-4 space-y-3">
                    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                        <div>
                            <h3 class="text-sm font-bold text-white">Linked Runtimes</h3>
                            <p class="text-xs text-gray-400">Add one or multiple runtimes (e.g. emulator + BIOS/firmware). Use their index placeholders in your steps below.</p>
                        </div>

                        <div class="flex gap-2">
                            <select
                                    bind:value={runtimePickerId}
                                    class="bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
                            >
                                <option value="">Select Installed Runtime</option>
                                {#each em.installedRuntimes as rt}
                                    <option value={rt.id}>[{rt.category}] {rt.name} {rt.versionTag}</option>
                                {/each}
                            </select>
                            <button
                                    type="button"
                                    onclick={addSelectedRuntime}
                                    disabled={!runtimePickerId}
                                    class="bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white px-3 py-2 rounded-lg text-xs font-medium border border-indigo-500/30 transition-all disabled:opacity-40"
                            >
                                Add Runtime
                            </button>
                        </div>
                    </div>

                    {#if selectedRuntimeIds.length === 0}
                        <p class="text-xs text-amber-400 italic">No runtimes linked yet. Add at least one runtime.</p>
                    {:else}
                        <div class="space-y-2">
                            {#each selectedRuntimeIds as rId, idx}
                                <div class="flex items-center justify-between gap-3 bg-[#131f2d] border border-white/10 rounded-lg px-3.5 py-2.5 text-xs">
                                    <div class="flex items-center gap-2 flex-wrap truncate">
                                        <span class="px-2 py-0.5 rounded bg-[#0f1924] text-gray-300 border border-white/10 font-mono">
                                            &#123;RUNTIME_PATH_{idx}&#125;
                                        </span>
                                        <span class="px-2 py-0.5 rounded bg-[#0f1924] text-gray-300 border border-white/10 font-mono">
                                            &#123;DOWNLOADED_ENTITY_{idx}&#125;
                                        </span>
                                        <span class="text-white font-medium truncate">{getRuntimeLabel(rId)}</span>
                                    </div>
                                    <div class="flex items-center gap-1 shrink-0">
                                        <button type="button" onclick={() => moveRuntime(idx, -1)} disabled={idx === 0} class="p-1 text-gray-400 hover:text-white disabled:opacity-30">&uarr;</button>
                                        <button type="button" onclick={() => moveRuntime(idx, 1)} disabled={idx === selectedRuntimeIds.length - 1} class="p-1 text-gray-400 hover:text-white disabled:opacity-30">&darr;</button>
                                        <button type="button" onclick={() => removeSelectedRuntime(idx)} class="p-1 text-gray-400 hover:text-red-400">&times;</button>
                                    </div>
                                </div>
                            {/each}
                        </div>
                    {/if}
                </div>
            {/if}
        </div>

        <div class="bg-[#0f1924] border border-white/10 rounded-xl p-5 flex flex-col sm:flex-row items-center justify-between gap-4">
            <div>
                <h3 class="text-sm font-bold text-white">Copy Execution Plan from Other Executor</h3>
                <p class="text-xs text-gray-400 mt-0.5">Quickly apply environment variables and steps from an existing executor.</p>
            </div>
            <div class="flex items-center gap-3 w-full sm:w-auto">
                <select
                        bind:value={selectedPresetExecutorId}
                        class="bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500/50 w-full sm:w-64"
                >
                    <option value="">Select executor...</option>
                    {#each Object.entries(em.executors).filter(([id]) => id !== executorId) as [id, preset]}
                        <option value={id}>{preset.name} ({preset.hostOs})</option>
                    {/each}
                </select>
                <button
                        type="button"
                        onclick={applyPreset}
                        disabled={!selectedPresetExecutorId}
                        class="bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white px-3 py-2 rounded-lg text-xs font-medium border border-indigo-500/30 transition-all shrink-0 disabled:opacity-40"
                >
                    Copy Preset
                </button>
            </div>
        </div>

        <form onsubmit={(e) => { e.preventDefault(); handleSave(); }} class="space-y-6">
            <div class="bg-[#0f1924] border border-white/10 rounded-xl p-6">
                <label class="flex items-start gap-3 cursor-pointer">
                    <input type="checkbox" bind:checked={usesPrefix} class="mt-1 w-4 h-4 accent-indigo-500" />
                    <span>
                        <span class="block text-sm font-bold text-white">Create a prefix per game</span>
                        <span class="block text-xs text-gray-400 mt-0.5">
                            The client keeps one folder per game and executor ({'{PREFIX_PATH}'}), e.g. a Wine prefix for Proton, and
                            deletes it with the game. Switch off for executors that need none (native games, most console emulators):
                            then no folder is created and {'{PREFIX_PATH}'} is not available.
                        </span>
                    </span>
                </label>
            </div>

            <div class="bg-[#0f1924] border border-white/10 rounded-xl p-6 space-y-4">
                <div class="border-b border-white/10 pb-3">
                    <h2 class="text-lg font-bold text-white">Path Variables</h2>
                    <p class="text-xs text-gray-400 mt-0.5">
                        Placeholders of this plan, usable in save paths (of the plan and of its games) and in the steps. A
                        Proton plan can e.g. define {'{USER_HOME}'} = {'{PREFIX_PATH}'}/pfx/drive_c/users/steamuser, so a game
                        only says {'{USER_HOME}'}/Documents/My Games/X. Built-in names cannot be redefined.
                    </p>
                </div>
                <PathVariablesEditor bind:variables={pathVariables} />
            </div>

            <div class="bg-[#0f1924] border border-white/10 rounded-xl p-6 space-y-4">
                <div class="border-b border-white/10 pb-3 flex flex-col md:flex-row md:items-center md:justify-between gap-3">
                    <div>
                        <h2 class="text-lg font-bold text-white">Save Entries</h2>
                        <p class="text-xs text-gray-400 mt-0.5">Places synchronised with the cloud for every game of this executor.</p>
                    </div>
                    <label class="flex items-center gap-2 text-xs text-gray-300">
                        With the game's entries
                        <select bind:value={saveEntriesMode} class="bg-[#131f2d] border border-white/10 rounded px-2 py-1.5 text-white text-xs">
                            <option value="MERGE">Merge (same name replaces)</option>
                            <option value="REPLACE">Replace (only these)</option>
                        </select>
                    </label>
                </div>
                <SaveEntriesEditor bind:entries={saveEntries} allowGlobal={true} variables={pathVariableMap} />
            </div>

            <div class="bg-[#0f1924] border border-white/10 rounded-xl p-6 space-y-4">
                <div class="flex justify-between items-center border-b border-white/10 pb-3">
                    <h2 class="text-lg font-bold text-white">Environment Variables</h2>
                    <button
                            type="button"
                            onclick={addEnvVar}
                            class="bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white px-3 py-1.5 rounded-lg text-xs font-medium border border-indigo-500/30 transition-all flex items-center gap-1"
                    >
                        + Add Variable
                    </button>
                </div>

                <div class="bg-[#131f2d] border border-white/5 rounded-lg p-3 text-[11px] text-gray-400 font-mono">
                    <span class="text-gray-300 font-bold">Available Placeholders:</span>
                    {getEnvPlaceholders().join(' ')}
                </div>

                {#if envVars.length === 0}
                    <p class="text-xs text-gray-500 italic py-2">No environment variables defined.</p>
                {:else}
                    <div class="space-y-2">
                        {#each envVars as env, index}
                            <div class="flex items-center gap-3">
                                <input
                                        type="text"
                                        bind:value={env.key}
                                        placeholder="KEY (e.g. WINEPREFIX)"
                                        class="w-1/3 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 font-mono text-xs"
                                />
                                <span class="text-gray-500 font-mono text-xs">=</span>
                                <input
                                        type="text"
                                        bind:value={env.value}
                                        placeholder="VALUE (e.g. &#123;PREFIX_PATH&#125;)"
                                        class="flex-1 bg-[#131f2d] border border-white/10 rounded-lg px-3 py-2 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 font-mono text-xs"
                                />
                                <button
                                        type="button"
                                        onclick={() => removeEnvVar(index)}
                                        class="p-2 text-gray-500 hover:text-red-400 hover:bg-red-500/10 rounded-lg transition-colors"
                                        title="Remove Variable"
                                >
                                    &times;
                                </button>
                            </div>
                        {/each}
                    </div>
                {/if}
            </div>

            {#each phases.filter(p => formOperatorType === 'CompatibilityRuntimeOperator' || (p.key !== 'ON_RUNTIME_INSTALL' && p.key !== 'ON_RUNTIME_UNINSTALL')) as phaseInfo}
                {@const phaseSteps = getStepsForPhase(phaseInfo.key)}
                {@const isExpanded = expandedPhases[phaseInfo.key]}
                {@const phasePlaceholders = getPhasePlaceholders(phaseInfo.key)}
                <div class="bg-[#0f1924] border {phaseInfo.key === 'ON_GAME_START' ? 'border-indigo-500/30' : 'border-white/10'} rounded-xl transition-all overflow-hidden">

                    <!-- svelte-ignore a11y_click_events_have_key_events -->
                    <!-- svelte-ignore a11y_no_static_element_interactions -->
                    <div
                            class="flex justify-between items-center p-5 cursor-pointer hover:bg-[#131f2d] transition-colors"
                            onclick={() => togglePhase(phaseInfo.key)}
                    >
                        <div class="flex items-center gap-3">
                            <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" stroke-width="2" stroke="currentColor" class="w-5 h-5 text-gray-400 transition-transform {isExpanded ? 'rotate-90' : ''}">
                                <path stroke-linecap="round" stroke-linejoin="round" d="M8.25 4.5l7.5 7.5-7.5 7.5" />
                            </svg>
                            <div>
                                <div class="flex items-center gap-2">
                                    <h2 class="text-lg font-bold text-white">{phaseInfo.title}</h2>
                                    {#if phaseInfo.badge}
                                        <span class="px-2 py-0.5 text-[10px] font-mono uppercase bg-indigo-500/20 text-indigo-300 border border-indigo-500/30 rounded">
                                            {phaseInfo.badge}
                                        </span>
                                    {/if}
                                    {#if phaseSteps.length > 0}
                                        <span class="px-2 py-0.5 text-[10px] font-mono font-bold bg-white/10 text-white rounded-full">
                                            {phaseSteps.length}
                                        </span>
                                    {/if}
                                </div>
                                <p class="text-xs text-gray-400 mt-0.5">{phaseInfo.description}</p>
                            </div>
                        </div>

                        <button
                                type="button"
                                onclick={(e) => { e.stopPropagation(); addStep(phaseInfo.key); }}
                                class="bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white px-3 py-1.5 rounded-lg text-xs font-medium border border-indigo-500/30 transition-all flex items-center gap-1 shrink-0"
                        >
                            + Add Step
                        </button>
                    </div>

                    {#if isExpanded}
                        <div class="p-5 pt-4 border-t border-white/5 bg-[#0a121a] space-y-4 animate-in fade-in slide-in-from-top-2 duration-200">
                            {#if phasePlaceholders.length > 0}
                                <div class="bg-[#131f2d] border border-white/5 rounded-lg p-3 text-[11px] text-gray-400 font-mono">
                                    <span class="text-gray-300 font-bold">Available Placeholders:</span>
                                    {phasePlaceholders.join(' ')}
                                </div>
                            {/if}

                            {#if phaseSteps.length === 0}
                                <p class="text-xs text-gray-500 italic py-2 text-center">No steps configured for this phase.</p>
                            {:else}
                                <div class="space-y-3">
                                    {#each phaseSteps as step, index}
                                        <div class="bg-[#131f2d] border border-white/5 rounded-lg p-4 space-y-3 shadow-sm">
                                            <div class="flex flex-col md:flex-row items-start md:items-center gap-3">
                                                <select
                                                        bind:value={step.type}
                                                        class="bg-[#0f1924] border border-white/10 rounded-lg px-3 py-2 text-white text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
                                                >
                                                    <option value="CREATE_DIRECTORY">Create Directory</option>
                                                    <option value="DELETE_DIRECTORY">Delete Directory</option>
                                                    <option value="EXECUTE_COMMAND">Execute Command</option>
                                                    <option value="INSTALL_REDISTRIBUTABLE">Install Redistributable</option>
                                                    <option value="UNPACK_ARCHIVE">Unpack Archive</option>
                                                    <option value="CREATE_TEXT_FILE">Create Text File (.txt)</option>
                                                </select>

                                                <input
                                                        type="text"
                                                        bind:value={step.commandOrPath}
                                                        placeholder={step.type === 'CREATE_TEXT_FILE'
                                                        ? 'Target file path (e.g. {EXE_DIR}/config/player_name.txt)'
                                                        : (step.type === 'UNPACK_ARCHIVE' ? 'Archive path (e.g. {DOWNLOADED_ENTITY_0})' : 'Path or Command template')}
                                                        class="flex-1 w-full bg-[#0f1924] border border-white/10 rounded-lg px-3 py-2 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 font-mono text-xs"
                                                />

                                                {#if step.type !== 'CREATE_TEXT_FILE'}
                                                    <input
                                                            type="text"
                                                            bind:value={step.workingDirectory}
                                                            placeholder={phaseInfo.key === 'ON_RUNTIME_INSTALL' || phaseInfo.key === 'ON_RUNTIME_UNINSTALL'
                                                            ? 'Working dir (e.g. {RUNTIME_PATH_0})'
                                                            : 'Working dir (e.g. {EXE_DIR})'}
                                                            class="w-full md:w-48 bg-[#0f1924] border border-white/10 rounded-lg px-3 py-2 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 font-mono text-xs"
                                                    />
                                                {/if}

                                                <div class="flex items-center gap-1 self-end md:self-auto shrink-0">
                                                    <button
                                                            type="button"
                                                            onclick={() => moveStep(phaseInfo.key, index, -1)}
                                                            disabled={index === 0}
                                                            class="p-1.5 text-gray-400 hover:text-white disabled:opacity-30"
                                                            title="Move Step Up"
                                                    >
                                                        &uarr;
                                                    </button>
                                                    <button
                                                            type="button"
                                                            onclick={() => moveStep(phaseInfo.key, index, 1)}
                                                            disabled={index === phaseSteps.length - 1}
                                                            class="p-1.5 text-gray-400 hover:text-white disabled:opacity-30"
                                                            title="Move Step Down"
                                                    >
                                                        &darr;
                                                    </button>
                                                    <button
                                                            type="button"
                                                            onclick={() => removeStep(phaseInfo.key, index)}
                                                            class="p-1.5 text-gray-500 hover:text-red-400 hover:bg-red-500/10 rounded-lg transition-colors"
                                                            title="Remove Step"
                                                    >
                                                        &times;
                                                    </button>
                                                </div>
                                            </div>

                                            <div class="flex flex-wrap items-center gap-x-5 gap-y-2 text-[11px] text-gray-400">
                                                <label class="flex items-center gap-2">
                                                    <span>Runs</span>
                                                    <select
                                                            bind:value={step.runOn}
                                                            class="bg-[#0f1924] border border-white/10 rounded-md px-2 py-1 text-white text-[11px] focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
                                                    >
                                                        <option value="ALWAYS">always</option>
                                                        <option value="IN_LOBBY">in a Fream lobby (host or guest)</option>
                                                        <option value="NO_LOBBY">without a Fream lobby</option>
                                                        <option value="LOBBY_HOST">only for the lobby host</option>
                                                        <option value="LOBBY_GUEST">only for lobby guests</option>
                                                    </select>
                                                </label>
                                                {#if phaseInfo.key === 'ON_GAME_START' && step.type === 'EXECUTE_COMMAND'}
                                                    <label class="flex items-center gap-2 cursor-pointer" title="Started next to the game without waiting (e.g. a room server) and ended when the game ends. Never the launch step.">
                                                        <input type="checkbox" bind:checked={step.background} class="w-3.5 h-3.5 accent-indigo-500" />
                                                        <span>Run in background while the game runs</span>
                                                    </label>
                                                {/if}
                                            </div>

                                            {#if step.type === 'CREATE_TEXT_FILE'}
                                                <div class="pl-0">
                                                    <!-- svelte-ignore a11y_label_has_associated_control -->
                                                    <label class="block text-[11px] font-medium text-gray-400 mb-1">
                                                        Text File Content
                                                    </label>
                                                    <textarea
                                                            rows="3"
                                                            bind:value={step.content}
                                                            placeholder="e.g. &#123;LOBBY_LIST_IP_&quot;\n&quot;&#125;"
                                                            class="w-full bg-[#0f1924] border border-white/10 rounded-lg px-3 py-2 text-white placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 font-mono text-xs resize-y"
                                                    ></textarea>
                                                </div>
                                            {/if}
                                        </div>
                                    {/each}
                                </div>
                            {/if}
                        </div>
                    {/if}
                </div>
            {/each}
        </form>
    </div>
{/if}
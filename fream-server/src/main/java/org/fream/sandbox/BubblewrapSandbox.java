package org.fream.sandbox;

import org.fream.settings.SettingCategory;
import org.fream.settings.SettingDefinition;
import org.fream.settings.SettingsContributor;
import org.fream.settings.SettingsServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * {@link SandboxInterface} with bubblewrap, the command line, from outside in:
 * <ol>
 *   <li>systemd-run --scope with MemoryMax / CPUQuota, only when the job has limits;</li>
 *   <li>setpriv to the sandbox user without any capability, when the server runs as root;</li>
 *   <li>bwrap with new namespaces, network only when asked, a clean environment, the system folders and
 *       /sys read only, tmpfs for /tmp, /run, /var/tmp and /home, and the mounts of the job;</li>
 *   <li>a small shell that starts Xvfb first, when the job wants a display.</li>
 * </ol>
 */
@Slf4j
@Service
public class BubblewrapSandbox implements SandboxInterface, SettingsContributor {

    public static final String USER_SETTING = "sandbox_user";
    static final String DEFAULT_USER = "fream-sandbox";
    static final String DISPLAY = ":99";
    private static final Pattern ENV_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,127}");
    private static final List<String> SYSTEM_DIRS = List.of("bin", "sbin", "lib", "lib32", "lib64", "libx32");

    private final SettingsServiceInterface settings;
    private volatile Status cached;
    /**
     * systemd knows OOMPolicy for scopes, version 253 or newer, found by {@link #check}.
     */
    private volatile boolean oomPolicy;

    public BubblewrapSandbox(SettingsServiceInterface settings) {
        this.settings = settings;
    }

    @Override
    public List<SettingDefinition> getInitialSettings() {
        return List.of(new SettingDefinition("Sandbox user (a server running as root starts sandboxed programs as this user)",
                USER_SETTING, SettingCategory.GENERAL, DEFAULT_USER));
    }

    /**
     * Sandbox state, cached
     * @param refresh: boolean check again
     * @return Status with problems
     */
    @Override
    public Status status(boolean refresh) {
        Status s = cached;
        if (s == null || refresh) {
            s = check();
            cached = s;
        }
        return s;
    }

    /**
     * Helper Method: Checks bwrap, user, systemd and display tools
     * @return Status
     */
    private Status check() {
        List<String> problems = new ArrayList<>();
        boolean root = isRoot();
        if (!tool("bwrap")) problems.add("bubblewrap (bwrap) is not installed");
        if (root && !tool("setpriv")) problems.add("setpriv is not installed (util-linux)");
        if (root && uidOf(sandboxUser()) < 0) {
            problems.add("The server runs as root and the sandbox user '" + sandboxUser() + "' does not exist "
                    + "(useradd --system --no-create-home --shell /usr/sbin/nologin " + sandboxUser() + ")");
        }
        boolean available = false;
        if (problems.isEmpty()) {
            try {
                Result r = execute(prefix(null, null, null, root, null), basicSandbox(false), List.of("true"), null, null);
                available = r.exitCode() == 0;
                if (!available) problems.add("bubblewrap does not start a sandbox here (user namespaces disabled?)");
            } catch (IOException | InterruptedException e) {
                problems.add("bubblewrap does not start: " + e.getMessage());
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            }
        }
        boolean limits = false;
        if (tool("systemd-run")) {
            try {
                List<String> scope = new ArrayList<>(scope(root, null));
                scope.addAll(List.of("-p", "MemoryMax=512M", "true"));
                limits = run(scope) == 0;
                if (limits) {
                    List<String> policy = new ArrayList<>(scope(root, null));
                    policy.addAll(List.of("-p", "OOMPolicy=stop", "-p", "MemoryMax=512M", "true"));
                    oomPolicy = run(policy) == 0;
                }
            } catch (IOException | InterruptedException e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            }
        }
        if (!limits) problems.add("Memory and CPU limits are not possible (systemd-run --scope does not work)");
        boolean display = tool("Xvfb");
        if (!display) problems.add("Xvfb is not installed, jobs cannot get a display");
        boolean overlays = false;
        if (available) {
            try {
                List<String> sandbox = basicSandbox(false);
                sandbox.addAll(List.of("--overlay-src", "/etc", "--tmp-overlay", "/overlay-check"));
                overlays = execute(prefix(null, null, null, root, null), sandbox, List.of("true"), null, null).exitCode() == 0;
            } catch (IOException | InterruptedException e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            }
            if (!overlays) problems.add("Overlays are not possible (bubblewrap 0.11 and Linux 5.11 needed): folders that "
                    + "jobs may change without changing them stay read only");
        }
        return new Status(available, limits, display, overlays, List.copyOf(problems));
    }

    /**
     * Runs a job in bwrap, with memory and CPU limits in a systemd scope as root
     * @param job: Job to run
     * @param output: Consumer for the program lines
     * @return Result exit code and kill state
     * @throws IOException start failed
     */
    @Override
    public Result run(Job job, Consumer<String> output) throws IOException, InterruptedException {
        validate(job);
        Status s = status(false);
        if (!s.available()) {
            throw new SandboxUnavailableException("The sandbox cannot run here: " + String.join("; ", s.problems()));
        }
        boolean limited = job.memoryBytes() != null || job.cpuPercent() != null;
        if (limited && !s.limits()) throw new SandboxUnavailableException("Memory and CPU limits are not possible here");
        if (job.display() && !s.display()) throw new SandboxUnavailableException("Xvfb is not installed");
        boolean overlay = job.mounts().stream().anyMatch(m -> m.changes() != null);
        if (overlay && !s.overlays()) throw new SandboxUnavailableException("Overlays are not possible here");
        for (Mount m : job.mounts()) {
            if (m.changes() == null) continue;
            Files.createDirectories(m.changes().resolve("upper"));
            Files.createDirectories(m.changes().resolve("work"));
        }
        boolean root = isRoot();
        if (root) handOver(job);

        List<String> sandbox = basicSandbox(job.network());
        for (Mount m : job.mounts()) {
            if (m.changes() != null) {
                // overlayfs: the folder below, the changes above it, "work" is its own scratch folder
                sandbox.addAll(List.of("--overlay-src", m.host().toAbsolutePath().toString(), "--overlay",
                        m.changes().resolve("upper").toAbsolutePath().toString(),
                        m.changes().resolve("work").toAbsolutePath().toString(), m.inside()));
                continue;
            }
            sandbox.add(m.writable() ? "--bind" : "--ro-bind");
            sandbox.add(m.host().toAbsolutePath().toString());
            sandbox.add(m.inside());
        }
        sandbox.add("--chdir");
        sandbox.add(job.workDir() == null || job.workDir().isBlank() ? "/tmp" : job.workDir());
        for (Map.Entry<String, String> e : job.environment().entrySet()) {
            sandbox.addAll(List.of("--setenv", e.getKey(), e.getValue()));
        }
        List<String> command = new ArrayList<>();
        if (job.display()) {
            // Xvfb as normal user may not create the socket folder, would fall back to an abstract socket
            // sandbox provides it like a normal system
            sandbox.addAll(List.of("--perms", "1777", "--dir", "/tmp/.X11-unix"));
            sandbox.addAll(List.of("--setenv", "DISPLAY", DISPLAY));
            command.addAll(List.of("sh", "-c", """
                    Xvfb %s -nolisten tcp -screen 0 1280x800x24 >/tmp/.xvfb.log 2>&1 &
                    x=$!; i=0
                    while [ ! -S /tmp/.X11-unix/X%s ] && [ $i -lt 100 ]; do sleep 0.1; i=$((i+1)); done
                    "$@"; rc=$?
                    kill $x 2>/dev/null
                    exit $rc""".formatted(DISPLAY, DISPLAY.substring(1)), "fream-display"));
        }
        command.addAll(job.command());
        // A limited job runs in a named scope that stays after a failure, so its result, oom-kill can be read
        String unit = limited ? "fream-sandbox-" + java.util.UUID.randomUUID() + ".scope" : null;
        Result result;
        AtomicBoolean killed = new AtomicBoolean();
        try {
            result = execute(prefix(job.memoryBytes(), job.swapBytes(), job.cpuPercent(), root, unit), sandbox, command, job,
                    output, unit, killed);
        } catch (InterruptedException e) {
            // removes the stopped scope
            if (unit != null) outOfMemory(root, unit);
            throw e;
        } finally {
            releaseOverlays(job);
        }
        if (unit != null && (outOfMemory(root, unit) | killed.get())) {
            // systemd saw the kill, the scope was gone before the watcher read it
            if (!killed.get()) say(output, "Sandbox: the kernel ended a program at the memory limit (memory peak unknown)");
            return new Result(result.exitCode(), result.timedOut(), true);
        }
        return result;
    }

    /**
     * overlayfs leaves its scratch folder without any permissions, the changes folder must stay deletable like any
     * other folder of the job
     */
    private static void releaseOverlays(Job job) {
        for (Mount m : job.mounts()) {
            if (m.changes() == null) continue;
            try (Stream<Path> paths = Files.walk(m.changes().resolve("work"), 1)) {
                for (Path p : (Iterable<Path>) paths::iterator) {
                    if (Files.isDirectory(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                        Files.setPosixFilePermissions(p, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
                    }
                }
            } catch (IOException | UnsupportedOperationException e) {
                // nothing to release
            }
        }
    }

    /**
     * The scope ended because the kernel killed a program at the memory limit, the failed scope is removed
     * afterwards, it stays loaded until then, see {@link #scope}.
     */
    private static boolean outOfMemory(boolean root, String unit) {
        List<String> systemctl = new ArrayList<>(List.of("systemctl"));
        if (!root) systemctl.add("--user");
        try {
            List<String> show = new ArrayList<>(systemctl);
            show.addAll(List.of("show", "--property=Result", "--value", unit));
            Process p = new ProcessBuilder(show).redirectErrorStream(true).start();
            String answer = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            p.waitFor(20, TimeUnit.SECONDS);
            List<String> reset = new ArrayList<>(systemctl);
            reset.addAll(List.of("reset-failed", unit));
            run(reset);
            return answer.equals("oom-kill");
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * The jobs folders exist and avoid the folders of the sandbox, nothing else of the server is reachable
     */
    static void validate(Job job) {
        if (job == null || job.command().isEmpty() || job.command().getFirst().isBlank()) {
            throw new IllegalArgumentException("A sandbox job needs a command");
        }
        for (Mount m : job.mounts()) {
            if (m == null || m.host() == null || !Files.exists(m.host())) {
                throw new IllegalArgumentException("Mount source missing: " + (m == null ? null : m.host()));
            }
            String inside = m.inside() == null ? "" : m.inside();
            if (!inside.startsWith("/") || inside.contains("/../") || inside.endsWith("/..") || inside.contains("//")) {
                throw new IllegalArgumentException("Mount target must be a plain absolute path: " + inside);
            }
            for (String reserved : RESERVED) {
                if (inside.equals(reserved) || (!reserved.equals("/") && inside.startsWith(reserved + "/"))) {
                    throw new IllegalArgumentException("Mount target " + inside + " is a folder of the sandbox");
                }
            }
            if (m.changes() != null) {
                Path host = m.host().toAbsolutePath().normalize();
                Path changes = m.changes().toAbsolutePath().normalize();
                if (!Files.isDirectory(host)) throw new IllegalArgumentException("Only folders can be overlays: " + host);
                if (changes.startsWith(host) || host.startsWith(changes)) {
                    throw new IllegalArgumentException("The changes of " + host + " cannot be inside it or around it");
                }
            }
        }
        for (String name : job.environment().keySet()) {
            if (!ENV_NAME.matcher(name).matches()) throw new IllegalArgumentException("Invalid variable name " + name);
        }
        if (job.timeout() != null && (job.timeout().isNegative() || job.timeout().isZero())) {
            throw new IllegalArgumentException("Timeout must be positive");
        }
        if (job.swapBytes() != null && job.swapBytes() > 0 && job.memoryBytes() == null) {
            throw new IllegalArgumentException("Swap needs a memory limit");
        }
        if (job.swapBytes() != null && job.swapBytes() < 0) throw new IllegalArgumentException("Negative swap");
        if (job.memoryBytes() != null && job.memoryBytes() < 16L * 1024 * 1024) {
            throw new IllegalArgumentException("Memory limit below 16 MB");
        }
        if (job.cpuPercent() != null && job.cpuPercent() < 1) throw new IllegalArgumentException("CPU limit below 1 %");
    }

    /**
     * A server running as root gives the writable folders, and the changes folders of overlays to the sandbox user,
     * which needs to write them
     */
    private void handOver(Job job) throws IOException {
        UserPrincipal user;
        try {
            user = Path.of("/").getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(sandboxUser());
        } catch (UserPrincipalNotFoundException e) {
            throw new SandboxUnavailableException("Sandbox user " + sandboxUser() + " missing");
        }
        for (Mount m : job.mounts()) {
            if (!m.writable() && m.changes() == null) continue;
            try (Stream<Path> paths = Files.walk(m.changes() != null ? m.changes() : m.host())) {
                for (Path p : (Iterable<Path>) paths::iterator) {
                    if (!Files.isSymbolicLink(p)) Files.setOwner(p, user);
                }
            }
        }
    }

    /**
     * systemd scope with limits, then the user change: everything before bwrap
     */
    private List<String> prefix(Long memoryBytes, Long swapBytes, Integer cpuPercent, boolean root, String unit) {
        List<String> out = new ArrayList<>();
        if (memoryBytes != null || cpuPercent != null) {
            out.addAll(scope(root, unit));
            if (memoryBytes != null) {
                long swap = swapBytes == null || swapBytes < 0 ? 0 : swapBytes;
                out.addAll(List.of("-p", "MemoryMax=" + memoryBytes, "-p", "MemorySwapMax=" + swap));
                // Ends the whole job when the kernel kills one of its programs at the limit, whatever the default
                // of the system is, DefaultOOMPolicy=continue lets a broken installer go on and hides the cause
                if (oomPolicy) out.addAll(List.of("-p", "OOMPolicy=stop"));
            }
            if (cpuPercent != null) out.addAll(List.of("-p", "CPUQuota=" + cpuPercent + "%"));
        }
        if (root) {
            String user = sandboxUser();
            out.addAll(List.of("setpriv", "--reuid=" + user, "--regid=" + user, "--clear-groups",
                    "--inh-caps=-all", "--bounding-set=-all"));
        }
        return out;
    }

    /**
     * systemd-run for a scope, with a unit name the scope is not collected right away when it fails, so
     * {@link #outOfMemory} can read why, without one, the check of the limits it goes at once
     */
    private static List<String> scope(boolean root, String unit) {
        // Without --expand-environment=no systemd-run replaces $NAME in the command itself, systemd 254 or newer
        List<String> out = new ArrayList<>(List.of("systemd-run", "--scope", "--quiet", "--expand-environment=no"));
        if (unit == null) out.add("--collect");
        else out.add("--unit=" + unit);
        if (!root) out.add(1, "--user");
        return out;
    }

    /**
     * The name server configuration for a job with network, with systemd-resolved, /etc/resolv.conf is a link into
     * /run, which is empty in the sandbox, the file it points to is then mounted read only at its place
     */
    static List<String> resolverMount(Path resolvConf) {
        try {
            if (!Files.isSymbolicLink(resolvConf)) return List.of();
            Path target = resolvConf.toRealPath();
            if (!target.startsWith("/run") || !Files.isRegularFile(target)) return List.of();
            return List.of("--ro-bind", target.toString(), target.toString());
        } catch (IOException e) {
            return List.of();
        }
    }

    /**
     * bwrap with the system folders read only and nothing of the server's data
     */
    private static List<String> basicSandbox(boolean network) {
        List<String> out = new ArrayList<>(List.of("bwrap", "--unshare-all"));
        if (network) out.add("--share-net");
        out.addAll(List.of("--die-with-parent", "--new-session", "--clearenv", "--hostname", "fream-sandbox",
                "--ro-bind", "/usr", "/usr", "--ro-bind", "/etc", "/etc",
                // /sys read only: the container of Proton, pressure-vessel passes it on and fails without it
                "--ro-bind", "/sys", "/sys",
                "--dev", "/dev", "--proc", "/proc",
                "--tmpfs", "/tmp", "--tmpfs", "/run", "--tmpfs", "/var/tmp", "--tmpfs", "/home",
                "--dir", "/home/sandbox",
                "--setenv", "HOME", "/home/sandbox", "--setenv", "PATH", "/usr/local/bin:/usr/bin:/bin",
                "--setenv", "LANG", "C.UTF-8"));
        if (network) out.addAll(resolverMount(Path.of("/etc/resolv.conf")));
        for (String d : SYSTEM_DIRS) {
            Path p = Path.of("/" + d);
            try {
                if (Files.isSymbolicLink(p)) {
                    out.addAll(List.of("--symlink", Files.readSymbolicLink(p).toString(), "/" + d));
                } else if (Files.isDirectory(p)) {
                    out.addAll(List.of("--ro-bind", "/" + d, "/" + d));
                }
            } catch (IOException e) {
                // left out
            }
        }
        return out;
    }

    /**
     * Helper Method: Runs without scope watch
     * @param prefix: List limit wrapper
     * @param sandbox: List bwrap arguments
     * @param command: List program
     * @param job: Job
     * @param output: Consumer for lines
     * @return Result
     */
    private Result execute(List<String> prefix, List<String> sandbox, List<String> command, Job job,
                           Consumer<String> output) throws IOException, InterruptedException {
        return execute(prefix, sandbox, command, job, output, null, null);
    }

    /**
     * Helper Method: Starts the process, passes its lines on, ends it on timeout
     * @param prefix: List limit wrapper
     * @param sandbox: List bwrap arguments
     * @param command: List program
     * @param job: Job
     * @param output: Consumer for lines
     * @param scope: String scope with memory limit, watched for kernel kills
     * @param killed: AtomicBoolean set on such a kill, sandbox is then ended, some programs go on half broken
     * @return Result
     */
    private Result execute(List<String> prefix, List<String> sandbox, List<String> command, Job job,
                           Consumer<String> output, String scope, AtomicBoolean killed) throws IOException, InterruptedException {
        List<String> all = new ArrayList<>(prefix);
        all.addAll(sandbox);
        all.add("--");
        all.addAll(command);
        Process process = startOwned(new ProcessBuilder(all).redirectErrorStream(true));
        Thread reader = Thread.ofVirtual().start(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (output != null) {
                        try {
                            output.accept(line);
                        } catch (RuntimeException e) {
                            log.warn("Sandbox output consumer failed", e);
                        }
                    }
                }
            } catch (IOException e) {
                // the process ended or was stopped
            }
        });
        Thread watcher = scope == null ? null : watchMemory(process, scope, killed, output);
        try {
            boolean ended = job == null || job.timeout() == null
                    ? process.waitFor(Long.MAX_VALUE, TimeUnit.DAYS)
                    : process.waitFor(job.timeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!ended) {
                stop(process);
                reader.join(5000);
                return new Result(137, true);
            }
            reader.join(5000);
            return new Result(process.exitValue(), false);
        } catch (InterruptedException e) {
            stop(process);
            throw e;
        } finally {
            if (watcher != null) {
                watcher.interrupt();
                watcher.join(2000);
            }
        }
    }

    /**
     * Helper Method: Watches the scope memory while the job runs and reports kills in the output
     * systemd ends a scope at an OOM kill only with OOMPolicy=stop, otherwise the installer just fails, e.g. exit 253
     * and the scope still says success
     * oom_kill of the cgroup counts every kill with cgroup v2, also when the whole server ran out of memory
     * Then the limit counter oom stays 0, the job is ended like systemd would
     * @param process: Process of the job
     * @param scope: String systemd scope
     * @param killed: AtomicBoolean set on a kill
     * @param output: Consumer for messages
     * @return Thread watcher
     */
    private static Thread watchMemory(Process process, String scope, AtomicBoolean killed, Consumer<String> output) {
        return Thread.ofVirtual().name("sandbox-memory").start(() -> {
            Path events = null;
            long peak = 0;
            // last readable state, systemd removes the cgroup right after a kill with OOMPolicy=stop
            Map<String, Long> seen = Map.of();
            try {
                for (int i = 0; process.isAlive(); i++) {
                    if (events == null && i < 1000) events = memoryEvents(process.pid(), scope);
                    if (events != null) {
                        peak = Math.max(peak, counter(events.resolveSibling("memory.current"), null));
                        seen = snapshot(events, seen);
                        if (seen.getOrDefault("oom_kill", 0L) > 0) {
                            killed.set(true);
                            break;
                        }
                    }
                    // short programs end within the first seconds
                    Thread.sleep(i < 100 ? 20 : 250);
                }
            } catch (InterruptedException e) {
                // the job ended
            }
            if (events == null) return;
            // The other programs of the scope may still run for a moment after the first one ended
            seen = snapshot(events, seen);
            if (seen.getOrDefault("oom_kill", 0L) > 0) killed.set(true);
            if (killed.get()) {
                boolean limit = seen.getOrDefault("oom", 0L) > 0;
                say(output, limit
                        ? "Sandbox: the kernel ended a program at the memory limit (memory peak " + mb(peak) + ")"
                        : "Sandbox: the kernel ended a program because the whole server had no memory left, the limit "
                        + "was not reached (memory peak " + mb(peak) + ", " + hostMemory() + ")");
                stop(process);
            } else if (peak > 0) {
                say(output, "Sandbox: memory peak " + mb(peak));
            }
        });
    }

    /**
     * Free memory of the server, for the output of a job
     */
    static String hostMemory() {
        try {
            long available = 0, swap = 0;
            for (String line : Files.readAllLines(Path.of("/proc/meminfo"))) {
                if (line.startsWith("MemAvailable:")) available = Long.parseLong(line.replaceAll("\\D", "")) * 1024;
                if (line.startsWith("SwapFree:")) swap = Long.parseLong(line.replaceAll("\\D", "")) * 1024;
            }
            return "the server has " + mb(available) + " RAM and " + mb(swap) + " swap free now";
        } catch (IOException | NumberFormatException e) {
            return "free memory of the server unknown";
        }
    }

    /**
     * Helper Method: Bytes as MB text
     * @param bytes: long
     * @return String
     */
    private static String mb(long bytes) {
        return (bytes / (1024 * 1024)) + " MB";
    }

    /**
     * Helper Method: Line to the output, errors ignored
     * @param output: Consumer, may be null
     * @param line: String
     */
    private static void say(Consumer<String> output, String line) {
        if (output == null) return;
        try {
            output.accept(line);
        } catch (RuntimeException e) {
            log.warn("Sandbox output consumer failed", e);
        }
    }

    /**
     * The memory.events of the cgroup of the process, once systemd-run moved it into the scope
     */
    private static Path memoryEvents(long pid, String scope) {
        try {
            return memoryEvents(Files.readAllLines(Path.of("/proc", Long.toString(pid), "cgroup")), scope);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * From the lines of /proc/<pid>/cgroup: the cgroup v2 entry, 0::/path of the scope
     */
    static Path memoryEvents(List<String> procCgroup, String scope) {
        for (String line : procCgroup) {
            if (line.startsWith("0::/") && line.endsWith("/" + scope) && !line.contains("..")) {
                return Path.of("/sys/fs/cgroup" + line.substring(3), "memory.events");
            }
        }
        return null;
    }

    /**
     * A counter of a cgroup file: the value of the line name, memory.events, or the single number of the file
     * when name is null, memory.current, 0 when it cannot be read, the cgroup is gone
     */
    static long counter(Path file, String name) {
        try {
            for (String line : Files.readAllLines(file)) {
                if (name == null) return Long.parseLong(line.trim());
                if (line.startsWith(name + " ")) return Long.parseLong(line.substring(name.length() + 1).trim());
            }
        } catch (IOException | NumberFormatException e) {
            // gone or unreadable
        }
        return 0;
    }

    /**
     * Helper Method: All counters of memory.events read at once, oom and oom_kill from the same state
     * @param events: Path memory.events of the scope
     * @param last: Map<String, Long> previous snapshot, kept when the cgroup is gone
     * @return Map<String, Long> counter by name
     */
    static Map<String, Long> snapshot(Path events, Map<String, Long> last) {
        try {
            Map<String, Long> now = new java.util.HashMap<>();
            for (String line : Files.readAllLines(events)) {
                int space = line.indexOf(' ');
                if (space > 0) now.put(line.substring(0, space), Long.parseLong(line.substring(space + 1).trim()));
            }
            return now.isEmpty() ? last : now;
        } catch (IOException | NumberFormatException e) {
            return last;
        }
    }

    /**
     * Starts the process from a platform thread that lives until the process ends, bwrap --die-with-parent
     * kills the sandbox when the THREAD that started it ends, Linux PR_SET_PDEATHSIG, and the carrier threads of
     * virtual threads end after some idle time: started from a virtual thread, a long installer was killed after
     * about 30 seconds
     */
    static Process startOwned(ProcessBuilder builder) throws IOException, InterruptedException {
        java.util.concurrent.CompletableFuture<Process> started = new java.util.concurrent.CompletableFuture<>();
        Thread.ofPlatform().name("sandbox-process").daemon(true).start(() -> {
            Process p;
            try {
                p = builder.start();
            } catch (Throwable e) {
                started.completeExceptionally(e);
                return;
            }
            started.complete(p);
            while (p.isAlive()) {
                try {
                    p.waitFor();
                } catch (InterruptedException e) {
                    // keep owning it until it ends
                }
            }
        });
        try {
            return started.get();
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof IOException io) throw io;
            throw new IOException(e.getCause());
        }
    }

    /**
     * Ends the sandbox and everything in it
     */
    private static void stop(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        try {
            process.waitFor(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Helper Method: Runs a command quietly, 20 seconds max
     * @param command: List program and arguments
     * @return int exit code
     */
    private static int run(List<String> command) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        if (!p.waitFor(20, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            return -1;
        }
        return p.exitValue();
    }

    /**
     * Helper Method: User for jobs as root
     * @return String setting or default
     */
    private String sandboxUser() {
        String user = settings.getSettingValueByKeyOr(USER_SETTING, DEFAULT_USER).trim();
        return user.isEmpty() ? DEFAULT_USER : user;
    }

    static boolean isRoot() {
        try {
            for (String line : Files.readAllLines(Path.of("/proc/self/status"))) {
                if (line.startsWith("Uid:")) return line.split("\\s+")[1].equals("0");
            }
        } catch (IOException e) {
            // not Linux
        }
        return false;
    }

    /**
     * Helper Method: uid from /etc/passwd
     * @param user: String name
     * @return int uid, -1 if unknown
     */
    private static int uidOf(String user) {
        try {
            for (String line : Files.readAllLines(Path.of("/etc/passwd"))) {
                String[] f = line.split(":");
                if (f.length > 2 && f[0].equals(user)) return Integer.parseInt(f[2]);
            }
        } catch (IOException | NumberFormatException e) {
            // unknown
        }
        return -1;
    }

    /**
     * Helper Method: Program in PATH
     * @param name: String program
     * @return true if executable found
     */
    static boolean tool(String name) {
        String path = System.getenv().getOrDefault("PATH", "/usr/bin:/bin");
        return Stream.of(path.split(java.io.File.pathSeparator)).filter(d -> !d.isBlank())
                .anyMatch(d -> Files.isExecutable(Path.of(d, name)));
    }
}

package org.fream.sandbox;

import org.fream.sandbox.SandboxInterface.Job;
import org.fream.sandbox.SandboxInterface.Mount;
import org.fream.sandbox.SandboxInterface.Result;
import org.fream.sandbox.SandboxInterface.SandboxUnavailableException;
import org.fream.sandbox.SandboxInterface.Status;
import org.fream.settings.SettingsServiceInterface;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The real bubblewrap on this machine, skipped where it cannot run
 */
class BubblewrapSandboxTest {

    @TempDir Path dir;
    BubblewrapSandbox sandbox;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        SettingsServiceInterface settings = mock(SettingsServiceInterface.class);
        when(settings.getSettingValueByKeyOr(eq(BubblewrapSandbox.USER_SETTING), anyString())).thenReturn("fream-sandbox");
        sandbox = new BubblewrapSandbox(settings);
        Assumptions.assumeTrue(sandbox.status(true).available(), () -> "no sandbox here: " + sandbox.status(false).problems());
    }

    /**
     * Helper Method: Runs a job and collects its output
     * @param job: Job job
     * @return List of output lines
     */
    private List<String> lines(Job job) throws Exception {
        List<String> out = new ArrayList<>();
        Result r = sandbox.run(job, out::add);
        assertTrue(r.success(), "exit " + r.exitCode() + ": " + out);
        return out;
    }

    /**
     * Helper Method: Job running a shell script
     * @param script: String sh script
     * @param mounts: Mount array extra mounts
     * @return Job job
     */
    private static Job sh(String script, Mount... mounts) {
        return Job.of(List.of("sh", "-c", script), List.of(mounts));
    }

    /**
     * The resolver of systemd is mounted for network jobs
     */
    @Test
    void theResolverOfSystemdIsMountedForNetworkJobs() throws Exception {
        Path plain = java.nio.file.Files.writeString(dir.resolve("resolv.conf"), "nameserver 1.1.1.1");
        assertEquals(List.of(), BubblewrapSandbox.resolverMount(plain), "a plain file is in /etc already");
        Path link = java.nio.file.Files.createSymbolicLink(dir.resolve("link.conf"), plain);
        assertEquals(List.of(), BubblewrapSandbox.resolverMount(link), "only links into /run need it");
        Path host = Path.of("/etc/resolv.conf");
        if (java.nio.file.Files.isSymbolicLink(host) && host.toRealPath().startsWith("/run")) {
            String target = host.toRealPath().toString();
            assertEquals(List.of("--ro-bind", target, target), BubblewrapSandbox.resolverMount(host));
        }
    }

    /**
     * Runs with output and exit code
     */
    @Test
    void runsWithOutputAndExitCode() throws Exception {
        assertEquals(List.of("hello"), lines(sh("echo hello")));
        assertEquals(new Result(3, false), sandbox.run(sh("exit 3"), null));
    }

    /**
     * A job at its memory limit is reported as out of memory
     */
    @Test
    void aJobAtItsMemoryLimitIsReportedAsOutOfMemory() throws Exception {
        Assumptions.assumeTrue(sandbox.status(false).limits(), "no limits here");
        // Holds 400 MB under a limit of 64 MB: the kernel kills it, whatever the exit code then says
        Job hungry = new Job(List.of("python3", "-c", "a = bytearray(400 * 1024 * 1024); import time; time.sleep(5)"),
                List.of(), Map.of(), null, false, false, Duration.ofMinutes(1), 64L * 1024 * 1024, null);
        Result r = sandbox.run(hungry, null);
        assertTrue(r.outOfMemory(), "exit " + r.exitCode());
        assertFalse(r.success());

        Job modest = new Job(List.of("python3", "-c", "a = bytearray(8 * 1024 * 1024)"), List.of(), Map.of(), null,
                false, false, Duration.ofMinutes(1), 64L * 1024 * 1024, null);
        assertEquals(new Result(0, false, false), sandbox.run(modest, null));
    }

    /**
     * A program killed at the limit counts also when the others go on
     */
    @Test
    void aProgramKilledAtTheLimitCountsAlsoWhenTheOthersGoOn() throws Exception {
        Assumptions.assumeTrue(sandbox.status(false).limits(), "no limits here");
        // Like an unpacker of an installer: the hungry child is killed, the parent would wait and then fail
        Job installer = new Job(List.of("sh", "-c", "python3 -c 'a = bytearray(400 * 1024 * 1024)'; sleep 30; exit 253"),
                List.of(), Map.of(), null, false, false, Duration.ofMinutes(1), 64L * 1024 * 1024, null);
        long start = System.nanoTime();
        List<String> out = new java.util.concurrent.CopyOnWriteArrayList<>();
        Result r = sandbox.run(installer, out::add);
        assertTrue(r.outOfMemory(), "exit " + r.exitCode());
        assertTrue(System.nanoTime() - start < 20_000_000_000L, "the job is ended at once");
        assertTrue(out.stream().anyMatch(l -> l.startsWith("Sandbox: the kernel ended a program at the memory limit")), out.toString());
    }

    /**
     * The memory events of the scope are found and read
     */
    @Test
    void theMemoryEventsOfTheScopeAreFoundAndRead(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
        String scope = "fream-sandbox-1.scope";
        assertEquals(Path.of("/sys/fs/cgroup/user.slice/app.slice/" + scope + "/memory.events"),
                BubblewrapSandbox.memoryEvents(List.of("1:net_cls:/", "0::/user.slice/app.slice/" + scope), scope));
        assertNull(BubblewrapSandbox.memoryEvents(List.of("0::/user.slice/app.slice/other.scope"), scope), "not moved yet");
        assertNull(BubblewrapSandbox.memoryEvents(List.of("4:memory:/user.slice/" + scope), scope), "cgroup v1");

        Path events = dir.resolve("memory.events");
        Files.writeString(events, "low 0\nhigh 0\nmax 12\noom 1\noom_kill 1\noom_group_kill 0\n");
        assertEquals(1, BubblewrapSandbox.counter(events, "oom_kill"));
        assertEquals(1, BubblewrapSandbox.counter(events, "oom"), "the limit was reached");
        Files.writeString(events, "low 0\noom 0\noom_kill 1\n");
        assertEquals(0, BubblewrapSandbox.counter(events, "oom"), "killed because the whole server had no memory left");
        assertEquals(0, BubblewrapSandbox.counter(dir.resolve("gone"), "oom_kill"));
        Map<String, Long> seen = BubblewrapSandbox.snapshot(events, Map.of());
        assertEquals(Map.of("low", 0L, "oom", 0L, "oom_kill", 1L), seen);
        assertSame(seen, BubblewrapSandbox.snapshot(dir.resolve("gone"), seen), "scope removed after the kill");
        Path current = dir.resolve("memory.current");
        Files.writeString(current, "3221225472\n");
        assertEquals(3L << 30, BubblewrapSandbox.counter(current, null));
    }

    /**
     * With swap a job above its memory limit becomes slow instead of killed
     */
    @Test
    void withSwapAJobAboveItsMemoryLimitBecomesSlowInsteadOfKilled() throws Exception {
        Assumptions.assumeTrue(sandbox.status(false).limits(), "no limits here");
        long swapKb = Files.readAllLines(Path.of("/proc/meminfo")).stream().filter(l -> l.startsWith("SwapTotal:"))
                .mapToLong(l -> Long.parseLong(l.replaceAll("\\D", ""))).findFirst().orElse(0);
        Assumptions.assumeTrue(swapKb > 512 * 1024, "this machine has no swap");
        // Touches 200 MB under a limit of 64 MB, allowed 512 MB of swap
        Job swapping = new Job(List.of("python3", "-c", "a = bytearray(200 * 1024 * 1024); a[::4096] = b'x' * len(a[::4096])"),
                List.of(), Map.of(), null, false, false, Duration.ofMinutes(2), 64L * 1024 * 1024, null, 512L * 1024 * 1024);
        assertEquals(new Result(0, false, false), sandbox.run(swapping, null));
        assertThrows(IllegalArgumentException.class, () -> BubblewrapSandbox.validate(new Job(List.of("true"), List.of(),
                Map.of(), null, false, false, null, null, null, 1024L)), "swap without a memory limit");
    }

    /**
     * An overlay is writable but the folder stays as it is
     */
    @Test
    void anOverlayIsWritableButTheFolderStaysAsItIs() throws Exception {
        Assumptions.assumeTrue(sandbox.status(false).overlays(), "no overlays here");
        Path source = Files.createDirectories(dir.resolve("source"));
        Files.writeString(source.resolve("setup.txt"), "original");
        Path changes = dir.resolve("changes");
        Mount overlay = Mount.overlay(source, "/src", changes);
        assertEquals(List.of("original"), lines(sh("cat /src/setup.txt && echo changed > /src/setup.txt && echo new > /src/new.txt", overlay)).subList(0, 1));
        assertEquals("original", Files.readString(source.resolve("setup.txt")), "the folder on the server is unchanged");
        assertFalse(Files.exists(source.resolve("new.txt")));
        assertEquals(List.of("changed", "new"), lines(sh("cat /src/setup.txt /src/new.txt", overlay)), "a later job sees the changes");

        // the changes folder can be deleted like any other folder of a job
        try (var walk = Files.walk(changes)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
        }
        assertFalse(Files.exists(changes));

        assertThrows(IllegalArgumentException.class, () -> sandbox.run(sh("true", Mount.overlay(source, "/src", source.resolve("c"))), null),
                "changes inside the folder");
        assertThrows(IllegalArgumentException.class, () -> new Mount(source, "/src", true, changes), "writable and an overlay");
    }

    /**
     * No network unless asked
     */
    @Test
    void noNetworkUnlessAsked() throws Exception {
        String devices = "tail -n +3 /proc/net/dev | cut -d: -f1 | tr -d ' '";
        assertEquals(List.of("lo"), lines(sh(devices)));
        List<String> withNetwork = lines(new Job(List.of("sh", "-c", devices), List.of(), Map.of(), null, true, false,
                null, null, null));
        assertTrue(withNetwork.size() > 1 || !withNetwork.equals(List.of("lo")), "the network of the server: " + withNetwork);
    }

    /**
     * Only the folders of the job are reachable
     */
    @Test
    void onlyTheFoldersOfTheJobAreReachable() throws Exception {
        Path work = Files.createDirectories(dir.resolve("work"));
        Path input = Files.createDirectories(dir.resolve("input"));
        Files.writeString(input.resolve("setup.txt"), "data");
        lines(sh("cat /in/setup.txt > /work/copy && echo x > /work/new",
                Mount.readOnly(input, "/in"), Mount.writable(work, "/work")));
        assertEquals("data", Files.readString(work.resolve("copy")).trim());
        assertTrue(Files.exists(work.resolve("new")));

        Result readOnly = sandbox.run(sh("echo x > /in/changed", Mount.readOnly(input, "/in")), null);
        assertNotEquals(0, readOnly.exitCode(), "read only stays read only");
        assertFalse(Files.exists(input.resolve("changed")));

        String home = System.getProperty("user.home");
        assertEquals(List.of("hidden"), lines(sh("[ -e '" + home + "' ] && echo visible || echo hidden")),
                "the home of the server's user is not there");
        assertEquals(List.of("hidden"), lines(sh("[ -e '" + dir + "' ] && echo visible || echo hidden")),
                "nothing outside the mounts");
        assertEquals(List.of("no"), lines(sh("touch /etc/x 2>/dev/null && echo yes || echo no")));
    }

    /**
     * The environment is only what the job gives
     */
    @Test
    void theEnvironmentIsOnlyWhatTheJobGives() throws Exception {
        List<String> env = lines(new Job(List.of("sh", "-c", "echo \"$GAME|$USER|$HOME\""), List.of(),
                Map.of("GAME", "space"), null, false, false, null, null, null));
        assertEquals(List.of("space||/home/sandbox"), env);
    }

    /**
     * The timeout ends everything
     */
    @Test
    void theTimeoutEndsEverything() throws Exception {
        long start = System.nanoTime();
        Result r = sandbox.run(new Job(List.of("sh", "-c", "sleep 60 & sleep 60"), List.of(), Map.of(), null, false,
                false, Duration.ofSeconds(1), null, null), null);
        assertTrue(r.timedOut());
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 10);
    }

    /**
     * Interrupting ends the job
     */
    @Test
    void interruptingEndsTheJob() throws Exception {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread t = Thread.ofPlatform().start(() -> {
            try {
                sandbox.run(sh("sleep 60"), null);
            } catch (Throwable e) {
                failure.set(e);
            }
        });
        Thread.sleep(500);
        t.interrupt();
        t.join(10_000);
        assertFalse(t.isAlive());
        assertInstanceOf(InterruptedException.class, failure.get());
    }

    /**
     * The sandbox outlives the thread that started it
     */
    @Test
    void theSandboxOutlivesTheThreadThatStartedIt() throws Exception {
        // bwrap --die-with-parent ends with the starting THREAD, a thread that ends at once must not kill it
        List<String> cmd = List.of("bwrap", "--unshare-all", "--die-with-parent", "--ro-bind", "/usr", "/usr",
                "--symlink", "usr/bin", "/bin", "--symlink", "usr/lib", "/lib", "--symlink", "usr/lib64", "/lib64",
                "--proc", "/proc", "--dev", "/dev", "--", "sh", "-c", "sleep 2; exit 7");
        AtomicReference<Process> process = new AtomicReference<>();
        Thread starter = Thread.ofPlatform().start(() -> {
            try {
                process.set(BubblewrapSandbox.startOwned(new ProcessBuilder(cmd)));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        starter.join();
        assertFalse(starter.isAlive());
        assertEquals(7, process.get().waitFor(), "ran to its end instead of being killed (137)");
    }

    /**
     * Invalid jobs are refused
     */
    @Test
    void invalidJobsAreRefused() {
        Path work = dir;
        for (String target : List.of("/usr", "/etc/x", "/", "relative", "/a/../usr", "/proc/1")) {
            assertThrows(IllegalArgumentException.class, () -> sandbox.run(sh("true", Mount.readOnly(work, target)), null), target);
        }
        assertThrows(IllegalArgumentException.class, () -> sandbox.run(sh("true", Mount.readOnly(dir.resolve("missing"), "/x")), null));
        assertThrows(IllegalArgumentException.class, () -> sandbox.run(Job.of(List.of(), List.of()), null));
        assertThrows(IllegalArgumentException.class, () -> sandbox.run(new Job(List.of("true"), List.of(),
                Map.of("BAD NAME", "x"), null, false, false, null, null, null), null));
    }

    /**
     * Limits and display are refused where they cannot work
     */
    @Test
    void limitsAndDisplayAreRefusedWhereTheyCannotWork() throws Exception {
        Status s = sandbox.status(false);
        Job limited = new Job(List.of("true"), List.of(), Map.of(), null, false, false, null, 64L * 1024 * 1024, 50);
        if (s.limits()) {
            assertTrue(sandbox.run(limited, null).success());
            Result killed = sandbox.run(new Job(List.of("sh", "-c", "x=$(head -c 150000000 /dev/zero | tr '\\0' a); echo ${#x}"),
                    List.of(), Map.of(), null, false, false, null, 32L * 1024 * 1024, null), null);
            assertEquals(137, killed.exitCode(), "the memory limit ends it");
            List<String> out = new ArrayList<>();
            sandbox.run(new Job(List.of("sh", "-c", "v=kept; echo \"$v ${v}\""), List.of(), Map.of(), null, false, false,
                    null, 64L * 1024 * 1024, null), out::add);
            // the memory peak line only shows when the watcher read the scope before the end
            out.removeIf(l -> l.startsWith("Sandbox: memory peak"));
            assertEquals(List.of("kept kept"), out, "the command reaches the sandbox unchanged");
        } else {
            assertThrows(SandboxUnavailableException.class, () -> sandbox.run(limited, null));
        }
        Job display = new Job(List.of("sh", "-c", "echo $DISPLAY"), List.of(), Map.of(), null, false, true, null, null, null);
        if (s.display()) {
            assertEquals(List.of(":99"), lines(display));
        } else {
            assertThrows(SandboxUnavailableException.class, () -> sandbox.run(display, null));
        }
    }
}

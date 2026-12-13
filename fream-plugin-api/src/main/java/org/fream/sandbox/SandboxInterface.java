package org.fream.sandbox;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Runs untrusted programs like installers on the server in a bubblewrap sandbox
 * Sees only system folders read only and the job folders, no network unless asked
 * Never as root, a root server starts it as the user of setting sandbox_user
 * Optional memory and CPU limits, virtual display and overlays
 * Refuses to run when something is missing, no unsafe fallback
 * Knows nothing about runtimes, a job mounts what it needs
 */
public interface SandboxInterface {

    /**
     * Folders the sandbox provides itself, jobs cannot mount over or into them
     */
    List<String> RESERVED = List.of("/", "/usr", "/etc", "/bin", "/sbin", "/lib", "/lib32", "/lib64", "/libx32",
            "/proc", "/dev", "/sys", "/run");

    /**
     * Folder of the server inside the sandbox
     * @param host: Path existing folder or file on the server
     * @param inside: String absolute path in the sandbox, e.g. /work, not in RESERVED
     * @param writable: boolean job may change it, a root server hands it to the sandbox user
     * @param changes: Path folder keeping the changes of an overlay, null otherwise
     */
    record Mount(Path host, String inside, boolean writable, Path changes) {
        /**
         * Writable mount and changes folder exclude each other
         */
        public Mount {
            if (writable && changes != null) throw new IllegalArgumentException("A writable mount has no changes folder");
        }

        /**
         * Read only mount
         * @param host: Path on the server
         * @param inside: String path in the sandbox
         * @return Mount read only
         */
        public static Mount readOnly(Path host, String inside) {
            return new Mount(host, inside, false, null);
        }

        /**
         * Writable mount
         * @param host: Path on the server
         * @param inside: String path in the sandbox
         * @return Mount writable
         */
        public static Mount writable(Path host, String inside) {
            return new Mount(host, inside, true, null);
        }

        /**
         * Folder looks writable but writes land in changes, the server folder stays
         * For programs that insist on writing next to themselves, needs Status overlays
         * Same changes folder shows the changes of an earlier job again
         * @param host: Path on the server
         * @param inside: String path in the sandbox
         * @param changes: Path folder for the changes
         * @return Mount as overlay
         */
        public static Mount overlay(Path host, String inside, Path changes) {
            return new Mount(host, inside, false, changes);
        }
    }

    /**
     * What to run
     * @param command: List program and arguments as seen in the sandbox
     * @param mounts: List of server folders in the sandbox
     * @param environment: Map variables for the program, server environment not passed on
     * @param workDir: String start folder in the sandbox, null for /tmp
     * @param network: boolean allow network access, off by default
     * @param display: boolean start a virtual display and set DISPLAY
     * @param timeout: Duration ended after it, null for no limit
     * @param memoryBytes: Long memory limit, null for none
     * @param cpuPercent: Integer CPU limit in percent of one core, 200 is two cores, null for none
     * @param swapBytes: Long swap beyond the memory limit, null or 0 for none, program gets slow instead of killed
     */
    record Job(List<String> command, List<Mount> mounts, Map<String, String> environment, String workDir,
               boolean network, boolean display, Duration timeout, Long memoryBytes, Integer cpuPercent,
               Long swapBytes) {
        /**
         * Copies the lists and map, null becomes empty
         */
        public Job {
            command = command == null ? List.of() : List.copyOf(command);
            mounts = mounts == null ? List.of() : List.copyOf(mounts);
            environment = environment == null ? Map.of() : Map.copyOf(environment);
        }

        /**
         * Job without swap
         * @param command: List program and arguments
         * @param mounts: List of mounts
         * @param environment: Map variables
         * @param workDir: String start folder
         * @param network: boolean allow network
         * @param display: boolean virtual display
         * @param timeout: Duration limit
         * @param memoryBytes: Long memory limit
         * @param cpuPercent: Integer CPU limit
         */
        public Job(List<String> command, List<Mount> mounts, Map<String, String> environment, String workDir,
                   boolean network, boolean display, Duration timeout, Long memoryBytes, Integer cpuPercent) {
            this(command, mounts, environment, workDir, network, display, timeout, memoryBytes, cpuPercent, null);
        }

        /**
         * Job with only command and folders, no network, display, timeout or limits
         * @param command: List program and arguments
         * @param mounts: List of mounts
         * @return Job
         */
        public static Job of(List<String> command, List<Mount> mounts) {
            return new Job(command, mounts, Map.of(), null, false, false, null, null, null);
        }
    }

    /**
     * Result of a job
     * @param exitCode: int exit code, 137 when killed e.g. by the memory limit
     * @param timedOut: boolean ended by the timeout
     * @param outOfMemory: boolean a program was killed at the memory limit, exit code then often differs, e.g. 143
     */
    record Result(int exitCode, boolean timedOut, boolean outOfMemory) {
        /**
         * Result without memory problem
         * @param exitCode: int exit code
         * @param timedOut: boolean ended by the timeout
         */
        public Result(int exitCode, boolean timedOut) {
            this(exitCode, timedOut, false);
        }

        /**
         * Job ended fine
         * @return true for exit code 0 without timeout or memory problem
         */
        public boolean success() {
            return exitCode == 0 && !timedOut && !outOfMemory;
        }
    }

    /**
     * What the server can do
     * @param available: boolean jobs can run at all
     * @param limits: boolean memory and CPU limits work
     * @param display: boolean virtual display can be started
     * @param overlays: boolean overlay mounts work
     * @param problems: List what is missing, in words for admins
     */
    record Status(boolean available, boolean limits, boolean display, boolean overlays, List<String> problems) {
    }

    /**
     * Checks bubblewrap, sandbox user, limits and Xvfb, cached
     * @param refresh: boolean check again
     * @return Status of the server
     */
    Status status(boolean refresh);

    /**
     * Runs the job and waits for its end, interrupting the thread ends it
     * @param job: Job to run
     * @param output: Consumer gets every stdout and stderr line, may be null
     * @return Result of the job
     * @throws IllegalArgumentException empty command, missing or reserved mounts, changes folder inside its own mount
     * @throws SandboxUnavailableException server cannot run it safely, see status
     */
    Result run(Job job, Consumer<String> output) throws IOException, InterruptedException;

    /**
     * Sandbox cannot run a job safely
     */
    class SandboxUnavailableException extends IOException {
        public SandboxUnavailableException(String message) {
            super(message);
        }
    }
}

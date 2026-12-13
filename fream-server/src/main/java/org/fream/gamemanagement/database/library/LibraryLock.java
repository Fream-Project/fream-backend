package org.fream.gamemanagement.database.library;

import org.springframework.stereotype.Component;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Scans and imports change the folders and games of libraries one at a time
 * Held around the whole transaction, taken before it starts, given back after commit
 * So a scan never sees an import folder without its game and two writers never replace each other's folder list
 */
@Component
public class LibraryLock {

    private final ReentrantLock lock = new ReentrantLock(true);

    /**
     * Runs work under the lock
     * @param work: Supplier to run
     * @return T result of the work
     */
    public <T> T call(Supplier<T> work) {
        lock.lock();
        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Runs work under the lock
     * @param work: Runnable to run
     */
    public void run(Runnable work) {
        call(() -> {
            work.run();
            return null;
        });
    }
}

package org.fream.permission;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Free role priorities for tests, the priority column is unique and all tests share one database
 */
public final class TestPriorities {

    /**
     * Next free block, far above the roles of the server and of RoleService
     */
    private static final AtomicInteger NEXT = new AtomicInteger(1_000_000);
    /**
     * Room for base + 1 up to base + 99 in one test
     */
    private static final int BLOCK = 100;

    private TestPriorities() {
    }

    /**
     * Start of a block of free priorities, base up to base + 99 are free
     * @return int first priority of the block
     */
    public static int block() {
        return NEXT.getAndAdd(BLOCK);
    }

    /**
     * Free priority directly above another one
     * @param roles: RoleRepository stored roles
     * @param priority: int priority to stay above
     * @return int lowest free priority above
     */
    public static int freeAbove(RoleRepository roles, int priority) {
        Set<Integer> used = used(roles);
        int p = priority + 1;
        while (used.contains(p)) p++;
        return p;
    }

    /**
     * Free priority directly below another one
     * @param roles: RoleRepository stored roles
     * @param priority: int priority to stay below
     * @return int highest free priority below
     */
    public static int freeBelow(RoleRepository roles, int priority) {
        Set<Integer> used = used(roles);
        int p = priority - 1;
        while (used.contains(p)) p--;
        return p;
    }

    /**
     * Helper Method: Priorities of all stored roles
     * @param roles: RoleRepository stored roles
     * @return Set of priorities
     */
    private static Set<Integer> used(RoleRepository roles) {
        return roles.findAll().stream().map(RoleEntity::getPriority).collect(Collectors.toSet());
    }
}

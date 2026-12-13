package org.fream.gamemanagement;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of TaskProgressService
 */
class TaskProgressServiceTest {

    /**
     * A task may open a page of the admin panel until it ends
     */
    @Test
    void aTaskMayOpenAPageOfTheAdminPanelUntilItEnds() {
        TaskProgressService tasks = new TaskProgressService();
        tasks.startTask("Installer: A game", "Downloading 10 %", "/plugin/installer/installer#/activity");
        tasks.startTask("Library scan", "Scanning", null);

        assertEquals(List.of("Installer: A game"), tasks.getActiveEmitters().stream().filter(n -> n.startsWith("Installer")).toList());
        assertEquals(Map.of("Installer: A game", "/plugin/installer/installer#/activity"), tasks.links());

        tasks.finishTask("Installer: A game", "Done");
        assertEquals(Map.of(), tasks.links());
        assertEquals(List.of("Library scan"), tasks.getActiveEmitters());
    }

    /**
     * Only paths inside the admin panel are links
     */
    @Test
    void onlyPathsInsideTheAdminPanelAreLinks() {
        assertTrue(TaskProgressService.validLink("/plugin/installer/installer#/activity"));
        assertTrue(TaskProgressService.validLink("/libraries"));
        assertFalse(TaskProgressService.validLink("//evil.example/x"), "another host");
        assertFalse(TaskProgressService.validLink("https://evil.example"));
        assertFalse(TaskProgressService.validLink("javascript:alert(1)"));
        assertFalse(TaskProgressService.validLink("/a\" onclick=\"x"));
        assertFalse(TaskProgressService.validLink(""));

        TaskProgressService tasks = new TaskProgressService();
        tasks.startTask("t", "running", "https://evil.example");
        assertEquals(Map.of(), tasks.links());
    }
}

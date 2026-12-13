package org.fream.architecture;

import org.fream.features.savegamesynchro.SaveGameServiceInterface;
import org.fream.features.savegamesynchro.SaveGameServiceInternal;
import org.fream.gamemanagement.TaskProgressServiceInterface;
import org.fream.gamemanagement.TaskProgressServiceInternal;
import org.fream.social.tracker.OnlineTrackerInterface;
import org.fream.social.tracker.OnlineTrackerInternal;
import org.fream.user.UserServiceInterface;
import org.fream.user.UserServiceInternal;
import org.fream.user.sso.SsoProviderServiceInterface;
import org.fream.user.sso.SsoProviderServiceInternal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What plugins rely on, every service interface of the plugin API has exactly one implementation in the server
 * So a plugin can inject it, the server internal interfaces are the same beans
 */
@SpringBootTest
@ActiveProfiles("test")
class ServiceContractTest {

    private static final Path API_SOURCES = Path.of("../fream-plugin-api/src/main/java");

    @Autowired
    private ApplicationContext context;

    /**
     * Helper Method: Service interfaces of the plugin API
     * @return List of interfaces
     */
    private static List<Class<?>> apiServiceInterfaces() throws IOException, ClassNotFoundException {
        List<Class<?>> result = new ArrayList<>();
        try (Stream<Path> files = Files.walk(API_SOURCES)) {
            for (Path file : files.filter(p -> p.getFileName().toString().matches(".*(Service|Tracker|Registry)Interface\\.java")).toList()) {
                String className = API_SOURCES.relativize(file).toString().replace('/', '.').replaceAll("\\.java$", "");
                result.add(Class.forName(className));
            }
        }
        return result;
    }

    /**
     * Every API service interface has exactly one bean
     */
    @Test
    void everyApiServiceInterfaceHasExactlyOneBean() throws Exception {
        List<Class<?>> interfaces = apiServiceInterfaces();
        assertTrue(interfaces.size() >= 25, "found only " + interfaces.size() + " interfaces: wrong path?");
        List<String> problems = new ArrayList<>();
        for (Class<?> type : interfaces) {
            assertTrue(type.isInterface(), type + " is no interface");
            Map<String, ?> beans = context.getBeansOfType(type);
            if (beans.size() != 1) {
                problems.add(type.getSimpleName() + ": " + beans.keySet());
            }
        }
        assertEquals(List.of(), problems);
    }

    /**
     * Internal interfaces are the same beans as the public ones
     */
    @Test
    void internalInterfacesAreTheSameBeansAsThePublicOnes() {
        assertSame(context.getBean(UserServiceInterface.class), context.getBean(UserServiceInternal.class));
        assertSame(context.getBean(SaveGameServiceInterface.class), context.getBean(SaveGameServiceInternal.class));
        assertSame(context.getBean(OnlineTrackerInterface.class), context.getBean(OnlineTrackerInternal.class));
        assertSame(context.getBean(SsoProviderServiceInterface.class), context.getBean(SsoProviderServiceInternal.class));
        assertSame(context.getBean(TaskProgressServiceInterface.class), context.getBean(TaskProgressServiceInternal.class));
    }
}

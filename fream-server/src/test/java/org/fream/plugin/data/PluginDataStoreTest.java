package org.fream.plugin.data;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The plugins' key-value store: isolation, limits, odd input, parallel writes
 */
@SpringBootTest
@ActiveProfiles("test")
class PluginDataStoreTest {

    @Autowired private PluginDataStores stores;
    @Autowired private PluginDataStoreService service;

    /**
     * Cleanup after each test
     */
    @AfterEach
    void clean() {
        for (String id : List.of("shop", "other", "race")) {
            service.deleteAll(id);
        }
    }

    /**
     * Put get replace delete
     */
    @Test
    void putGetReplaceDelete() {
        PluginDataStore shop = stores.forPlugin("shop");
        assertEquals(Optional.empty(), shop.get("items", "a"));
        shop.put("items", "a", "{\"price\":1}");
        shop.put("items", "a", "{\"price\":2}");
        assertEquals(Optional.of("{\"price\":2}"), shop.get("items", "a"));
        assertTrue(shop.delete("items", "a"));
        assertFalse(shop.delete("items", "a"), "already gone");
        assertEquals(Optional.empty(), shop.get("items", "a"));
    }

    /**
     * Plugins and collections are separate
     */
    @Test
    void pluginsAndCollectionsAreSeparate() {
        PluginDataStore shop = stores.forPlugin("shop");
        PluginDataStore other = stores.forPlugin("other");
        shop.put("items", "k", "shop");
        shop.put("prices", "k", "price");
        other.put("items", "k", "other");

        assertEquals(Optional.of("shop"), shop.get("items", "k"));
        assertEquals(Optional.of("other"), other.get("items", "k"));
        assertEquals(Optional.of("price"), shop.get("prices", "k"));
        assertEquals(1, shop.deleteCollection("items"));
        assertEquals(Optional.of("other"), other.get("items", "k"), "other plugin untouched");
        assertEquals(Optional.of("price"), shop.get("prices", "k"), "other collection untouched");
        assertEquals(2, service.deleteAll("shop") + service.deleteAll("other"));
    }

    /**
     * Keys and all are sorted
     */
    @Test
    void keysAndAllAreSorted() {
        PluginDataStore shop = stores.forPlugin("shop");
        for (String key : List.of("b", "a", "c", "A", "ä", "10", "9")) {
            shop.put("x", key, "v" + key);
        }
        List<String> keys = shop.keys("x");
        assertEquals(7, keys.size());
        assertEquals(new ArrayList<>(shop.all("x").keySet()), keys);
        assertEquals(Map.of(), shop.all("empty"));
        assertEquals(List.of(), shop.keys("empty"));
    }

    /**
     * Odd but valid content
     */
    @Test
    void oddButValidContent() {
        PluginDataStore shop = stores.forPlugin("shop");
        String[] values = {"", " ", "\n\t", "äöü 日本 🎮", "'; DROP TABLE plugin_data; --", "x".repeat(PluginDataStore.MAX_VALUE_CHARS)};
        for (int i = 0; i < values.length; i++) {
            shop.put("odd", "k" + i, values[i]);
            assertEquals(Optional.of(values[i]), shop.get("odd", "k" + i), "value " + i);
        }
        shop.put("odd", "key with spaces/and:slashes", "1");
        shop.put("o".repeat(100), "k".repeat(200), "max lengths");
        assertEquals(Optional.of("max lengths"), shop.get("o".repeat(100), "k".repeat(200)));
    }

    /**
     * Invalid input is refused
     */
    @Test
    void invalidInputIsRefused() {
        PluginDataStore shop = stores.forPlugin("shop");
        assertThrows(IllegalArgumentException.class, () -> shop.put("x", "k", null));
        assertThrows(IllegalArgumentException.class, () -> shop.put("x", "k", "x".repeat(PluginDataStore.MAX_VALUE_CHARS + 1)));
        for (String bad : new String[]{null, "", " x", "x ", "a\nb", "a\u0000b", "o".repeat(101)}) {
            assertThrows(IllegalArgumentException.class, () -> shop.put(bad, "k", "v"), "collection " + bad);
        }
        for (String bad : new String[]{null, "", "\t", "k".repeat(201)}) {
            assertThrows(IllegalArgumentException.class, () -> shop.get("x", bad), "key " + bad);
        }
        for (String id : new String[]{null, "", "Shop", "../x", "a", "x".repeat(41)}) {
            assertThrows(IllegalArgumentException.class, () -> stores.forPlugin(id), "id " + id);
        }
        assertEquals(List.of(), shop.keys("x"), "nothing was written");
    }

    /**
     * Parallel writes of the same key end with one entry
     */
    @Test
    void parallelWritesOfTheSameKeyEndWithOneEntry() throws Exception {
        PluginDataStore race = stores.forPlugin("race");
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            int n = i;
            results.add(pool.submit(() -> {
                start.await();
                race.put("c", "same-key", "writer " + n);
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : results) {
            // a failed write would throw here
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertEquals(List.of("same-key"), race.keys("c"));
        assertEquals(1, service.count("race"));
    }
}

package ru.teamnightmare.db;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DatabaseTest {
    private static Map<String, String> environment() {
        return new HashMap<>(Map.of(
                "JDBC_URL", "jdbc:postgresql://localhost:5432/test_db",
                "DB_USER", "test_user",
                "DB_PASSWORD", "test_password"));
    }

    @Test
    void acceptsConfigurationWithoutOpeningConnection() {
        assertDoesNotThrow(() -> Database.fromEnvironment(environment()));
    }

    @Test
    void requiresEverySetting() {
        for (String key : environment().keySet()) {
            var settings = environment();
            settings.remove(key);
            assertThrows(IllegalArgumentException.class, () -> Database.fromEnvironment(settings));
            settings.put(key, " ");
            assertThrows(IllegalArgumentException.class, () -> Database.fromEnvironment(settings));
        }
    }

    @Test
    void rejectsForeignUrlsAndUrlOverrides() {
        for (String url : new String[]{"jdbc:mysql://localhost/test", "jdbc:postgresql://localhost/test?sslmode=disable",
                "jdbc:postgresql://localhost/test#fragment"}) {
            var settings = environment();
            settings.put("JDBC_URL", url);
            assertThrows(IllegalArgumentException.class, () -> Database.fromEnvironment(settings));
        }
    }

    @Test
    void acceptsOnlyExplicitSslModes() {
        var settings = environment();
        settings.put("DB_SSLMODE", "disable");
        assertDoesNotThrow(() -> Database.fromEnvironment(settings));
        settings.put("DB_SSLMODE", "prefer");
        assertThrows(IllegalArgumentException.class, () -> Database.fromEnvironment(settings));
    }

    @Test
    void validatesInputBeforeOpeningConnection() {
        Database database = Database.fromEnvironment(environment());
        for (String number : new String[]{null, "", " ", "A B", "A\tB", "A\nB", "A B", "x".repeat(65)}) {
            assertThrows(IllegalArgumentException.class, () -> database.createOrder(number, 0, null));
        }
        assertThrows(IllegalArgumentException.class, () -> database.createOrder("A-1", -1, null));
        assertThrows(IllegalArgumentException.class, () -> database.updateOrderStatus(1, null));
        assertThrows(IllegalArgumentException.class, () -> database.updateOrderStatus(1, "UNKNOWN"));
        assertThrows(IllegalArgumentException.class, () -> database.listOrders(0, 0));
        assertThrows(IllegalArgumentException.class, () -> database.listOrders(1001, 0));
        assertThrows(IllegalArgumentException.class, () -> database.listOrders(10, -1));
    }
}

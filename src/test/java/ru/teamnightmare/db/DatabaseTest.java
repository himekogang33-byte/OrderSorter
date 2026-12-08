package ru.teamnightmare.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseTest {
    @TempDir
    Path directory;

    @Test
    void usesDefaultPathWithoutOpeningFile() {
        Database database = Database.fromEnvironment(Map.of());
        assertEquals(Path.of("data/nightmare.db").toAbsolutePath().normalize(), database.path());
    }

    @Test
    void acceptsCustomPathWithoutCreatingFile() {
        Path path = directory.resolve("Каталог с пробелами/заказы.db");
        Database database = Database.fromEnvironment(Map.of("DB_PATH", path.toString()));
        assertEquals(path.toAbsolutePath(), database.path());
        assertFalse(Files.exists(path));
    }

    @Test
    void rejectsEmptyPathAndJdbcParameters() {
        for (String path : new String[]{"", " ", "test.db?foreign_keys=off", "test.db#fragment"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> Database.fromEnvironment(Map.of("DB_PATH", path)));
        }
    }

    @Test
    void validatesInputBeforeOpeningFile() {
        Database database = Database.at(directory.resolve("not-created.db"));
        for (String number : new String[]{null, "", " ", "A B", "A\tB", "A\nB", "A B", "A\0B", "x".repeat(65)}) {
            assertThrows(IllegalArgumentException.class, () -> database.createOrder(number, 0, null));
        }
        assertThrows(IllegalArgumentException.class, () -> database.createOrder("A-1", -1, null));
        assertThrows(IllegalArgumentException.class, () -> database.updateOrderStatus(1, null));
        assertThrows(IllegalArgumentException.class, () -> database.updateOrderStatus(1, "UNKNOWN"));
        assertThrows(IllegalArgumentException.class, () -> database.listOrders(0, 0));
        assertThrows(IllegalArgumentException.class, () -> database.listOrders(1001, 0));
        assertThrows(IllegalArgumentException.class, () -> database.listOrders(10, -1));
        assertFalse(Files.exists(database.path()));
    }
}

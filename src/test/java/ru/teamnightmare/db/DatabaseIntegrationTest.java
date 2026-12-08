package ru.teamnightmare.db;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** Каждый тест использует свой временный файл, не затрагивая пользовательскую базу. */
class DatabaseIntegrationTest {
    @TempDir
    Path directory;
    private Database database;

    @BeforeEach
    void initialize() throws SQLException {
        database = Database.at(directory.resolve("Каталог с пробелами/тест.db"));
        database.initialize();
    }

    @Test
    void createsReadsUpdatesAndDeletesOrders() throws Exception {
        Order created = database.createOrder("Тест-'001", 12345, null);
        assertEquals("Тест-'001", created.orderNumber());
        assertEquals(12345, created.amountKopecks());
        assertEquals("NEW", created.statusCode());
        assertNull(created.batchId());
        assertNotNull(created.createdAt());
        assertEquals(created, database.findOrder(created.orderId()).orElseThrow());
        assertEquals(created, database.listOrders(10, 0).getFirst());

        // Старая дата устраняет зависимость теста от точности часов SQLite.
        execute("UPDATE orders SET updated_at = '2000-01-01T00:00:00.000Z'");
        assertTrue(database.updateOrderStatus(created.orderId(), "PAID"));
        Order updated = database.findOrder(created.orderId()).orElseThrow();
        assertEquals("PAID", updated.statusCode());
        assertEquals(created.createdAt(), updated.createdAt());
        assertTrue(updated.updatedAt().isAfter(OffsetDateTime.parse("2000-01-01T00:00:00Z")));
        assertTrue(database.deleteOrder(created.orderId()));
        assertTrue(database.findOrder(created.orderId()).isEmpty());
        assertFalse(database.updateOrderStatus(created.orderId(), "DONE"));
        assertFalse(database.deleteOrder(created.orderId()));
    }

    @Test
    void allowsDuplicateNumbersAndPaginates() throws Exception {
        Order first = database.createOrder("Одинаковый", 0, null);
        Order second = database.createOrder("Одинаковый", Long.MAX_VALUE, null);
        assertNotEquals(first.orderId(), second.orderId());
        assertEquals(Long.MAX_VALUE, second.amountKopecks());
        assertEquals(second, database.listOrders(1, 1).getFirst());
        assertTrue(database.listOrders(1, 2).isEmpty());
        assertEquals("😀".repeat(64), database.createOrder("😀".repeat(64), 0, null).orderNumber());
    }

    @Test
    void repeatedInitializationPreservesDataAndSeeds() throws Exception {
        Order created = database.createOrder("Сохранить", 1, null);
        database.initialize();
        Database reopened = Database.at(database.path());
        reopened.initialize();
        assertEquals(created, reopened.findOrder(created.orderId()).orElseThrow());
        assertEquals(5, scalar("SELECT count(*) FROM order_status"));
        assertEquals(3, scalar("SELECT count(*) FROM data_source"));
        assertEquals(4, scalar("SELECT count(*) FROM sort_strategy"));
        assertEquals(3, scalar("SELECT count(*) FROM comparator"));
        assertEquals(1, scalar("PRAGMA user_version"));
    }

    @Test
    void enablesForeignKeysAndTimeoutOnEveryConnection() throws Exception {
        for (int i = 0; i < 2; i++) {
            assertEquals(1, scalar("PRAGMA foreign_keys"));
            assertEquals(5000, scalar("PRAGMA busy_timeout"));
        }
        assertThrows(SQLException.class, () -> database.createOrder("Нет-пакета", 1, 999L));
    }

    @Test
    void rejectsInvalidDataEvenThroughRawSql() throws Exception {
        for (String sql : new String[]{
                "INSERT INTO orders(order_number, amount_kopecks) VALUES ('A', -1)",
                "INSERT INTO orders(order_number, amount_kopecks) VALUES ('A', 1.5)",
                "INSERT INTO orders(order_number, amount_kopecks) VALUES ('A B', 1)",
                "INSERT INTO orders(order_number, amount_kopecks) VALUES ('A' || char(160) || 'B', 1)",
                "INSERT INTO orders(order_number, amount_kopecks) VALUES (NULL, 1)",
                "INSERT INTO orders(order_number, amount_kopecks, status_code) VALUES ('A', 1, 'OTHER')",
                "INSERT INTO import_batch(source_code) VALUES ('FILE')",
                "INSERT INTO import_batch(source_code, requested_count) VALUES ('MANUAL', 0)",
                "UPDATE order_status SET is_final = 2 WHERE status_code = 'NEW'"}) {
            assertThrows(SQLException.class, () -> execute(sql), sql);
        }
        database.createOrder("Есть-заказ", 0, null);
        assertThrows(SQLException.class, () -> execute("DELETE FROM order_status WHERE status_code = 'NEW'"));
    }

    @Test
    void setsNullAndCascadesOnDeletion() throws Exception {
        long batch = scalar("INSERT INTO import_batch(source_code) VALUES ('MANUAL') RETURNING batch_id");
        Order order = database.createOrder("Связанный", 100, batch);
        assertEquals(Long.valueOf(batch), order.batchId());
        long run = scalar("INSERT INTO sort_run(batch_id, strategy_code, comparator_code, input_count) " +
                "VALUES (" + batch + ", 'BUBBLE', 'NUMBER', 1) RETURNING run_id");
        execute("INSERT INTO sort_run_item VALUES (" + run + ", 1, " + order.orderId() + ")");
        assertThrows(SQLException.class, () -> execute(
                "INSERT INTO sort_run_item VALUES (" + run + ", 2, " + order.orderId() + ")"));
        execute("DELETE FROM import_batch WHERE batch_id = " + batch);
        assertNull(database.findOrder(order.orderId()).orElseThrow().batchId());
        assertEquals(1, scalar("SELECT batch_id IS NULL FROM sort_run WHERE run_id = " + run));
        database.deleteOrder(order.orderId());
        assertEquals(0, scalar("SELECT count(*) FROM sort_run_item"));
        Order another = database.createOrder("Ещё", 0, null);
        execute("INSERT INTO sort_run_item VALUES (" + run + ", 1, " + another.orderId() + ")");
        execute("DELETE FROM sort_run WHERE run_id = " + run);
        assertEquals(0, scalar("SELECT count(*) FROM sort_run_item"));
        assertTrue(database.findOrder(another.orderId()).isPresent());
    }

    @Test
    void validatesRunDatesAndCounts() throws Exception {
        String insert = "INSERT INTO sort_run(strategy_code, comparator_code, input_count, started_at, finished_at) " +
                "VALUES ('BUBBLE', 'NUMBER', 0, '2026-01-01T10:00:00.000Z', ";
        assertThrows(SQLException.class, () -> execute(insert + "'2026-01-01T09:59:59.999Z')"));
        assertThrows(SQLException.class, () -> execute(insert + "'не-дата')"));
        // Проверяем сравнение моментов времени, а не лексикографическое сравнение строк.
        execute(insert + "'2026-01-01T12:00:00.000+02:00')");
        assertThrows(SQLException.class, () -> execute("UPDATE sort_run SET duration_ms = -1"));
        assertThrows(SQLException.class, () -> execute("UPDATE sort_run SET input_count = 2147483648"));
    }

    @Test
    void rollsBackTransactions() throws Exception {
        try (var connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement(
                    "INSERT INTO orders(order_number, amount_kopecks) VALUES (?, ?)")) {
                statement.setString(1, "Откат");
                statement.setLong(2, 100);
                statement.executeUpdate();
            }
            connection.rollback();
        }
        assertTrue(database.listOrders(10, 0).isEmpty());
    }

    @Test
    void refusesUnknownSchemaVersionWithoutChangingData() throws Exception {
        Order order = database.createOrder("Версия", 0, null);
        execute("PRAGMA user_version = 2");
        assertThrows(SQLException.class, database::initialize);
        assertEquals(2, scalar("PRAGMA user_version"));
        assertEquals(order, database.findOrder(order.orderId()).orElseThrow());
    }

    @Test
    void rollsBackPartiallyCreatedSchema() throws Exception {
        database = Database.at(directory.resolve("conflict.db"));
        execute("CREATE TABLE orders (example TEXT)");
        assertThrows(SQLException.class, database::initialize);
        assertEquals(0, scalar("PRAGMA user_version"));
        assertEquals(0, scalar("SELECT count(*) FROM sqlite_schema WHERE name = 'order_status'"));
        assertEquals(1, scalar("SELECT count(*) FROM sqlite_schema WHERE name = 'orders'"));
    }

    private void execute(String sql) throws SQLException {
        try (var connection = database.openConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private long scalar(String sql) throws SQLException {
        try (var connection = database.openConnection(); var statement = connection.createStatement();
             var result = statement.executeQuery(sql)) {
            assertTrue(result.next());
            return result.getLong(1);
        }
    }
}

package ru.teamnightmare.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Запускать только в отдельной тестовой базе с уже установленной схемой. */
@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
class DatabaseIntegrationTest {
    @Test
    void createsReadsUpdatesAndDeletesOrders() throws Exception {
        Database database = Database.fromEnvironment();
        List<Long> createdIds = new ArrayList<>();
        String number = "Тест-'" + UUID.randomUUID();
        try {
            Order created = database.createOrder(number, 12345, null);
            createdIds.add(created.orderId());
            assertEquals(number, created.orderNumber());
            assertEquals(12345, created.amountKopecks());
            assertEquals("NEW", created.statusCode());
            assertNull(created.batchId());
            assertNotNull(created.createdAt());
            assertNotNull(created.updatedAt());
            assertEquals(created, database.findOrder(created.orderId()).orElseThrow());

            // По исходной схеме одинаковые номера допустимы.
            Order duplicate = database.createOrder(number, 0, null);
            createdIds.add(duplicate.orderId());
            assertNotEquals(created.orderId(), duplicate.orderId());

            assertTrue(database.updateOrderStatus(created.orderId(), "PAID"));
            Order updated = database.findOrder(created.orderId()).orElseThrow();
            assertEquals("PAID", updated.statusCode());
            assertEquals(created.createdAt(), updated.createdAt());
            assertTrue(updated.updatedAt().isAfter(created.updatedAt()));
            assertTrue(database.listOrders(10, 0).size() <= 10);

            assertTrue(database.deleteOrder(created.orderId()));
            assertTrue(database.findOrder(created.orderId()).isEmpty());
            assertFalse(database.updateOrderStatus(created.orderId(), "DONE"));
            assertFalse(database.deleteOrder(created.orderId()));
        } finally {
            for (long id : createdIds) {
                database.deleteOrder(id);
            }
        }
    }
}

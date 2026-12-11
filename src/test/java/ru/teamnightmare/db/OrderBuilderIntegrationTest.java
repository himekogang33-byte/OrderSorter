package ru.teamnightmare.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.teamnightmare.source.GeneratedOrderData;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OrderBuilderIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldSaveBuiltOrderToDatabaseAndLoadSameOrder() throws Exception {
        Database database = initializedDatabase("builder.db");
        OrderBuilder.OrderData orderData = new OrderBuilder()
                .orderNumber("ORDER-001")
                .amountKopecks(150000L)
                .batchId(null)
                .build();

        Order savedOrder = database.createOrder(
                orderData.orderNumber(), orderData.amountKopecks(), orderData.batchId());
        Order loadedOrder = database.findOrder(savedOrder.orderId())
                .orElseThrow(() -> new AssertionError("Заказ не найден в базе"));

        assertEquals(savedOrder, loadedOrder);
        assertEquals("ORDER-001", loadedOrder.orderNumber());
        assertEquals("NEW", loadedOrder.statusCode());
        assertEquals(150000L, loadedOrder.amountKopecks());
        assertNull(loadedOrder.batchId());
        assertNotNull(loadedOrder.createdAt());
        assertNotNull(loadedOrder.updatedAt());
    }

    @Test
    void shouldSaveBuiltOrderWithExistingBatchId() throws Exception {
        Database database = initializedDatabase("existing-batch.db");
        Order batchOrder = database.createRandomBatch(List.of(new GeneratedOrderData("NEW", 10L))).getFirst();

        OrderBuilder.OrderData orderData = new OrderBuilder()
                .orderNumber("ORDER-WITH-BATCH")
                .amountKopecks(2500L)
                .batchId(batchOrder.batchId())
                .build();

        Order savedOrder = database.createOrder(
                orderData.orderNumber(), orderData.amountKopecks(), orderData.batchId());
        Order loadedOrder = database.findOrder(savedOrder.orderId()).orElseThrow();

        assertEquals(savedOrder, loadedOrder);
        assertEquals(batchOrder.batchId(), loadedOrder.batchId());
    }

    @Test
    void shouldRejectOrderWithNonexistentBatchIdByForeignKey() throws Exception {
        Database database = initializedDatabase("missing-batch.db");
        OrderBuilder.OrderData orderData = new OrderBuilder()
                .orderNumber("ORDER-MISSING-BATCH")
                .amountKopecks(2500L)
                .batchId(Long.MAX_VALUE)
                .build();

        assertThrows(SQLException.class, () -> database.createOrder(
                orderData.orderNumber(), orderData.amountKopecks(), orderData.batchId()));
    }

    @Test
    void shouldCreateAutomaticOrderWithDatabaseGeneratedNumber() throws Exception {
        Database database = initializedDatabase("automatic-order.db");

        Order automaticOrder = database.createRandomBatch(
                List.of(new GeneratedOrderData("PAID", 9876L))).getFirst();
        Order loadedOrder = database.findOrder(automaticOrder.orderId()).orElseThrow();

        assertEquals(automaticOrder, loadedOrder);
        assertTrue(loadedOrder.orderNumber().matches("AUTO-[0-9]{12,19}"));
        assertEquals("PAID", loadedOrder.statusCode());
        assertEquals(9876L, loadedOrder.amountKopecks());
        assertNotNull(loadedOrder.batchId());
    }

    private Database initializedDatabase(String fileName) throws Exception {
        Database database = Database.at(tempDir.resolve(fileName));
        database.initialize();
        return database;
    }
}

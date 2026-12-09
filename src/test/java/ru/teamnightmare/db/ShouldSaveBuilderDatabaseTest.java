package ru.teamnightmare.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ShouldSaveBuilderDatabaseTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldSaveBuiltOrderToDatabase() throws Exception {

        // 1. Создаём временную базу данных
        Database database = Database.at(tempDir.resolve("test.db"));

        // 2. Создаём таблицы
        database.initialize();

        // 3. Собираем заказ через Builder
        OrderBuilder.OrderData orderData = new OrderBuilder()
                .orderNumber("ORDER-001")
                .amountKopecks(150000L)
                .batchId(null)
                .build();

        // 4. Сохраняем заказ в SQLite
        Order savedOrder = database.createOrder(
                orderData.orderNumber(),
                orderData.amountKopecks(),
                orderData.batchId()
        );

        // 5. Получаем заказ повторно из базы
        Order loadedOrder = database.findOrder(savedOrder.orderId())
                .orElseThrow(() -> new AssertionError("Заказ не найден в базе"));

        // 6. Проверяем данные, прочитанные из базы
        assertEquals(savedOrder.orderId(), loadedOrder.orderId());
        assertEquals("ORDER-001", loadedOrder.orderNumber());
        assertEquals(150000L, loadedOrder.amountKopecks());
        assertEquals("NEW", loadedOrder.statusCode());
        assertNull(loadedOrder.batchId());
        assertNotNull(loadedOrder.createdAt());
        assertNotNull(loadedOrder.updatedAt());
    }
}

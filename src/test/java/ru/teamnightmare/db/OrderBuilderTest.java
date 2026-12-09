package ru.teamnightmare.db;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OrderBuilderTest {

    @Test
    void shouldBuildValidOrder() {

        OrderBuilder.OrderData order = new OrderBuilder()
                .orderNumber("ORDER-001")
                .amountKopecks(150000L)
                .batchId(null)
                .build();

        assertEquals("ORDER-001", order.orderNumber());
        assertEquals(150000L, order.amountKopecks());
        assertNull(order.batchId());
    }

    @Test
    void shouldRejectEmptyOrderNumber() {

        assertThrows(IllegalArgumentException.class, () ->
                new OrderBuilder()
                        .orderNumber("")
                        .amountKopecks(1000L)
                        .build()
        );
    }

    @Test
    void shouldRejectNegativeAmount() {

        assertThrows(IllegalArgumentException.class, () ->
                new OrderBuilder()
                        .orderNumber("ORDER-002")
                        .amountKopecks(-100L)
                        .build()
        );
    }

    @Test
    void shouldRejectInvalidBatchId() {

        assertThrows(IllegalArgumentException.class, () ->
                new OrderBuilder()
                        .orderNumber("ORDER-003")
                        .amountKopecks(1000L)
                        .batchId(0L)
                        .build()
        );
    }
}
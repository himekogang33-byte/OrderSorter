package ru.teamnightmare.db;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OrderBuilderTest {

    @Test
    void shouldBuildValidOrderWithoutBatch() {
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
    void shouldBuildOrderWithPositiveBatchId() {
        OrderBuilder.OrderData order = new OrderBuilder()
                .orderNumber("ORDER-002")
                .amountKopecks(1000L)
                .batchId(42L)
                .build();

        assertEquals(42L, order.batchId());
    }

    @Test
    void shouldAcceptZeroAmount() {
        assertEquals(0L, new OrderBuilder()
                .orderNumber("ORDER-003")
                .amountKopecks(0L)
                .build().amountKopecks());
    }

    @Test
    void shouldAcceptMaximumLongAmount() {
        assertEquals(Long.MAX_VALUE, new OrderBuilder()
                .orderNumber("ORDER-004")
                .amountKopecks(Long.MAX_VALUE)
                .build().amountKopecks());
    }

    @Test
    void shouldAcceptCyrillicOrderNumber() {
        assertEquals("ЗАКАЗ-001", new OrderBuilder()
                .orderNumber("ЗАКАЗ-001")
                .amountKopecks(1L)
                .build().orderNumber());
    }

    @Test
    void shouldAccept64UnicodeCodePoints() {
        String number = "😀".repeat(64);
        assertEquals(number, new OrderBuilder()
                .orderNumber(number)
                .amountKopecks(1L)
                .build().orderNumber());
    }

    @Test
    void shouldReject65UnicodeCodePoints() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("😀".repeat(65))
                .amountKopecks(1L)
                .build());
    }

    @Test
    void shouldRejectMissingOrderNumber() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .amountKopecks(1L)
                .build());
    }

    @Test
    void shouldRejectNullOrderNumberInDirectConstructor() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder.OrderData(null, 1L, null));
    }

    @Test
    void shouldRejectEmptyOrderNumber() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("")
                .amountKopecks(1L)
                .build());
    }

    @Test
    void shouldRejectWhitespaceOrderNumber() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("   ")
                .amountKopecks(1L)
                .build());
    }

    @Test
    void shouldRejectOrderNumberWithWhitespaceInside() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("ORDER 001")
                .amountKopecks(1L)
                .build());
    }

    @Test
    void shouldRejectOrderNumberWithNullCharacter() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("ORDER" + '\0' + "001")
                .amountKopecks(1L)
                .build());
    }

    @Test
    void shouldRejectReservedAutoPrefix() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("AUTO-000000000001")
                .amountKopecks(1L)
                .build());
    }

    @Test
    void shouldRejectNegativeAmount() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("ORDER-005")
                .amountKopecks(-1L)
                .build());
    }

    @Test
    void shouldRejectMissingAmount() {
        assertThrows(IllegalStateException.class, () -> new OrderBuilder()
                .orderNumber("ORDER-006")
                .build());
    }

    @Test
    void shouldRejectZeroBatchId() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("ORDER-007")
                .amountKopecks(1L)
                .batchId(0L)
                .build());
    }

    @Test
    void shouldRejectNegativeBatchId() {
        assertThrows(IllegalArgumentException.class, () -> new OrderBuilder()
                .orderNumber("ORDER-008")
                .amountKopecks(1L)
                .batchId(-1L)
                .build());
    }

    @Test
    void shouldRejectInvalidDataInDirectConstructor() {
        assertThrows(IllegalArgumentException.class,
                () -> new OrderBuilder.OrderData("AUTO-1", -100L, 0L));
    }
}

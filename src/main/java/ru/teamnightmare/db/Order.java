package ru.teamnightmare.db;

import java.time.OffsetDateTime;

/** Строка orders. Сумма — в копейках; даты из SQLite преобразуются из текста UTC. */
public record Order(
        long orderId,
        String orderNumber,
        String statusCode,
        long amountKopecks,
        Long batchId,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}

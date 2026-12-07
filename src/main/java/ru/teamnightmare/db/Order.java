package ru.teamnightmare.db;

import java.time.OffsetDateTime;

/** Строка таблицы orders. Сумма хранится в копейках, время — с часовым поясом. */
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

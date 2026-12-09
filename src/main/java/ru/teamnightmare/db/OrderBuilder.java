package ru.teamnightmare.db;

/**
 * Builder для подготовки нового заказа.
 * Builder — строитель объекта.
 */
public class OrderBuilder {

    private String orderNumber;
    private long amountKopecks;
    private Long batchId;

    public OrderBuilder orderNumber(String orderNumber) {
        this.orderNumber = orderNumber;
        return this;
    }

    public OrderBuilder amountKopecks(long amountKopecks) {
        this.amountKopecks = amountKopecks;
        return this;
    }

    public OrderBuilder batchId(Long batchId) {
        this.batchId = batchId;
        return this;
    }

    public OrderData build() {

        if (orderNumber == null || orderNumber.isBlank()) {
            throw new IllegalArgumentException(
                    "Номер заказа не может быть пустым"
            );
        }

        if (orderNumber.indexOf('\0') >= 0
                || orderNumber.codePointCount(0, orderNumber.length()) > 64
                || orderNumber.codePoints().anyMatch(
                c -> Character.isWhitespace(c)
                        || Character.isSpaceChar(c))) {
            throw new IllegalArgumentException(
                    "Номер заказа должен содержать от 1 до 64 символов без пробелов"
            );
        }

        if (amountKopecks < 0) {
            throw new IllegalArgumentException(
                    "Сумма заказа не может быть отрицательной"
            );
        }

        if (batchId != null && batchId <= 0) {
            throw new IllegalArgumentException(
                    "ID пакета должен быть положительным"
            );
        }

        return new OrderData(
                orderNumber,
                amountKopecks,
                batchId
        );
    }

    /**
     * Данные нового заказа до сохранения в БД.
     */
    public record OrderData(
            String orderNumber,
            long amountKopecks,
            Long batchId
    ) {
    }
}



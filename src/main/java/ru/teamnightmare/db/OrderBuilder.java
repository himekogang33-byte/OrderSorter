package ru.teamnightmare.db;

import ru.teamnightmare.validation.OrderValidator;

/** Собирает проверенные данные нового заказа для передачи в Database. */
public class OrderBuilder {

    private String orderNumber;
    private Long amountKopecks;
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
        if (amountKopecks == null) {
            throw new IllegalStateException("Сумма заказа не задана");
        }
        return new OrderData(orderNumber, amountKopecks, batchId);
    }

    /** Данные нового заказа до сохранения в БД. Статус при INSERT устанавливает Database: NEW. */
    public record OrderData(String orderNumber, long amountKopecks, Long batchId) {
        public OrderData {
            OrderValidator.validateInputNumber(orderNumber);
            OrderValidator.validateAmount(amountKopecks);
            OrderValidator.validateBatchId(batchId);
        }
    }
}

package ru.teamnightmare.db;

import java.sql.SQLException;

/** Безопасная проверка подключения: только чтение, без создания или удаления данных. */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        try {
            Database database = Database.fromEnvironment();
            var orders = database.listOrders(10, 0);
            System.out.println("Подключение успешно. Получено заказов: " + orders.size());
            orders.forEach(order -> System.out.printf(
                    "ID: %d; номер: %s; статус: %s; сумма: %d коп.%n",
                    order.orderId(), order.orderNumber(), order.statusCode(), order.amountKopecks()));
        } catch (IllegalArgumentException exception) {
            System.err.println("Ошибка настройки: " + exception.getMessage());
            System.exit(1);
        } catch (SQLException exception) {
            // Не печатаем URL, пароль и полный текст ошибки сервера: они могут содержать данные.
            System.err.println("Ошибка PostgreSQL. SQLSTATE: " + exception.getSQLState());
            System.err.println("Проверьте адрес, доступ к серверу, сертификат, пароль и наличие схемы. См. ReadMe.md.");
            System.exit(1);
        }
    }
}

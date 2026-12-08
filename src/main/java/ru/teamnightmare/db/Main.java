package ru.teamnightmare.db;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

/** Создаёт локальную базу при первом запуске, затем читает заказы без добавления примеров. */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        // Одинаковая кодировка русских сообщений в IDE и при перенаправлении вывода в Windows.
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
        try {
            Database database = Database.fromEnvironment();
            database.initialize();
            var orders = database.listOrders(10, 0);
            System.out.println("Файл SQLite: " + database.path());
            System.out.println("Подключение успешно. Получено заказов: " + orders.size());
            orders.forEach(order -> System.out.printf(
                    "ID: %d; номер: %s; статус: %s; сумма: %d коп.%n",
                    order.orderId(), order.orderNumber(), order.statusCode(), order.amountKopecks()));
        } catch (IllegalArgumentException exception) {
            System.err.println("Ошибка настройки: " + exception.getMessage());
            System.exit(1);
        } catch (SQLException exception) {
            // Полный текст исключения может содержать пользовательские данные.
            System.err.println("Ошибка SQLite. Код: " + exception.getErrorCode());
            System.err.println("Проверьте путь, права на каталог, блокировку файла и версию схемы. См. ReadMe.md.");
            System.exit(1);
        }
    }
}

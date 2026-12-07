package ru.teamnightmare.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/** Простой JDBC-коннектор. Каждый метод открывает и закрывает собственное соединение. */
public final class Database {
    private static final String COLUMNS =
            "order_id, order_number, status_code, amount_kopecks, batch_id, created_at, updated_at";
    private static final Set<String> STATUSES = Set.of("NEW", "PAID", "SHIPPED", "DONE", "CANCELLED");

    private final String url;
    private final Properties properties;

    private Database(String url, String user, String password, String sslMode) {
        this.url = url;
        this.properties = new Properties();
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("sslmode", sslMode);
        properties.setProperty("connectTimeout", "10");
        properties.setProperty("socketTimeout", "30");
        properties.setProperty("ApplicationName", "java-jdbc-example");
    }

    public static Database fromEnvironment() {
        return fromEnvironment(System.getenv());
    }

    // Отдельный метод позволяет проверять настройки без настоящего сервера.
    static Database fromEnvironment(Map<String, String> environment) {
        String url = required(environment, "JDBC_URL");
        // Параметры URL имеют приоритет над Properties. Запрещаем их, чтобы настройки
        // TLS, пароль и таймауты нельзя было случайно переопределить в строке адреса.
        if (!url.startsWith("jdbc:postgresql://") || url.contains("?") || url.contains("#")) {
            throw new IllegalArgumentException(
                    "JDBC_URL должен иметь вид jdbc:postgresql://хост:5432/база без параметров и фрагмента");
        }
        String sslMode = environment.getOrDefault("DB_SSLMODE", "verify-full");
        if (!Set.of("verify-full", "disable").contains(sslMode)) {
            throw new IllegalArgumentException("DB_SSLMODE: допустимы verify-full или disable");
        }
        return new Database(url, required(environment, "DB_USER"),
                required(environment, "DB_PASSWORD"), sslMode);
    }

    /** Вызывающий код обязан закрыть полученное соединение через try-with-resources. */
    public Connection openConnection() throws SQLException {
        return DriverManager.getConnection(url, properties);
    }

    /** Создаёт заказ со статусом NEW; batchId может быть null. Возвращает строку из БД. */
    public Order createOrder(String orderNumber, long amountKopecks, Long batchId) throws SQLException {
        if (orderNumber == null || orderNumber.isBlank()
                || orderNumber.codePointCount(0, orderNumber.length()) > 64
                || orderNumber.codePoints().anyMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))) {
            throw new IllegalArgumentException("Номер заказа: от 1 до 64 символов без пробельных символов");
        }
        if (amountKopecks < 0) {
            throw new IllegalArgumentException("Сумма в копейках не может быть отрицательной");
        }
        String sql = "INSERT INTO orders (order_number, amount_kopecks, batch_id) VALUES (?, ?, ?) RETURNING " + COLUMNS;
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, orderNumber);
            statement.setLong(2, amountKopecks);
            if (batchId == null) {
                statement.setNull(3, Types.BIGINT);
            } else {
                statement.setLong(3, batchId);
            }
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("База не вернула созданный заказ");
                }
                return readOrder(result);
            }
        }
    }

    /** Пустой Optional означает, что заказа с таким ID нет. */
    public Optional<Order> findOrder(long orderId) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM orders WHERE order_id = ?";
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, orderId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readOrder(result)) : Optional.empty();
            }
        }
    }

    /** Читает страницу заказов в стабильном порядке, не загружая всю таблицу. */
    public List<Order> listOrders(int limit, int offset) throws SQLException {
        if (limit < 1 || limit > 1000 || offset < 0) {
            throw new IllegalArgumentException("Размер страницы: 1–1000; смещение: не меньше 0");
        }
        String sql = "SELECT " + COLUMNS + " FROM orders ORDER BY order_id LIMIT ? OFFSET ?";
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            statement.setInt(2, offset);
            try (ResultSet result = statement.executeQuery()) {
                List<Order> orders = new ArrayList<>();
                while (result.next()) {
                    orders.add(readOrder(result));
                }
                return List.copyOf(orders);
            }
        }
    }

    /** Возвращает false, если заказ не найден. Переходы между статусами здесь не ограничены. */
    public boolean updateOrderStatus(long orderId, String statusCode) throws SQLException {
        if (statusCode == null || !STATUSES.contains(statusCode)) {
            throw new IllegalArgumentException("Неизвестный код статуса заказа");
        }
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE orders SET status_code = ? WHERE order_id = ?")) {
            statement.setString(1, statusCode);
            statement.setLong(2, orderId);
            return statement.executeUpdate() == 1;
        }
    }

    /** Физически удаляет заказ и связанные sort_run_item согласно ON DELETE CASCADE. */
    public boolean deleteOrder(long orderId) throws SQLException {
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM orders WHERE order_id = ?")) {
            statement.setLong(1, orderId);
            return statement.executeUpdate() == 1;
        }
    }

    private static Order readOrder(ResultSet result) throws SQLException {
        return new Order(result.getLong("order_id"), result.getString("order_number"),
                result.getString("status_code"), result.getLong("amount_kopecks"),
                result.getObject("batch_id", Long.class),
                result.getObject("created_at", OffsetDateTime.class),
                result.getObject("updated_at", OffsetDateTime.class));
    }

    private static String required(Map<String, String> environment, String key) {
        String value = environment.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Не задана переменная окружения " + key);
        }
        return value;
    }
}

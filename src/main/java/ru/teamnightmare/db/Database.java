package ru.teamnightmare.db;

import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
import java.util.Set;

/** Простой JDBC-коннектор. Каждый метод открывает и закрывает собственное соединение. */
public final class Database {
    private static final String COLUMNS =
            "order_id, order_number, status_code, amount_kopecks, batch_id, created_at, updated_at";
    private static final Set<String> STATUSES = Set.of("NEW", "PAID", "SHIPPED", "DONE", "CANCELLED");

    private final Path path;

    private Database(Path path) {
        this.path = path.toAbsolutePath().normalize();
        if (this.path.toString().contains("?") || this.path.toString().contains("#")) {
            throw new IllegalArgumentException("Путь к базе не должен содержать ? или #");
        }
    }

    /** Создаёт коннектор для файловой SQLite-базы, пока не открывая её. */
    public static Database at(Path path) {
        return new Database(java.util.Objects.requireNonNull(path, "Путь к базе обязателен"));
    }

    public static Database fromEnvironment() {
        return fromEnvironment(System.getenv());
    }

    static Database fromEnvironment(Map<String, String> environment) {
        String value = environment.getOrDefault("DB_PATH", "data/nightmare.db");
        if (value.isBlank()) {
            throw new IllegalArgumentException("DB_PATH не должен быть пустым");
        }
        return at(Path.of(value));
    }

    public Path path() {
        return path;
    }

    /** Вызывающий код обязан закрыть полученное соединение через try-with-resources. */
    public Connection openConnection() throws SQLException {
        try {
            Files.createDirectories(path.getParent());
        } catch (IOException exception) {
            throw new SQLException("Не удалось создать каталог базы данных", exception);
        }
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);
        return DriverManager.getConnection("jdbc:sqlite:" + path, config.toProperties());
    }

    /** Создаёт схему и справочники один раз. Повторный вызов сохраняет данные. */
    public void initialize() throws SQLException {
        try (Connection connection = openConnection();
             var statement = connection.createStatement()) {
            // Блокировка писателя до чтения версии защищает от одновременной инициализации.
            statement.execute("BEGIN IMMEDIATE");
            try {
                int version;
                try (var result = statement.executeQuery("PRAGMA user_version")) {
                    if (!result.next()) {
                        throw new SQLException("Не удалось прочитать версию схемы SQLite");
                    }
                    version = result.getInt(1);
                }
                if (version == 0) {
                    String schema;
                    try (var input = Database.class.getResourceAsStream("/db/001_schema.sql")) {
                        if (input == null) {
                            throw new SQLException("Не найден ресурс схемы. Выполните mvn compile");
                        }
                        schema = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                    } catch (IOException exception) {
                        throw new SQLException("Не удалось прочитать схему SQLite", exception);
                    }
                    // Xerial executeUpdate выполняет весь SQL-скрипт, включая тело триггера.
                    statement.executeUpdate(schema);
                    statement.execute("PRAGMA user_version = 1");
                } else if (version != 1) {
                    throw new SQLException("Неподдерживаемая версия схемы SQLite: " + version);
                }
                statement.execute("COMMIT");
            } catch (SQLException | RuntimeException exception) {
                try {
                    statement.execute("ROLLBACK");
                } catch (SQLException rollbackError) {
                    exception.addSuppressed(rollbackError);
                }
                throw exception;
            }
        }
    }

    /** Создаёт заказ со статусом NEW; batchId может быть null. Возвращает строку из БД. */
    public Order createOrder(String orderNumber, long amountKopecks, Long batchId) throws SQLException {
        if (orderNumber == null || orderNumber.isBlank() || orderNumber.indexOf('\0') >= 0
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
        long batchId = result.getLong("batch_id");
        Long nullableBatchId = result.wasNull() ? null : batchId;
        return new Order(result.getLong("order_id"), result.getString("order_number"),
                result.getString("status_code"), result.getLong("amount_kopecks"), nullableBatchId,
                OffsetDateTime.parse(result.getString("created_at")),
                OffsetDateTime.parse(result.getString("updated_at")));
    }
}

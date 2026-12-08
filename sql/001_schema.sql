-- SQLite 3.37+. Этот файл также включается Maven в ресурсы приложения.
-- Database.initialize() выполняет его целиком внутри транзакции и задаёт user_version = 1.
-- При ручном запуске: включить PRAGMA foreign_keys = ON до начала транзакции.

CREATE TABLE order_status (
    status_code TEXT PRIMARY KEY NOT NULL CHECK (status_code IN ('NEW', 'PAID', 'SHIPPED', 'DONE', 'CANCELLED')),
    name TEXT NOT NULL,
    sort_order INTEGER NOT NULL UNIQUE CHECK (sort_order IN (10, 20, 30, 40, 50)),
    is_final INTEGER NOT NULL DEFAULT 0 CHECK (is_final IN (0, 1)),
    description TEXT
) STRICT;

CREATE TABLE data_source (
    source_code TEXT PRIMARY KEY NOT NULL CHECK (source_code IN ('FILE', 'RANDOM', 'MANUAL')),
    name TEXT NOT NULL,
    class_name TEXT NOT NULL,
    description TEXT
) STRICT;

CREATE TABLE import_batch (
    batch_id INTEGER PRIMARY KEY AUTOINCREMENT,
    source_code TEXT NOT NULL REFERENCES data_source(source_code),
    file_name TEXT,
    requested_count INTEGER CHECK (requested_count BETWEEN 1 AND 2147483647),
    loaded_count INTEGER NOT NULL DEFAULT 0 CHECK (loaded_count BETWEEN 0 AND 2147483647),
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    CHECK (source_code <> 'FILE' OR file_name IS NOT NULL)
) STRICT;

CREATE TABLE orders (
    order_id INTEGER PRIMARY KEY AUTOINCREMENT,
    order_number TEXT NOT NULL CHECK (
        length(order_number) BETWEEN 1 AND 64
        AND instr(order_number, char(0)) = 0
        -- Пробельные символы: тот же набор, что Character.isWhitespace/isSpaceChar в Java.
        AND order_number NOT GLOB ('*[' || char(9,10,11,12,13,28,29,30,31,32,160,5760,
            8192,8193,8194,8195,8196,8197,8198,8199,8200,8201,8202,8232,8233,8239,8287,12288) || ']*')
    ),
    status_code TEXT NOT NULL DEFAULT 'NEW'
        REFERENCES order_status(status_code) ON UPDATE CASCADE,
    amount_kopecks INTEGER NOT NULL CHECK (amount_kopecks >= 0),
    batch_id INTEGER REFERENCES import_batch(batch_id) ON DELETE SET NULL,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
) STRICT;

-- Внутреннее обновление updated_at не запускает этот триггер повторно.
CREATE TRIGGER orders_updated_at
AFTER UPDATE OF order_number, status_code, amount_kopecks, batch_id ON orders
FOR EACH ROW
BEGIN
    UPDATE orders SET updated_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
    WHERE order_id = NEW.order_id;
END;

CREATE TABLE sort_strategy (
    strategy_code TEXT PRIMARY KEY NOT NULL CHECK (strategy_code IN ('BUBBLE', 'INSERTION', 'SELECTION', 'EVEN_ODD')),
    name TEXT NOT NULL,
    class_name TEXT NOT NULL
) STRICT;

CREATE TABLE comparator (
    comparator_code TEXT PRIMARY KEY NOT NULL CHECK (comparator_code IN ('NUMBER', 'STATUS', 'AMOUNT')),
    name TEXT NOT NULL,
    class_name TEXT NOT NULL
) STRICT;

CREATE TABLE sort_run (
    run_id INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id INTEGER REFERENCES import_batch(batch_id) ON DELETE SET NULL,
    strategy_code TEXT NOT NULL REFERENCES sort_strategy(strategy_code),
    comparator_code TEXT NOT NULL REFERENCES comparator(comparator_code),
    input_count INTEGER NOT NULL CHECK (input_count BETWEEN 0 AND 2147483647),
    output_file TEXT,
    started_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    finished_at TEXT,
    duration_ms INTEGER CHECK (duration_ms BETWEEN 0 AND 2147483647),
    CHECK (julianday(started_at) IS NOT NULL),
    CHECK (finished_at IS NULL OR (
        julianday(finished_at) IS NOT NULL AND julianday(finished_at) >= julianday(started_at)
    ))
) STRICT;

CREATE TABLE sort_run_item (
    run_id INTEGER NOT NULL REFERENCES sort_run(run_id) ON DELETE CASCADE,
    position INTEGER NOT NULL CHECK (position BETWEEN 1 AND 2147483647),
    order_id INTEGER NOT NULL REFERENCES orders(order_id) ON DELETE CASCADE,
    PRIMARY KEY (run_id, position),
    UNIQUE (run_id, order_id)
) STRICT;

CREATE INDEX orders_batch_id_idx ON orders(batch_id);
CREATE INDEX orders_status_code_idx ON orders(status_code);
CREATE INDEX import_batch_source_code_idx ON import_batch(source_code);
CREATE INDEX sort_run_batch_id_idx ON sort_run(batch_id);
CREATE INDEX sort_run_strategy_code_idx ON sort_run(strategy_code);
CREATE INDEX sort_run_comparator_code_idx ON sort_run(comparator_code);
CREATE INDEX sort_run_item_order_id_idx ON sort_run_item(order_id);

INSERT INTO order_status (status_code, name, sort_order, is_final, description) VALUES
    ('NEW', 'Новый', 10, 0, 'Заказ создан'),
    ('PAID', 'Оплачен', 20, 0, 'Оплата получена'),
    ('SHIPPED', 'Отправлен', 30, 0, 'Передан в доставку'),
    ('DONE', 'Завершён', 40, 1, 'Заказ выполнен'),
    ('CANCELLED', 'Отменён', 50, 1, 'Заказ отменён');

-- Примеры будущих имён классов: эти Java-классы пока не реализованы.
INSERT INTO data_source (source_code, name, class_name, description) VALUES
    ('FILE', 'Файл', 'ru.teamnightmare.source.FileSource', 'Загрузка заказов из файла'),
    ('RANDOM', 'Генератор', 'ru.teamnightmare.source.RandomSource', 'Случайные заказы'),
    ('MANUAL', 'Ручной ввод', 'ru.teamnightmare.source.ManualSource', 'Ввод пользователем');

INSERT INTO sort_strategy (strategy_code, name, class_name) VALUES
    ('BUBBLE', 'Пузырьковая сортировка', 'ru.teamnightmare.sort.BubbleSort'),
    ('INSERTION', 'Сортировка вставками', 'ru.teamnightmare.sort.InsertionSort'),
    ('SELECTION', 'Сортировка выбором', 'ru.teamnightmare.sort.SelectionSort'),
    ('EVEN_ODD', 'Чётно-нечётная сортировка', 'ru.teamnightmare.sort.EvenOddSort');

INSERT INTO comparator (comparator_code, name, class_name) VALUES
    ('NUMBER', 'По номеру', 'ru.teamnightmare.compare.NumberComparator'),
    ('STATUS', 'По статусу', 'ru.teamnightmare.compare.StatusComparator'),
    ('AMOUNT', 'По сумме', 'ru.teamnightmare.compare.AmountComparator');

-- Номера заказов намеренно НЕ уникальны.
-- При необходимости сначала устраните дубликаты, затем отдельной миграцией:
-- CREATE UNIQUE INDEX orders_order_number_uq ON orders(order_number);

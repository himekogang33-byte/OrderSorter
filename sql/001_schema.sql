-- PostgreSQL 14+. Выполнить один раз в пустой базе от имени владельца схемы.
-- Транзакция исключает частично созданную схему при ошибке.
BEGIN;

CREATE TABLE order_status (
    status_code text PRIMARY KEY CHECK (status_code IN ('NEW', 'PAID', 'SHIPPED', 'DONE', 'CANCELLED')),
    name text NOT NULL,
    sort_order smallint NOT NULL UNIQUE CHECK (sort_order IN (10, 20, 30, 40, 50)),
    is_final boolean NOT NULL DEFAULT false,
    description text
);

CREATE TABLE data_source (
    source_code text PRIMARY KEY CHECK (source_code IN ('FILE', 'RANDOM', 'MANUAL')),
    name text NOT NULL,
    class_name text NOT NULL,
    description text
);

CREATE TABLE import_batch (
    batch_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_code text NOT NULL REFERENCES data_source(source_code),
    file_name text,
    requested_count integer CHECK (requested_count > 0),
    loaded_count integer NOT NULL DEFAULT 0 CHECK (loaded_count >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK (source_code <> 'FILE' OR file_name IS NOT NULL)
);

CREATE TABLE orders (
    order_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_number text NOT NULL CHECK (
        char_length(order_number) BETWEEN 1 AND 64
        AND order_number !~ '[[:space:]]'
    ),
    status_code text NOT NULL DEFAULT 'NEW'
        REFERENCES order_status(status_code) ON UPDATE CASCADE,
    amount_kopecks bigint NOT NULL CHECK (amount_kopecks >= 0),
    batch_id bigint REFERENCES import_batch(batch_id) ON DELETE SET NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE FUNCTION set_orders_updated_at() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := clock_timestamp();
    RETURN NEW;
END;
$$;

CREATE TRIGGER orders_updated_at
    BEFORE UPDATE ON orders
    FOR EACH ROW EXECUTE FUNCTION set_orders_updated_at();

CREATE TABLE sort_strategy (
    strategy_code text PRIMARY KEY CHECK (strategy_code IN ('BUBBLE', 'INSERTION', 'SELECTION', 'EVEN_ODD')),
    name text NOT NULL,
    class_name text NOT NULL
);

CREATE TABLE comparator (
    comparator_code text PRIMARY KEY CHECK (comparator_code IN ('NUMBER', 'STATUS', 'AMOUNT')),
    name text NOT NULL,
    class_name text NOT NULL
);

CREATE TABLE sort_run (
    run_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    batch_id bigint REFERENCES import_batch(batch_id) ON DELETE SET NULL,
    strategy_code text NOT NULL REFERENCES sort_strategy(strategy_code),
    comparator_code text NOT NULL REFERENCES comparator(comparator_code),
    input_count integer NOT NULL CHECK (input_count >= 0),
    output_file text,
    started_at timestamptz NOT NULL DEFAULT now(),
    finished_at timestamptz,
    duration_ms integer CHECK (duration_ms >= 0),
    CHECK (finished_at >= started_at)
);

CREATE TABLE sort_run_item (
    run_id bigint NOT NULL REFERENCES sort_run(run_id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position > 0),
    order_id bigint NOT NULL REFERENCES orders(order_id) ON DELETE CASCADE,
    PRIMARY KEY (run_id, position),
    UNIQUE (run_id, order_id)
);

-- PostgreSQL не создаёт индексы на ссылающихся столбцах FK автоматически.
CREATE INDEX orders_batch_id_idx ON orders(batch_id);
CREATE INDEX orders_status_code_idx ON orders(status_code);
CREATE INDEX import_batch_source_code_idx ON import_batch(source_code);
CREATE INDEX sort_run_batch_id_idx ON sort_run(batch_id);
CREATE INDEX sort_run_strategy_code_idx ON sort_run(strategy_code);
CREATE INDEX sort_run_comparator_code_idx ON sort_run(comparator_code);
CREATE INDEX sort_run_item_order_id_idx ON sort_run_item(order_id);

INSERT INTO order_status (status_code, name, sort_order, is_final, description) VALUES
    ('NEW', 'Новый', 10, false, 'Заказ создан'),
    ('PAID', 'Оплачен', 20, false, 'Оплата получена'),
    ('SHIPPED', 'Отправлен', 30, false, 'Передан в доставку'),
    ('DONE', 'Завершён', 40, true, 'Заказ выполнен'),
    ('CANCELLED', 'Отменён', 50, true, 'Заказ отменён');

-- Имена классов ниже — договорённость для будущей реализации, а не готовые Java-классы.
-- Замените их на реальные полные имена классов вашего приложения.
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
-- При необходимости сначала устраните дубликаты и отдельно выполните:
-- CREATE UNIQUE INDEX orders_order_number_uq ON orders(order_number);
COMMIT;

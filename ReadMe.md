# PostgreSQL в Java: руководство для команды

Небольшой учебный проект для работы с общей PostgreSQL из Java. Адрес сервера ещё не выбран: **в исходном коде нет IP-адреса и пароля**. Когда сервер появится, достаточно задать переменные окружения.

Используем **Java 21**, **Maven** и официальный драйвер **pgJDBC** (`org.postgresql:postgresql:42.7.8`). Spring, Hibernate и дополнительные плагины IDE не нужны. Для тестов используется JUnit 5.

## 1. Как это работает

```text
Java-приложение → JDBC-драйвер → сеть / TLS → сервер PostgreSQL → база → таблицы
```

- **PostgreSQL** — отдельная программа-сервер, которая хранит данные. Она запускается на удалённой машине, а не внутри Java.
- **База данных** — набор таблиц на этом сервере. В примерах её имя — `nightmare`.
- **Схема** — пространство имён внутри базы. Здесь используется стандартная схема `public`.
- **SQL** — язык запросов: `SELECT` читает, `INSERT` добавляет, `UPDATE` изменяет, `DELETE` удаляет.
- **JDBC** — стандартный Java API для работы с БД; pgJDBC реализует его для PostgreSQL.
- **Connection** — сетевое соединение с БД. **PreparedStatement** — SQL с параметрами. **ResultSet** — результат чтения.
- **pgAdmin** — необязательный графический клиент, **psql** — консольный клиент. Это не сервер и не JDBC-драйвер.

Для общего удалённого сервера коллегам достаточно JDK, Maven и доступа к сети. Устанавливать локальный сервер PostgreSQL каждому не требуется. Для ручного выполнения SQL можно установить `psql` или pgAdmin.

## 2. Файлы проекта

```text
pom.xml                                      — зависимости и сборка Maven
sql/001_schema.sql                           — восемь таблиц, триггер, справочники
src/main/java/ru/teamnightmare/db/
    Database.java                            — подключение и базовые операции с orders
    Order.java                               — неизменяемый объект заказа (record)
    Main.java                                — проверка подключения: только чтение
src/test/java/ru/teamnightmare/db/
    DatabaseTest.java                        — проверки без сервера
    DatabaseIntegrationTest.java             — проверка CRUD в отдельной тестовой БД
```

Коннектор намеренно небольшой: готовые методы работают с `orders`. Для остальных таблиц используется тот же JDBC-подход через `openConnection()`. Автоматических миграций, загрузчиков файлов, генераторов заказов и алгоритмов сортировки здесь пока нет.

## 3. Подготовка Java и Maven

1. Установите **JDK 21** и **Apache Maven 3.9+** либо используйте встроенный Maven в IntelliJ IDEA.
2. Откройте папку проекта или `pom.xml` как Maven-проект.
3. В IntelliJ IDEA выберите Project SDK 21 и выполните **Reload All Maven Projects**.
4. В терминале из корня проекта проверьте:

```bash
java -version
mvn -version
mvn test
```

Maven сам скачает драйвер PostgreSQL и JUnit из Maven Central. При первом запуске нужен интернет. Если `mvn` не найден, добавьте каталог `bin` установленного Maven в `PATH` и откройте терминал заново. Вместо терминала можно запускать цели `test` и `exec:java` через окно Maven в IntelliJ IDEA.

`Class.forName("org.postgresql.Driver")` не нужен: современный JDBC автоматически обнаруживает драйвер в зависимостях.

## 4. Подготовка сервера — выполняет ответственный за БД

Остальные участники **не должны заново создавать схему в общей базе**.

### 4.1. Создание базы и прикладной роли

На сервере установите PostgreSQL 14 или новее; для нового сервера рекомендуется актуальная поддерживаемая версия. Подключитесь через `psql` под администратором, например:

```bash
psql -h localhost -p 5432 -U postgres -d postgres
```

Внутри `psql` выполните:

```sql
CREATE ROLE nightmare_app LOGIN;
\password nightmare_app
CREATE DATABASE nightmare;
\q
```

`\password` запросит пароль без помещения его в текст SQL. Имена `nightmare` и `nightmare_app` — примеры, их можно заменить согласованными именами. Роль приложения не должна быть суперпользователем, владельцем базы или владельцем таблиц.

### 4.2. Установка схемы

В терминале **из корня этого проекта**, с административным доступом к созданной базе:

```bash
psql -h localhost -p 5432 -U postgres -d nightmare -v ON_ERROR_STOP=1 -f sql/001_schema.sql
```

Команда предполагает, что сервер находится на этой же машине. При выполнении с другого компьютера замените `localhost` адресом сервера и настройте TLS для `psql`.

Скрипт запускается **один раз в пустой базе**, внутри транзакции. При ошибке изменения откатываются. Повторный запуск завершится ошибкой существующих объектов — это не механизм обновления схемы. Для дальнейших изменений делайте новые пронумерованные SQL-миграции и согласовывайте их применение. Не удаляйте общие таблицы ради повторного запуска.

В pgAdmin вместо `psql` можно открыть **Query Tool** именно для базы `nightmare`, открыть `sql/001_schema.sql` и выполнить файл целиком.

### 4.3. Права приложения

После установки схемы подключитесь администратором к базе `nightmare` и выполните:

```sql
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE nightmare TO nightmare_app;
GRANT USAGE ON SCHEMA public TO nightmare_app;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO nightmare_app;
GRANT INSERT, UPDATE, DELETE ON orders, import_batch, sort_run, sort_run_item TO nightmare_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO nightmare_app;
```

Справочники приложение читает, но не меняет. Права выданы на существующие объекты: при появлении новых таблиц и последовательностей нужно отдельно настроить права. Для более строгой изоляции используйте отдельные роли участников, а не один общий пароль.

### 4.4. Доступ по сети и TLS

Администратору нужно:

1. Настроить `listen_addresses` в `postgresql.conf` на нужный интерфейс.
2. Включить TLS (`ssl = on`), установить серверный сертификат и закрытый ключ.
3. В `pg_hba.conf` разрешить доступ только нужной базе, роли и адресам команды/VPN через `hostssl` и `scram-sha-256`. Пример, **не готовая настройка для вашей сети**:

   ```text
   hostssl nightmare nightmare_app 10.20.30.0/24 scram-sha-256
   ```

4. Проверить остальные правила `pg_hba.conf`: применяется первое подходящее правило. Не оставлять более широкое разрешение выше ограниченного.
5. В брандмауэре разрешить TCP-порт PostgreSQL (обычно 5432) только доверенным адресам или VPN. Не открывать базу всему интернету и не использовать `trust` для удалённых клиентов.
6. Перезапустить сервер при изменении параметров, требующих перезапуска; для правил `pg_hba.conf` достаточно перезагрузки конфигурации.
7. Передать команде адрес/имя сервера, порт, имя базы, логин, пароль по защищённому каналу и доверенный корневой сертификат CA.

Коннектор по умолчанию использует **`sslmode=verify-full`**: шифрует соединение, проверяет доверие к сертификату и соответствие имени сервера. Корневой сертификат разместите:

- Windows: `%APPDATA%\postgresql\root.crt`;
- Linux/macOS: `~/.postgresql/root.crt`.

Имя в `JDBC_URL` должно соответствовать сертификату. При подключении по IP этот IP должен присутствовать в SAN сертификата как IP-адрес. Обычно удобнее DNS-имя. Не отключайте проверку сертификата ради устранения ошибки на удалённом сервере — исправьте сертификат, доверенный CA или адрес.

## 5. Настройки подключения — каждый участник у себя

| Переменная | Пример | Назначение |
|---|---|---|
| `JDBC_URL` | `jdbc:postgresql://db.example.org:5432/nightmare` | Адрес, порт и имя базы; заменить на реальные |
| `DB_USER` | `nightmare_app` | Прикладная роль PostgreSQL |
| `DB_PASSWORD` | ваш пароль | Пароль роли; обязателен |
| `DB_SSLMODE` | `verify-full` | По умолчанию `verify-full`; `disable` — только для локальной тестовой БД |

`db.example.org` — пример, а не работающий сервер проекта. Строка `JDBC_URL` должна быть **без `?параметров`, фрагмента `#` и учётных данных**. SSL, логин и пароль передаются отдельно. Таймаут подключения — 10 секунд, ожидания чтения из сокета — 30 секунд. Это не ограничение суммарной продолжительности транзакции.

### Windows PowerShell

```powershell
$env:JDBC_URL = "jdbc:postgresql://db.example.org:5432/nightmare"
$env:DB_USER = "nightmare_app"
$secret = Read-Host "Пароль PostgreSQL" -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", $secret).Password
$env:DB_SSLMODE = "verify-full"
mvn compile exec:java
```

### Linux/macOS/Git Bash

```bash
export JDBC_URL='jdbc:postgresql://db.example.org:5432/nightmare'
export DB_USER='nightmare_app'
read -r -s -p 'Пароль PostgreSQL: ' DB_PASSWORD; echo
export DB_PASSWORD
export DB_SSLMODE='verify-full'
mvn compile exec:java
```

Команды задают переменные для текущего терминала и запущенных из него процессов. Для IntelliJ IDEA задайте их отдельно: **Run → Edit Configurations → Main → Environment variables**, затем запустите `Main.main()`. Не сохраняйте пароль в общих конфигурациях запуска IDE.

Проект **не загружает `.env` автоматически**. Создание такого файла само по себе ничего не настроит. Пароли, ключи, дампы с реальными данными и конфигурации с секретами не отправляйте в репозиторий или чат. `.gitignore` уже исключает `.env`, приватные ключи и каталог сборки `target`.

Ожидаемый результат на пустой таблице:

```text
Подключение успешно. Получено заказов: 0
```

`Main` только читает первые 10 заказов — запуск не создаёт и не удаляет данные. Непустые заказы он выводит в консоль, поэтому не публикуйте такой вывод, если номера заказов являются конфиденциальными.

## 6. Базовые операции из Java

Следующий код можно поместить в метод вашего приложения. Он **изменяет данные**: сначала попробуйте его в отдельной тестовой базе.

```java
import ru.teamnightmare.db.Database;
import ru.teamnightmare.db.Order;
import java.sql.SQLException;

// Вызывающий метод должен объявить throws SQLException или обработать ошибку.
Database db = Database.fromEnvironment();

// INSERT: 150 руб. 50 коп. = 15050 копеек. null означает отсутствие пакета загрузки.
Order created = db.createOrder("ORD-001", 15050L, null);
long id = created.orderId(); // ID сгенерировал PostgreSQL.

// SELECT по первичному ключу. Номер заказа не уникален — работаем по ID.
db.findOrder(id).ifPresent(order ->
        System.out.println("Сумма в копейках: " + order.amountKopecks()));

// SELECT страницы; limit 1–1000, offset >= 0.
for (Order order : db.listOrders(20, 0)) {
    System.out.println(order.orderNumber());
}

// UPDATE: updated_at обновит триггер БД.
boolean updated = db.updateOrderStatus(id, "PAID");

// DELETE: физическое удаление, а не отмена заказа!
// Также удалятся связанные строки sort_run_item.
boolean deleted = db.deleteOrder(id);
```

### Доступные методы

| Метод | Результат |
|---|---|
| `Database.fromEnvironment()` | Создаёт коннектор из настроек, ещё не соединяется с сервером |
| `openConnection()` | Открывает JDBC-соединение; закрыть должен вызывающий код |
| `createOrder(number, kopecks, batchId)` | Созданный заказ со статусом `NEW` |
| `findOrder(id)` | `Optional<Order>`; пустой, если записи нет |
| `listOrders(limit, offset)` | Страница по возрастанию `order_id` |
| `updateOrderStatus(id, code)` | `true`, если строка найдена и обновлена |
| `deleteOrder(id)` | `true`, если строка найдена и удалена |

Простой коннектор открывает новое соединение на каждую операцию. Это удобно для учебного консольного приложения, но не для высоконагруженного сервиса. При росте проекта можно добавить известный пул **HikariCP**. Один `Connection` нельзя совместно использовать из нескольких потоков.

### Важные правила

- Суммы — `long` в копейках, **не `double`**. Например, `19999L` означает 199 руб. 99 коп.
- SQL `bigint` соответствует Java `long`, допускающий `NULL` идентификатор — `Long`.
- `timestamptz` читается как `OffsetDateTime`. PostgreSQL хранит момент времени, а не исходное название часового пояса; драйвер обычно возвращает время с UTC-смещением.
- Не передавайте собственный `order_id`: используется `GENERATED ALWAYS AS IDENTITY`.
- Все пользовательские значения передавайте через `?` и `setString` / `setLong`, а не конкатенацией SQL. Апостроф в номере заказа безопасен при параметризованном запросе.
- `?` подставляет значения, **не имена таблиц, столбцов или направление сортировки**. Такие динамические части выбирайте только из фиксированного разрешённого списка.
- Закрывайте `Connection`, `PreparedStatement`, `ResultSet` через `try-with-resources`.
- `SQLException` — сбой БД/сети; `IllegalArgumentException` — неправильные входные параметры или настройки. Не заменяйте ошибки БД пустым списком: это скрывает сбой.
- Все пять статусов допустимы, но допустимые бизнес-переходы между ними пока не проверяются. `is_final` — справочное поле, а не запрет дальнейших изменений.
- Для отмены заказа используйте статус `CANCELLED`, если историю нужно сохранить. `deleteOrder` удаляет и часть истории результатов сортировки.

## 7. Несколько запросов как одна операция: транзакция

Если нужно создать пакет и добавить в него заказы, всё должно либо сохраниться вместе, либо полностью откатиться. Для этого используйте **одно соединение**, `setAutoCommit(false)`, `commit()` и `rollback()`.

```java
Database db = Database.fromEnvironment();
try (var connection = db.openConnection()) {
    connection.setAutoCommit(false);
    try {
        long batchId;
        try (var statement = connection.prepareStatement(
                "INSERT INTO import_batch (source_code, requested_count) " +
                "VALUES ('MANUAL', ?) RETURNING batch_id")) {
            statement.setInt(1, 1);
            try (var result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("Не удалось получить ID пакета");
                }
                batchId = result.getLong(1);
            }
        }
        try (var statement = connection.prepareStatement(
                "INSERT INTO orders (order_number, amount_kopecks, batch_id) VALUES (?, ?, ?)")) {
            statement.setString(1, "MANUAL-001");
            statement.setLong(2, 50000L);
            statement.setLong(3, batchId);
            statement.executeUpdate();
        }
        try (var statement = connection.prepareStatement(
                "UPDATE import_batch SET loaded_count = ? WHERE batch_id = ?")) {
            statement.setInt(1, 1);
            statement.setLong(2, batchId);
            statement.executeUpdate();
        }
        connection.commit();
    } catch (SQLException | RuntimeException exception) {
        try {
            connection.rollback();
        } catch (SQLException rollbackError) {
            exception.addSuppressed(rollbackError);
        }
        throw exception;
    }
}
```

Импорты: `ru.teamnightmare.db.Database` и `java.sql.SQLException`; фрагмент размещается внутри метода с `throws SQLException`.

**Не вызывайте `db.createOrder()` внутри такой транзакции**: этот метод откроет другое соединение, и его вставка сохранится независимо. Для атомарной операции выполняйте все запросы через локальный `connection`.

`loaded_count`, `input_count` и `duration_ms` не рассчитываются автоматически. Их заполняет приложение. Длительность измеряйте через `System.nanoTime()`, переводите в миллисекунды и проверяйте диапазон SQL `integer`.

## 8. Таблицы и ограничения

Обозначения исходной схемы: **PK** — первичный ключ; **FK** — внешний ключ; **NN** — `NOT NULL`; **UQ** — уникальность; **DEF** — значение по умолчанию; **ID** — автоматически генерируемый идентификатор.

| Таблица | Назначение и важные правила |
|---|---|
| `order_status` | `NEW`, `PAID`, `SHIPPED`, `DONE`, `CANCELLED`; уникальный `sort_order` из 10, 20, 30, 40, 50; `is_final` по умолчанию `false` |
| `data_source` | `FILE`, `RANDOM`, `MANUAL`; имя и имя Java-класса обязательны |
| `import_batch` | Источник обязателен; для `FILE` обязателен ненулевой `file_name`; `requested_count > 0`, если задан; `loaded_count >= 0`, по умолчанию 0 |
| `orders` | Номер 1–64 символа без пробельных символов; дубликаты разрешены; статус по умолчанию `NEW`; сумма >= 0; пакет необязателен; даты заполняет БД |
| `sort_strategy` | `BUBBLE`, `INSERTION`, `SELECTION`, `EVEN_ODD`; имя и имя Java-класса обязательны |
| `comparator` | `NUMBER`, `STATUS`, `AMOUNT`; имя и имя Java-класса обязательны |
| `sort_run` | Стратегия и компаратор обязательны; `input_count >= 0`; пакет необязателен; окончание не раньше начала; `duration_ms >= 0`, если задано |
| `sort_run_item` | PK `(run_id, position)`; `position > 0`; один заказ нельзя повторить в одном запуске: UQ `(run_id, order_id)` |

Полное описание всех столбцов и ограничений находится в `sql/001_schema.sql`. `NULL` допустим для описаний справочников, необязательных полей пакетов/запусков и `orders.batch_id`. В `sort_run` отсутствие `finished_at` означает, что окончание ещё не записано.

Связи при удалении:

- Удаление пакета оставляет заказы и запуски, но обнуляет их `batch_id` (`SET NULL`).
- Удаление запуска удаляет его `sort_run_item` (`CASCADE`).
- Удаление заказа удаляет его строки `sort_run_item` (`CASCADE`). Поэтому сохранённый `input_count` не обязан совпадать с текущим числом элементов результата.
- Удалить используемое значение справочника нельзя до удаления/изменения ссылок.
- Внешний ключ статуса в `orders` имеет `ON UPDATE CASCADE`; при этом новые коды всё равно ограничены `CHECK` справочника.

Строки справочников добавляются вместе со схемой. Поля `class_name` содержат **примеры будущих полных имён Java-классов**: этих классов пока нет. Коннектор не загружает их через reflection. Перед реализацией источников/сортировок согласуйте реальные имена и обновите справочники миграцией.

Если понадобятся уникальные номера заказов, сначала найдите и разберите дубликаты:

```sql
SELECT order_number, count(*)
FROM orders
GROUP BY order_number
HAVING count(*) > 1;

-- Выполнять отдельной согласованной миграцией после устранения дубликатов:
-- CREATE UNIQUE INDEX orders_order_number_uq ON orders(order_number);
```

Порядок `listOrders()` — технический порядок по ID, а не результат выбранной стратегии сортировки. Для сохранённого результата читайте `sort_run_item` с `ORDER BY position`. Не полагайтесь на порядок строк без `ORDER BY`.

## 9. Тестирование

Обычные тесты не требуют PostgreSQL и не подключаются к сети:

```bash
mvn test
```

Они проверяют обязательные настройки, защиту от переопределения параметров через URL и валидацию входных значений. Интеграционный тест по умолчанию пропускается.

Чтобы проверить настоящие чтение, запись, триггер и удаление:

1. Создайте **отдельную тестовую базу**, например `nightmare_test`.
2. Примените в неё `sql/001_schema.sql` и выдайте прикладной роли права по разделу 4.
3. Направьте `JDBC_URL` на эту базу и задайте остальные переменные. Для строго локального сервера без TLS можно явно поставить `DB_SSLMODE=disable`; для удалённого оставьте `verify-full`.
4. Включите флаг и запустите тест:

```powershell
# Windows PowerShell; остальные переменные уже заданы для ТЕСТОВОЙ базы.
$env:JDBC_URL = "jdbc:postgresql://localhost:5432/nightmare_test"
$env:DB_SSLMODE = "disable"
$env:RUN_DB_TESTS = "true"
mvn test
Remove-Item Env:RUN_DB_TESTS
```

```bash
# Linux/macOS/Git Bash; остальные переменные уже заданы для ТЕСТОВОЙ базы.
JDBC_URL='jdbc:postgresql://localhost:5432/nightmare_test' \
DB_SSLMODE=disable RUN_DB_TESTS=true mvn test
```

Тест создаёт два заказа с одинаковым случайным номером, проверяет чтение и смену статуса, затем удаляет созданные записи в `finally`. Он не пересоздаёт схему. **Никогда не включайте его для рабочей базы**: аварийное завершение процесса может оставить тестовые записи, а значения последовательности ID всё равно будут израсходованы. Тест предполагает исходную схему с разрешёнными дубликатами номеров.

## 10. Частые проблемы

| Симптом / SQLSTATE | Что проверить |
|---|---|
| `mvn` не найден | Установка Maven / `PATH`; либо встроенный Maven IntelliJ IDEA |
| `No suitable driver` | Проект импортирован как Maven; запуск через `mvn compile exec:java`, а не одинокий `java Main.java` |
| Отказ подключения, таймаут; класс `08` | Адрес, порт, работа сервера, VPN, брандмауэр, `listen_addresses`, `pg_hba.conf` |
| Ошибка сертификата; часто класс `08` | Доверенный `root.crt`, срок сертификата, совпадение DNS-имени/IP с SAN, поддержка TLS сервером |
| `28P01` | Неверный логин или пароль |
| `28000` | Авторизация, в том числе отсутствие подходящего правила `pg_hba.conf` |
| `3D000` | Не существует указанной базы |
| `42P01` | Таблица не создана, выбрана другая база или неверный `search_path` |
| `42501` | Не выданы права на схему, таблицу или последовательность |
| `23503` | Нарушен FK: например, указан несуществующий `batch_id` |
| `23514` | Нарушен `CHECK`: отрицательная сумма, неправильный номер, счётчик или код |
| `23505` | Нарушена уникальность PK/UQ или отдельно добавленного индекса |
| `23502` | Не заполнено обязательное поле |

Пример вывода `Main` при ошибке:

```text
Ошибка PostgreSQL. SQLSTATE: 28P01
Проверьте адрес, доступ к серверу, сертификат, пароль и наличие схемы. См. ReadMe.md.
```

Пример не означает, что ошибка подключения уже произошла: это формат диагностического сообщения. При сетевых сбоях SQLSTATE может отсутствовать. Для углублённой диагностики администратор может безопасно посмотреть исходное исключение и серверные журналы локально. Не публикуйте полный текст исключений без проверки: он способен содержать значения данных и сведения об инфраструктуре.

## 11. Полезные официальные материалы

- [Документация PostgreSQL](https://www.postgresql.org/docs/)
- [Документация pgJDBC](https://jdbc.postgresql.org/documentation/)
- [Параметры подключения pgJDBC](https://jdbc.postgresql.org/documentation/use/)
- [TLS в pgJDBC](https://jdbc.postgresql.org/documentation/ssl/)
- [Учебник JDBC от Oracle](https://docs.oracle.com/javase/tutorial/jdbc/)
- [Установка Apache Maven](https://maven.apache.org/install.html)

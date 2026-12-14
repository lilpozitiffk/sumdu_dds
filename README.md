# TravelerAPI

REST API для спільного планування подорожей на PostgreSQL. Лише back-end, без GUI та авторизації.

## Засоби реалізації

- Java 21, Spring Boot 3.5 (Spring Web, Bean Validation)
- Spring JDBC (`JdbcClient`) з параметризованими SQL-запитами, без ORM
- PostgreSQL 18, драйвер PostgreSQL JDBC, пул з'єднань HikariCP
- Maven
- Hurl для інтеграційних тестів

## Структура проєкту

| Шлях | Що містить |
|---|---|
| `src/main/java/ua/sumdu/traveler/api` | REST-контролери (`/api/travel-plans`, `/api/locations`, `/health`) |
| `src/main/java/ua/sumdu/traveler/api/dto` | тіла запитів і правила валідації |
| `src/main/java/ua/sumdu/traveler/service` | бізнес-логіка: оптимістичне блокування, автонумерація, перестановка локацій |
| `src/main/java/ua/sumdu/traveler/repository` | SQL-запити до `travel_plans` і `locations` |
| `src/main/java/ua/sumdu/traveler/model` | об'єкти відповідей API |
| `src/main/java/ua/sumdu/traveler/error` | винятки та перетворення їх у HTTP-коди 400/404/409/500 |
| `src/main/java/ua/sumdu/traveler/config` | заголовки безпеки відповідей |
| `src/main/java/ua/sumdu/traveler/sharding` | шардування: читання `mapping.json`, 16 пулів з'єднань, вибір бази за id |
| `src/main/java/ua/sumdu/traveler/cli` | CLI `apply-sql`: застосування SQL-скрипта до всіх 16 баз |
| `src/main/resources/application.properties` | порт, шлях до `mapping.json`, пули з'єднань, формат JSON |
| `mapping.json` | адреси 16 баз усередині мережі Docker |
| `mapping.local.json` | адреси тих самих баз з ПК (порти 5433–5436 з `docker-compose.dev.yml`) |
| `db/000_create_database.sql` | створення однієї бази для запуску без шардування (ЛР1–ЛР5) |
| `db/migrations/` | SQL-скрипти схеми БД, застосовуються до кожної з 16 баз |
| `db/sharding/` | ініціалізація серверів: створення баз `db_0`..`db_f`, правила `pg_hba.conf` |
| `db/examples/` | приклад скрипта для перевірки відкату в `apply-sql` |
| `docs/` | Swagger-документація та схема БД |
| `tests/` | Hurl-тести |

## Запуск

Дані зберігаються в 16 базах на чотирьох серверах PostgreSQL, тому сервери зручніше запускати в Docker (див. нижче), а застосунок можна запускати і з IntelliJ IDEA:

1. Запустити лише сервери баз у режимі розробки:
   ```
   copy .env.example .env
   docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d postgres_00 postgres_01 postgres_02 postgres_03
   ```
2. Зібрати і запустити застосунок (за замовчуванням читає `mapping.local.json`):
   ```
   mvn package
   set DB_PASSWORD=<пароль з .env>
   java -jar target/traveler-api.jar
   ```
   | Змінна | За замовчуванням |
   |---|---|
   | `PORT` | `4567` |
   | `SHARD_MAPPING` | `mapping.local.json` |
   | `DB_USER` | `traveler` |
   | `DB_PASSWORD` | `change_me` |
   | `DB_POOL_SIZE_PER_SHARD` | `5` |
3. Перевірка: `http://localhost:4567/health` (у відповіді стан кожної з 16 баз)

## Запуск у Docker

Потрібен лише Docker Desktop: jar збирається всередині образу (multi-stage build).

1. Створити `.env` з прикладу і вписати пароль:
   ```
   copy .env.example .env
   ```
2. Зібрати і запустити:
   ```
   docker compose up --build
   ```
   Бази `db_0`..`db_f` і схема створюються автоматично при першому старті (див. розділ «Шардування»).
3. Перевірка: `http://localhost:4567/health`

| Файл | Призначення |
|---|---|
| `Dockerfile` | етап `build` (Maven + JDK 21) збирає jar, етап `runtime` (JRE 21 Alpine) запускає його від користувача без прав root |
| `docker-compose.yml` | сервіси `postgres_00`..`postgres_03` (по 4 бази на сервер), `web` (застосунок), healthcheck, ліміти ресурсів, іменовані томи |
| `docker-compose.dev.yml` | доповнення для розробки: порти серверів 5433–5436 на `127.0.0.1`, детальні логи |
| `.env.example` | усі змінні оточення з прикладами значень |
| `.dockerignore` | що не потрапляє в образ |

Режим розробки:
```
docker compose -f docker-compose.yml -f docker-compose.dev.yml up --build
```

## Шардування

Плани подорожей розподілені між 16 базами `db_0`..`db_f` за останнім символом свого UUID. Чотири сервери PostgreSQL тримають по чотири бази (віртуальні вузли):

| Сервер | Бази |
|---|---|
| `postgres_00` | `db_0`, `db_1`, `db_2`, `db_3` |
| `postgres_01` | `db_4`, `db_5`, `db_6`, `db_7` |
| `postgres_02` | `db_8`, `db_9`, `db_a`, `db_b` |
| `postgres_03` | `db_c`, `db_d`, `db_e`, `db_f` |

- Яка база на якому сервері, записано в `mapping.json`. Щоб перенести базу на інший сервер, достатньо змінити один рядок у файлі, код не змінюється.
- Id плану генерує застосунок до `INSERT`, бо за ним обирається база. Локації зберігаються в базі свого плану, а останній символ id локації збігається з останнім символом id плану, тому `/api/locations/{id}` теж одразу знає базу.
- Для кожної бази окремий пул HikariCP (`DB_POOL_SIZE_PER_SHARD`), над ними один `AbstractRoutingDataSource`. Транзакції, `SELECT ... FOR UPDATE` і перевірка версій працюють як раніше, бо план і його локації в одній базі.
- `GET /api/travel-plans` опитує всі 16 баз паралельно, кожна повертає перші `offset + limit` планів, застосунок зливає їх і вирізає сторінку.
- При першому старті `db/sharding/010_init_shard.sh` створює бази зі змінної `SHARD_DATABASES` і застосовує до кожної всі `db/migrations/*.sql`; `020_pg_hba.sh` пускає підключення лише з мережі Docker (`samenet`).

Скрипти ініціалізації виконуються лише на порожніх томах. Щоб перестворити все з нуля:
```
docker compose down -v
docker compose up --build
```

## CLI apply-sql

Застосовує один SQL-файл (DML або DDL) до всіх 16 баз. Зміни фіксуються лише якщо скрипт пройшов у всіх базах (двофазний коміт: `PREPARE TRANSACTION` у всіх базах, потім `COMMIT PREPARED`). Пароль береться тільки зі змінної `DB_PASSWORD`.

З ПК (сервери запущені з `docker-compose.dev.yml`):
```
set DB_PASSWORD=<пароль з .env>
java -jar target/traveler-api.jar apply-sql db/migrations/003_plans_page_index.sql
java -jar target/traveler-api.jar apply-sql db/examples/fail-on-db_7.sql
```
З Docker (той самий образ, `mapping.json` з мережі Docker):
```
docker compose run --rm --no-deps -v ./db/migrations:/scripts:ro web apply-sql /scripts/003_plans_page_index.sql
```

| Код виходу | Значення |
|---|---|
| `0` | скрипт застосовано в усіх 16 базах |
| `1` | помилка, зміни відкочено в усіх базах |
| `2` | частина баз не підтвердила `COMMIT PREPARED`; інструмент друкує команди, які треба виконати на цих базах |

Обмеження: команди, які PostgreSQL не виконує всередині транзакції (`CREATE DATABASE`, `VACUUM`, `CREATE INDEX CONCURRENTLY`), через `apply-sql` не застосовуються. Серверам потрібен `max_prepared_transactions > 0` (задано в `docker-compose.yml`).

## Тести

```
hurl --test ./tests/ --variables-file ./tests/variables.properties
```

## Тести продуктивності (k6)

Папка `tests/performance-tests`: набір тестів із шаблону викладача плюс власні сценарії.
Застосунок і PostgreSQL запускаються на одному комп'ютері без Docker (baseline).

| Файл | Що перевіряє |
|---|---|
| `tests/smoke-test.js` | базова перевірка всіх endpoints, 5 користувачів |
| `tests/load-test.js` | очікуване навантаження: 5 хв зростання до 100 користувачів, 10 хв утримання, 5 хв спад (змінна оточення `USERS` змінює кількість) |
| `tests/stress-test.js` | сходинки 100, 200, 400, 600 користувачів по 2 хв, потім 10 хв спаду |
| `tests/spike-test.js` | фон 100 користувачів, сплеск до 2000 за 20 с, повернення до 100 і 2 хв спостереження |
| `tests/endurance-test.js` | 30 хв: 100 користувачів протягом 26 хв |
| `utils/user-flow.js` | спільний сценарій користувача: 70% сесій тільки читання, 30% створення плану з локаціями та оновленнями з версіями |

Запуск (з папки `tests/performance-tests`, HTML-звіт і підсумок пишуться в `reports/`):
```
run-test.bat smoke
run-test.bat load
run-test.bat stress
run-test.bat spike
run-test.bat endurance
```

## Вирішення проблем конкурентного доступу

1. **Одночасне оновлення плану.** Оптимістичне блокування: `UPDATE ... SET version = version + 1 WHERE id = ? AND version = ?`. Якщо змінено 0 рядків, сервер повертає 409 з актуальною версією.
2. **Однаковий порядковий номер локації.** Додавання локації блокує рядок плану (`SELECT ... FOR UPDATE`), тому `MAX(visit_order) + 1` рахується по черзі. Унікальний індекс `(travel_plan_id, visit_order)` гарантує відсутність дублів на рівні БД.
3. **Одночасне оновлення локації.** Кожна локація має власну версію (`locations.version`), `PUT /api/locations/{id}` вимагає `version` і повертає 409 при конфлікті. Оновлюються лише передані поля.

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
| `src/main/resources/application.properties` | порт, підключення до БД, формат JSON |
| `db/000_create_database.sql` | створення бази для запуску без Docker |
| `db/migrations/` | SQL-скрипти схеми БД |
| `db/replications/` | скрипти налаштування реплікації (основний сервер і репліки) |
| `docs/` | Swagger-документація та схема БД |
| `tests/` | Hurl-тести |

## Запуск

1. Створити базу та схему:
   ```
   psql -U postgres -f db/000_create_database.sql
   psql -U postgres -d traveler -f db/migrations/001_schema.sql
   psql -U postgres -d traveler -f db/migrations/002_location_version.sql
   ```
2. Зібрати і запустити (параметри підключення беруться зі змінних оточення):
   ```
   mvn package
   set DB_PASSWORD=<пароль postgres>
   java -jar target/traveler-api.jar
   ```
   | Змінна | За замовчуванням |
   |---|---|
   | `PORT` | `4567` |
   | `DB_URL` | `jdbc:postgresql://localhost:5432/traveler` |
   | `DB_USER` | `postgres` |
   | `DB_PASSWORD` | `postgres` |
   | `DB_POOL_SIZE` | `20` |
3. Перевірка: `http://localhost:4567/health`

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
   Схема БД і реплікація налаштовуються автоматично при першому старті (див. розділ «Реплікація»).
3. Перевірка: `http://localhost:4567/health`

| Файл | Призначення |
|---|---|
| `Dockerfile` | етап `build` (Maven + JDK 21) збирає jar, етап `runtime` (JRE 21 Alpine) запускає його від користувача без прав root |
| `docker-compose.yml` | сервіси `db` (основний PostgreSQL 18), `db-replica-1` і `db-replica-2` (репліки), `web` (застосунок), healthcheck, ліміти ресурсів, іменовані томи |
| `docker-compose.dev.yml` | доповнення для розробки: порти БД 5433, 55432, 55433 на `127.0.0.1`, детальні логи |
| `.env.example` | усі змінні оточення з прикладами значень |
| `.dockerignore` | що не потрапляє в образ |

Режим розробки:
```
docker compose -f docker-compose.yml -f docker-compose.dev.yml up --build
```

## Реплікація

Фізична потокова реплікація PostgreSQL: основний сервер `db` і дві репліки в режимі hot standby (лише читання). Застосунок працює тільки з `db`.

- При першому старті `db/replications/common/500_orchestrate.sh` застосовує `db/migrations/`, потім скрипти з `db/replications/publisher/`: користувач реплікації, правила `pg_hba.conf`, режим синхронної реплікації.
- Репліка стартує через `db/replications/subscriber/replica-entrypoint.sh`: якщо її том порожній, копіює дані основного сервера (`pg_basebackup`) зі своїм слотом реплікації, далі отримує WAL-журнал.
- Логін і пароль користувача реплікації задаються в `.env` (`REPLICATION_USER`, `REPLICATION_PASSWORD`).
- Синхронна реплікація: `SYNC_STANDBY_NAMES=ANY 1 (replica1, replica2)` — COMMIT чекає підтвердження хоча б від однієї репліки. Порожнє значення вмикає асинхронний режим. Значення застосовується при створенні бази; на працюючій базі:
  ```
  ALTER SYSTEM SET synchronous_standby_names = ''; SELECT pg_reload_conf();
  ```
- Назовні відкрито лише порт застосунку на `127.0.0.1`. Порти баз відкриває тільки `docker-compose.dev.yml`, `pg_hba.conf` пускає лише з мережі Docker (`samenet`).

Скрипти ініціалізації виконуються лише на порожніх томах. Щоб перестворити все з нуля:
```
docker compose down -v
docker compose up --build
```

Перевірка (режим розробки):
```
psql -h 127.0.0.1 -p 5433 -U traveler -d traveler -c "select application_name, state, sync_state from pg_stat_replication"
psql -h 127.0.0.1 -p 55432 -U traveler -d traveler -c "select count(*) from travel_plans"
psql -h 127.0.0.1 -p 55433 -U traveler -d traveler -c "select count(*) from travel_plans"
```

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
| `tests/stress-test.js` | сходинки 100, 250, 500, 1000, 1500, 2000, 3000, 4000 користувачів по 2 хв з паузами, скороченими до 0,1 від звичайних, потім 1 хв спаду до 100 і 3 хв спостереження відновлення (`MAX_VUS` обмежує верхню сходинку, `STEP` змінює тривалість сходинки) |
| `tests/spike-test.js` | фон 100 користувачів, сплеск до 2000 за 20 с, повернення до 100 і 2 хв спостереження |
| `tests/endurance-test.js` | 30 хв: 100 користувачів протягом 26 хв |
| `utils/user-flow.js` | спільний сценарій користувача: 60% сесій тільки читання, 15% спільне редагування групових планів, 25% створення власного плану з локаціями та оновленнями з версіями |
| `utils/shared-plans.js` | групові плани: створюються перед тестом (`SHARED_PLANS`, за замовчуванням 10, кожен з 3 локаціями), користувачі одночасно змінюють їх і їхні локації, при 409 перечитують план і повторюють запит один раз; після тесту приріст версій порівнюється з кількістю успішних оновлень |
| `config/thresholds.js` | пороги з нефункціональних вимог ЛР1: p(95) < 200 мс для всіх запитів, читання і запису, помилок < 1%; у stress і spike ці пороги перевіряються окремо для кожної сходинки (тег `stage`) |

Метрики конфліктів версій у підсумку k6:

| Метрика | Значення |
|---|---|
| `version_conflicts` | кількість відповідей 409 під час спільного редагування (поріг `count>0`: сценарій має створювати конфлікти) |
| `version_conflict_rate` | частка 409 серед усіх спроб запису групових планів і локацій |
| `conflict_retry_success` | частка конфліктів, після яких повторний запит зі свіжою версією пройшов |
| `shared_updates_ok` і `shared_version_increments` | кількість успішних оновлень і сумарний приріст версій групових записів; рівність означає, що жодне оновлення не втрачено |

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

## Додаткові завдання ЛР2

### Метрики в Grafana

Застосунок віддає метрики Micrometer на `/actuator/prometheus` (HTTP-запити з гістограмами, HikariCP, JVM, конфлікти транзакцій, LRU-кеш).
k6 надсилає свої метрики в Prometheus через remote write. Grafana з готовим дашбордом піднімається окремим docker compose:
```
cd monitoring
docker compose up -d
```
Prometheus: `http://localhost:9090`, Grafana: `http://localhost:3000` (дашборд «TravelerAPI: k6 та застосунок» відкривається на головній сторінці).
Застосунок у Docker публікує порт 4567 на ПК, тому Prometheus так само збирає метрики з `host.docker.internal:4567`. Рівень ізоляції і розмір кешу передаються в контейнер `web` через `.env` (`DB_ISOLATION`, `PLAN_CACHE_SIZE`).
Тести з експортом метрик (з папки `tests/performance-tests`):
```
run-test-grafana.bat smoke
run-test-grafana.bat load
```

### Рівень ізоляції транзакцій

Рівень задається змінною `DB_ISOLATION` (`TRANSACTION_READ_COMMITTED` за замовчуванням, `TRANSACTION_REPEATABLE_READ`, `TRANSACTION_SERIALIZABLE`).
Поточний рівень видно в `/health` (`database.isolation`). Помилки серіалізації PostgreSQL (SQLSTATE 40001, 40P01) повертаються як `409 Conflict`
і рахуються метрикою `traveler_db_conflicts_total`.
Тест конкурентного запису в кілька спільних планів:
```
run-test-grafana.bat isolation -e "USERS=50" -e "DURATION=2m"
```

### LRU-кеш планів

`GET /api/travel-plans/{id}` читає план з LRU-кешу в пам'яті процесу (`LinkedHashMap` з порядком доступу).
Розмір задається змінною `PLAN_CACHE_SIZE` (100 за замовчуванням, `0` вимикає кеш). Запис кешується лише тоді, коли поки йшло читання з БД
не було інвалідації цього плану. Будь-яка зміна плану або його локацій видаляє запис одразу і ще раз після завершення транзакції.
Статистику кешу видно в `/health` (`plan_cache`). Тест читання популярних планів з перевіркою свіжості даних після оновлення:
```
run-test-grafana.bat cache -e "USERS=100" -e "DURATION=3m"
```

## PgCat (додаткове завдання)

Застосунок підключається до PostgreSQL через пулер PgCat (`pgcat`, порт 6432), а не напряму до `db`.
PgCat розбирає кожен запит: запити на зміну та транзакції йдуть на `db` (primary), окремі `SELECT` поза транзакцією
балансуються між `db-replica-1` і `db-replica-2` (режим `loc`, найменше зайнятих з'єднань). Конфігурація: `pgcat/pgcat.toml.template`,
паролі підставляються зі змінних оточення скриптом `pgcat/start-pgcat.sh`.

| Змінна | Значення |
|---|---|
| `DB_HOST`, `DB_HOST_PORT` | куди підключається застосунок: `pgcat:6432` (за замовчуванням) або `db:5432` для порівняння без пулера |
| `PGCAT_ADMIN_USER`, `PGCAT_ADMIN_PASSWORD` | адмін-консоль PgCat (база `pgcat`) |
| `PGCAT_POOL_SIZE` | з'єднань PgCat до кожного сервера |
| `PGCAT_PRIMARY_READS` | чи читати також з primary (`false`) |

JDBC-драйвер працює з параметром `prepareThreshold=0`: у режимі пулу `transaction` наступна транзакція може потрапити
на інше серверне з'єднання, де іменованого prepared statement немає.

Перевірка розподілу запитів (з `docker-compose.dev.yml` порт PgCat відкритий на 127.0.0.1):
```
psql -h 127.0.0.1 -p 6432 -U pgcat_admin -d pgcat -c "SHOW SERVERS"
psql -h 127.0.0.1 -p 6432 -U pgcat_admin -d pgcat -c "SHOW POOLS"
```

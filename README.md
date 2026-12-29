# TravelerAPI

REST API для спільного планування подорожей на PostgreSQL. Лише back-end, без GUI та авторизації.

Дані зберігаються за принципом event sourcing: кожна зміна плану записується як подія в журнал, а таблиці `travel_plans` і `locations` будуються з подій (див. розділ «Event sourcing»).

## Засоби реалізації

- Java 21, Spring Boot 3.5 (Spring Web, Bean Validation)
- Spring JDBC (`JdbcClient`) з параметризованими SQL-запитами, без ORM
- Event sourcing: журнал подій у PostgreSQL (`events`, `jsonb`), проєкції для читання
- PostgreSQL 18, драйвер PostgreSQL JDBC, пул з'єднань HikariCP
- SeaweedFS (S3-сумісне сховище файлів), AWS SDK for Java v2 (клієнт S3, підписані посилання)
- Maven
- Hurl для інтеграційних тестів

## Структура проєкту

| Шлях | Що містить |
|---|---|
| `src/main/java/ua/sumdu/traveler/api` | REST-контролери (`/api/travel-plans`, `/api/locations`, `/health`) |
| `src/main/java/ua/sumdu/traveler/api/dto` | тіла запитів і правила валідації |
| `src/main/java/ua/sumdu/traveler/domain` | агрегат «план з локаціями» і його події: правила, версії, автонумерація, перестановка локацій |
| `src/main/java/ua/sumdu/traveler/eventstore` | журнал подій: блокування потоку, читання і дописування подій, JSON подій |
| `src/main/java/ua/sumdu/traveler/projection` | запис таблиць `travel_plans` і `locations` за станом із подій |
| `src/main/java/ua/sumdu/traveler/service` | сервіси: виконання команд через журнал подій, читання з проєкцій, історія плану |
| `src/main/java/ua/sumdu/traveler/repository` | читання `travel_plans`, `locations` і `photos` |
| `src/main/java/ua/sumdu/traveler/model` | об'єкти відповідей API |
| `src/main/java/ua/sumdu/traveler/error` | винятки та перетворення їх у HTTP-коди 400/404/409/500 |
| `src/main/java/ua/sumdu/traveler/config` | заголовки безпеки відповідей |
| `src/main/java/ua/sumdu/traveler/sharding` | шардування: читання `mapping.json`, 16 пулів з'єднань, вибір бази за id |
| `src/main/java/ua/sumdu/traveler/storage` | робота з S3: клієнт, створення бакета, підписані посилання на завантаження та перегляд фото |
| `src/main/java/ua/sumdu/traveler/cli` | CLI `apply-sql` (SQL-скрипт у всі 16 баз), `rebalance` (перенесення бази на інший сервер) і `rebuild-projections` (перебудова таблиць з подій) |
| `src/main/resources/application.properties` | порт, шлях до `mapping.json`, пули з'єднань, формат JSON |
| `mapping.json` | адреси 16 баз усередині мережі Docker |
| `mapping.local.json` | адреси тих самих баз з ПК (порти 5433–5436 з `docker-compose.dev.yml`) |
| `db/000_create_database.sql` | створення однієї бази для запуску без шардування (ЛР1–ЛР5) |
| `db/migrations/` | SQL-скрипти схеми БД, застосовуються до кожної з 16 баз |
| `db/sharding/` | ініціалізація серверів: створення баз `db_0`..`db_f`, правила `pg_hba.conf` |
| `storage/seaweedfs-start.sh` | запуск SeaweedFS з ключем доступу застосунку з `.env` |
| `db/examples/` | приклад скрипта для перевірки відкату в `apply-sql` |
| `docs/` | Swagger-документація та схема БД |
| `tests/` | Hurl-тести (у `photos.hurl` тестові файли вбудовані в base64) |

## Запуск

Дані зберігаються в 16 базах на чотирьох серверах PostgreSQL, тому сервери зручніше запускати в Docker (див. нижче), а застосунок можна запускати і з IntelliJ IDEA:

1. Запустити лише сервери баз у режимі розробки:
   ```
   copy .env.example .env
   docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d postgres_00 postgres_01 postgres_02 postgres_03 seaweedfs
   ```
2. Зібрати і запустити застосунок (за замовчуванням читає `mapping.local.json`):
   ```
   mvn package
   set DB_PASSWORD=<пароль з .env>
   set S3_SECRET_KEY=<ключ з .env>
   java -jar target/traveler-api.jar
   ```
   | Змінна | За замовчуванням |
   |---|---|
   | `PORT` | `4567` |
   | `SHARD_MAPPING` | `mapping.local.json` |
   | `DB_USER` | `traveler` |
   | `DB_PASSWORD` | `change_me` |
   | `DB_POOL_SIZE_PER_SHARD` | `5` |
   | `S3_ENDPOINT` | `http://localhost:8333` |
   | `S3_PUBLIC_ENDPOINT` | `http://localhost:8333` |
   | `S3_BUCKET` | `traveler-photos` |
   | `S3_ACCESS_KEY` | `traveler` |
   | `S3_SECRET_KEY` | `change_me_s3` |
3. Перевірка: `http://localhost:4567/health` (у відповіді стан кожної з 16 баз і сховища фото)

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
| `docker-compose.yml` | сервіси `postgres_00`..`postgres_03` (по 4 бази на сервер), `pgcat_00`..`pgcat_03` (пулер перед кожним сервером), `seaweedfs` (сховище фото, S3 API на порту 8333), `web` (застосунок), healthcheck, ліміти ресурсів, іменовані томи |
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

- Яка база на якому сервері, записано в реєстрі сховищ (база `registry`, див. нижче). `mapping.json` лишається запасним варіантом, якщо реєстр недоступний, і оновлюється CLI `rebalance`.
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

## Реєстр сховищ

Mapping не залежить від локального файла застосунку: таблиця `shard_map (shard_key, server, url, updated_at)` лежить у базі `registry`.
`db/sharding/030_registry.sh` створює її на всіх серверах: на `postgres_00` (`REGISTRY_ROLE=primary`) заповнює 16 рядків і створює публікацію `registry_pub`,
на `postgres_01..03` створює підписку, тож копія реєстру є на кожному сервері (логічна реплікація, `wal_level=logical`).

- Застосунок читає реєстр з першого доступного сервера зі списку `SHARD_REGISTRY_URLS` (за замовчуванням `postgres_00`..`postgres_03`), якщо всі недоступні, то з `mapping.json`.
- Mapping перечитується кожні `SHARD_REGISTRY_REFRESH_MS` мс (15000) і одразу, якщо запит до бази отримав ознаку переїзду бази (див. нижче). Для змінених баз створюється новий пул, старий закривається через 10 с.
- Записує в реєстр лише CLI `rebalance` і лише на `postgres_00`. `apply-sql` теж бере mapping з реєстру.
- Поточне розміщення баз видно в `/health` (`database.mapping.servers`).

```
docker compose exec postgres_02 psql -U traveler -d registry -c "SELECT * FROM shard_map ORDER BY shard_key"
```

## CLI rebalance

Переносить одну базу `db_N` на інший сервер без зупинки застосунку:
```
docker compose run --rm --no-deps -v ./db/migrations:/migrations:ro -v ./mapping.json:/work/mapping.json web rebalance --migrations /migrations --mapping /work/mapping.json db_7 postgres_02
```

1. На цільовому сервері створюється `db_N`, до неї застосовуються `db/migrations/*.sql`, схема порівнюється з джерелом. На джерелі створюється публікація `move_db_N`, на цілі підписка з копіюванням даних.
2. CLI чекає, поки всі таблиці підписки перейдуть у стан `r` (початкова копія завершена, далі потокова реплікація).
3. На джерелі в окремій транзакції `LOCK TABLE ... IN ACCESS EXCLUSIVE MODE` на всі таблиці бази. Далі CLI порівнює кількість рядків і md5 вмісту кожної таблиці на джерелі та цілі, поки вони не збігатимуться.
4. Підписка вимикається і видаляється: копія стає основною базою. Послідовності (якщо є) переносяться через `setval`.
5. Оновлюється рядок у реєстрі на `postgres_00` і файл `mapping.json`, якщо він доступний на запис.
6. Стара база закривається: `ALTER DATABASE db_N WITH ALLOW_CONNECTIONS false` і завершення всіх її сесій, після чого блокування знімається. `REVOKE` прав тут не підходить, бо користувач застосунку є власником таблиць і суперкористувачем, а на нього `REVOKE` не діє.
7. Застосунок отримує помилку з кодом `57P01` (сесію завершено) або `55000` (база не приймає підключень), перечитує реєстр і повторює операцію вже на новому сервері.

Параметри: `--timeout` (с, за замовчуванням 60) для очікування копії та блокувань, `--drop-source` видаляє стару базу після переносу.
Якщо щось пішло не так до кроку 4, CLI видаляє підписку, нову базу та публікацію, і база лишається на старому сервері. Повторний перенос на сервер, де лишилась закрита стара копія, спочатку її видаляє.

## Фото подорожей (S3)

Фото локацій зберігаються в об'єктному сховищі з S3 API (SeaweedFS, бакет `traveler-photos`), у базі лише метадані (таблиця `photos` у базі плану). Файл не проходить через сервер застосунку: клієнт отримує підписане посилання і завантажує файл напряму в S3.

| Метод | Шлях | Що робить |
|---|---|---|
| `POST` | `/api/locations/{locationId}/photos` | перевіряє тип і розмір, створює запис зі статусом `pending`, повертає посилання на завантаження (201) |
| `POST` | `/api/photos/{id}/confirm` | перевіряє, що файл є в S3 і відповідає заявленим розміру та формату, ставить статус `uploaded` |
| `GET` | `/api/locations/{locationId}/photos` | завантажені фото локації з посиланнями на перегляд |
| `GET` | `/api/photos/{id}` | одне фото |
| `DELETE` | `/api/photos/{id}` | видаляє запис і файл (204) |

Порядок завантаження:
1. `POST /api/locations/{locationId}/photos` з тілом `{"content_type": "image/jpeg", "size_bytes": 949}`. Дозволені `image/jpeg`, `image/png`, `image/webp`, до 10 МБ.
2. `PUT` файлу на `upload_url` з заголовком `Content-Type` з відповіді. Посилання діє 5 хвилин, у підпис входять тип і розмір, тому інший тип або розмір S3 відхилить (403).
3. `POST /api/photos/{id}/confirm`. Якщо файлу ще немає, відповідь 409. Якщо розмір або перші байти файлу не відповідають заявленому формату, файл видаляється, відповідь 400.

- Посилання на перегляд (`download_url`) підписані й діють 10 хвилин, бакет закритий: без підпису S3 відповідає 403.
- Id фото має той самий останній символ, що й id локації, тому запис лежить у базі плану і `/api/photos/{id}` одразу знає базу.
- Видалення локації або плану видаляє і їхні файли в S3.
- Записи `pending`, які не підтвердили протягом години, раз на 10 хвилин видаляються з усіх баз разом із файлами (`photos.pending-ttl`, `photos.cleanup-interval`).
- `S3_ENDPOINT` застосунок використовує сам (у Docker `http://seaweedfs:8333`), `S3_PUBLIC_ENDPOINT` вписується в посилання для клієнта (`http://localhost:8333`).
- Якщо сховище недоступне, запити до фото повертають 503, решта API працює; `/health` показує стан сховища в полі `storage`.

## Event sourcing

Джерело правди — журнал подій. Потік подій — це один план разом з його локаціями, тому весь потік зберігається в базі плана (див. «Шардування»).

| Таблиця | Що містить |
|---|---|
| `event_streams` | голова потоку: id плану і номер останньої події |
| `events` | події: потік, номер у потоці, тип, дані (`jsonb`), час. Лише додавання: `UPDATE` і `DELETE` забороняє тригер |
| `travel_plans`, `locations` | проєкції для читання, їх пише лише застосунок за подіями |

| Подія | Коли |
|---|---|
| `TravelPlanCreated` | `POST /api/travel-plans` |
| `TravelPlanUpdated` | `PUT /api/travel-plans/{id}`, у `changed` перелік змінених полів |
| `TravelPlanDeleted` | `DELETE /api/travel-plans/{id}` |
| `LocationAdded` | `POST /api/travel-plans/{id}/locations` |
| `LocationUpdated` | `PUT /api/locations/{id}`, разом зі зміною порядку |
| `LocationRemoved` | `DELETE /api/locations/{id}` |
| `TravelPlanImported` | перенесення даних, що були до event sourcing (міграція `005_event_store.sql`) |

Як виконується команда (одна транзакція в базі плана):
1. Блокується рядок потоку в `event_streams` (`SELECT ... FOR UPDATE`): команди над одним планом виконуються по черзі, над різними паралельно.
2. Події потоку читаються і програються в агрегат `TravelPlanAggregate`.
3. Агрегат перевіряє команду (версії плану й локації, дати, порядок) і повертає нові події або помилку 400/404/409.
4. Події дописуються в `events`, оновлюється `event_streams`; унікальний індекс `(stream_id, stream_version)` не дасть записати дві події з одним номером.
5. Оновлюються рядки проєкцій, відповідь читається з них.

API для читання не змінився і читає проєкції. Нові запити:

| Метод | Шлях | Що повертає |
|---|---|---|
| `GET` | `/api/travel-plans/{id}/history` | усі події плану по порядку; працює і після видалення плану |
| `GET` | `/api/travel-plans/{id}/history/{version}` | план з локаціями одразу після події з цим номером |

Фото (ЛР7) не входять до потоку: файли в S3, а записи `photos` прив'язані до рядків `locations` і видаляються разом з ними.

## CLI rebuild-projections

Перебудовує `travel_plans` і `locations` з журналу в усіх 16 базах: для кожного потоку програються всі події, і рядки приводяться до отриманого стану. Рядки, які вже збігаються, не змінюються, тому фото на локаціях залишаються. Розміщення баз CLI бере з реєстру сховищ (`SHARD_REGISTRY_URLS`), а якщо реєстр недоступний, з `mapping.json`, тому після `rebalance` перебудова йде на нові сервери.

```
set DB_PASSWORD=<пароль з .env>
java -jar target/traveler-api.jar rebuild-projections --check
java -jar target/traveler-api.jar rebuild-projections
```

| Параметр або код | Значення |
|---|---|
| `--check` | нічого не змінює, лише рахує рядки, що розходяться з журналом |
| код `0` | проєкції збігаються з журналом (або перебудовані) |
| код `1` | помилка |
| код `3` | (`--check`) знайдено розбіжності |

## Тести

```
hurl --test ./tests/ --variables-file ./tests/variables.properties
```

`tests/events.hurl` перевіряє журнал: порядок і типи подій, стан після окремих подій, відсутність події при конфлікті версій, історію після видалення плану.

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

## PgCat перед серверами шардів

Пулер PgCat з ЛР4 залишено і в шардованій версії. Перед кожним сервером працює власний PgCat (`pgcat_00`..`pgcat_03`, порт 6432 у мережі Docker).
У кожному PgCat описано пули для всіх 16 баз `db_0`..`db_f`, але всі вони ведуть на свій сервер (`SHARD_HOST`). Тому після переносу бази CLI `rebalance`
PgCat не треба перенастроювати: застосунок просто переходить до PgCat нового сервера.

- Реєстр і `mapping.json` зберігають прямі адреси серверів (`postgres_NN:5432`), ними користуються CLI `apply-sql` і `rebalance` (логічна реплікація, двофазний коміт).
- Застосунок перетворює адресу сервера на адресу його PgCat за змінною `SHARD_POOLERS` (`postgres_00=pgcat_00:6432,...`) і додає `prepareThreshold=0`,
  бо в режимі пулу `transaction` наступна транзакція може потрапити на інше серверне з'єднання. Порожнє значення `SHARD_POOLERS=` вмикає прямі підключення для порівняння.
- Коли базу перенесено, PgCat старого сервера відповідає помилкою `58000` (немає доступного сервера), застосунок сприймає її як ознаку переїзду, перечитує реєстр і повторює запит.
- У `/health` поле `database.mapping.servers` показує сервер кожної бази, а `database.mapping.connections` адресу, через яку йде підключення.

| Змінна | Значення |
|---|---|
| `PGCAT_ADMIN_USER`, `PGCAT_ADMIN_PASSWORD` | адмін-консоль PgCat (база `pgcat`) |
| `PGCAT_POOL_SIZE` | з'єднань PgCat до сервера для кожної бази (5) |
| `SHARD_POOLERS` | відповідність сервер = PgCat для застосунку |

Конфігурація: `pgcat/pgcat-shard.toml.template` (загальні налаштування) і `pgcat/start-pgcat-shard.sh` (додає пули баз і підставляє паролі).
Статистика пулів одного PgCat:
```
docker compose exec pgcat_01 sh -c 'PGPASSWORD=$PGCAT_ADMIN_PASSWORD psql -h 127.0.0.1 -p 6432 -U $PGCAT_ADMIN_USER -d pgcat -c "SHOW POOLS"'
```

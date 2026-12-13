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
| `db/` | SQL-скрипти створення бази та схеми |
| `docs/` | Swagger-документація та схема БД |
| `tests/` | Hurl-тести |

## Запуск

1. Створити базу та схему:
   ```
   psql -U postgres -f db/000_create_database.sql
   psql -U postgres -d traveler -f db/001_schema.sql
   psql -U postgres -d traveler -f db/002_location_version.sql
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

## Тести

```
hurl --test ./tests/ --variables-file ./tests/variables.properties
```

## Вирішення проблем конкурентного доступу

1. **Одночасне оновлення плану.** Оптимістичне блокування: `UPDATE ... SET version = version + 1 WHERE id = ? AND version = ?`. Якщо змінено 0 рядків, сервер повертає 409 з актуальною версією.
2. **Однаковий порядковий номер локації.** Додавання локації блокує рядок плану (`SELECT ... FOR UPDATE`), тому `MAX(visit_order) + 1` рахується по черзі. Унікальний індекс `(travel_plan_id, visit_order)` гарантує відсутність дублів на рівні БД.
3. **Одночасне оновлення локації.** Кожна локація має власну версію (`locations.version`), `PUT /api/locations/{id}` вимагає `version` і повертає 409 при конфлікті. Оновлюються лише передані поля.

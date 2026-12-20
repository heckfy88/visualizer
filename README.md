# Карта интеграций

Интерактивная карта всех Spring-сервисов бизнес-процесса и того, как они общаются между собой: REST-вызовы,
топики Kafka, задачи по расписанию, структура передаваемых данных и проблемы между сервисами. Карта строится по
коду сервисов — запущенных или просто собранных в jar, — а не по трафику, поэтому полна с первой минуты: задача,
которая запускается раз в неделю, видна сразу.

```
[сервис + стартер] --GET /actuator/integrations--> [integration-map-server] --/api/*--> [UI в браузере]
```

- **`integration-map-spring-boot-starter`** (Spring Boot 3) и **`integration-map-spring-boot4-starter`** (Spring Boot 4,
  из тех же исходников) — зависимость, которую добавляют в сервис. Сразу после старта она
  один раз сканирует сервис (маппинги Spring MVC, Feign-клиенты, `@KafkaListener`, задачи `@Scheduled` и байткод
  каждого `KafkaTemplate.send(...)`), находит, какие исходящие вызовы запускает каждая точка входа, строит
  OpenAPI-схемы всех сообщений и отдаёт результат по `GET /actuator/integrations`.
- **`integration-map-server`** — собирает эти дескрипторы, объединяет их в один граф (Feign-вызов ↔ эндпоинт,
  продюсер ↔ топик ↔ консьюмер), проверяет контракты, ищет чувствительные данные, несуществующие эндпоинты и
  мёртвые топики, пошагово трассирует процессы и отдаёт API и UI.
- **`integration-map-ui`** — React-приложение (Карта · Процесс · Таблица), собирается внутрь jar сервера.

Демо — десять сервисов карточного процесса (заявка → обогащение → скоринг → карточный счёт → эмбоссирование →
выпуск карты → уведомления) с заложенными дефектами, которые карта должна найти.

## Показать карту на своих сервисах (без Docker)

Пошагово — в [docs/real-services.md](docs/real-services.md). Коротко:

```bash
./scripts/build-local.sh                                                    # jar с UI + стартер в ~/.m2
java -jar dist/integration-map-server.jar export --config=карта.yml --out=snapshot   # выгрузить дескрипторы
java -jar dist/integration-map-server.jar --snapshot=snapshot --config=карта.yml --port=8090
```

`export` один раз забирает дескрипторы работающих сервисов в папку (по JSON-файлу на сервис; можно и обычным
`curl`), а сервер в офлайн-режиме (`--snapshot`) строит карту из этой папки — без Docker, Kafka и доступа к
сервисам. Шаблон конфигурации — [docs/map.example.yml](docs/map.example.yml).

Если сервис не запустить (нужны база, Kafka, Vault) — дескриптор строится из его jar, без запуска и без стартера в
сервисе:

```bash
java -jar dist/integration-map-server.jar describe card-account-service.jar scoring-service.jar --profile=stage --out=snapshot
```

`describe` запускает `main` сервиса до загрузки контекста и останавливает его, как Spring при AOT-сборке: бины не
создаются, никто никуда не подключается. Пошагово для рабочего компьютера — [docs/at-work.md](docs/at-work.md),
подробности и ограничения — в [docs/real-services.md](docs/real-services.md#без-запуска-сервисов-дескриптор-из-jar).

## Запустить демо

Нужен запущенный Docker, которому доступно около 6 ГБ памяти.

```bash
docker compose up -d --build
```

Первая сборка скачивает зависимости Maven и npm и занимает несколько минут. Потом стартуют сразу десять JVM —
дайте им минуту-две. Откройте **http://localhost:8090**.

Проверить карту на ожидаемые связи и находки (локальные инструменты не нужны; проверка ждёт до 5 минут, пока
все сервисы пришлют данные):

```bash
docker compose --profile tools run --rm verify
```

Остановить всё (с `-v` заодно удалятся сохранённые дескрипторы):

```bash
docker compose down
```

Прямые ссылки:

- Выпуск карты: от заявки до пластика: http://localhost:8090/process?preset=card-issue
- Блокировка карты из мобильного приложения: http://localhost:8090/process?preset=card-block
- Эмбоссирование и выпуск: http://localhost:8090/process?preset=emboss-production

У каждого демо-сервиса есть Swagger UI, например http://localhost:18081/swagger-ui.html (порты 18081–18090;
reference-data — под `/reference`). Описания операций и DTO в демо-сервисах — на английском: это данные демо,
а не интерфейс карты.

### Что находит карта в демо

| Находка | Где |
|---|---|
| `CONTRACT_MISMATCH` ERROR | scoring → product-catalog: scoring требует `maxCreditLimit`, каталог отправляет `creditLimitMax` |
| `CONTRACT_MISMATCH` WARN | `card.decision.made` → notification: Kotlin-событие читает `clientPhone`, scoring его никогда не отправляет |
| `ENDPOINT_NOT_FOUND` ERROR | card-production → reference-data `GET /reference/api/v1/branches/{branchCode}/delivery-address` |
| `UNRESOLVED_TOPIC` WARN | аудит-отправка card-account (`"card.audit." + region`) |
| `NO_PRODUCER` WARN | `client.contacts.changed` |
| `NO_CONSUMER` INFO | `client.profile.updated`, `client.notification.sent` |
| `SENSITIVE_TO_EXTERNAL` WARN | scoring → credit-bureau передаёт `passportNumber`, `fullName`, `birthDate` |
| `NO_KNOWN_CALLER` INFO | четыре внутренних эндпоинта, которые на карте никто не вызывает |

Плюс два хаба (product-catalog, reference-data), две внешние системы (credit-bureau, plastic-vendor) и два
технических эндпоинта. Все ожидаемые связи и находки перечислены в `scripts/expected-demo.json`; его читают и
`verify`, и golden-тест сервера.

## Подключить стартер к сервису

1. Добавьте зависимость (Java 17+). Сервисам на Spring Boot 3.x — `integration-map-spring-boot-starter`, на
   Spring Boot 4.x — `integration-map-spring-boot4-starter` (проверено на 3.5 и 4.1):

   ```xml
   <dependency>
       <groupId>com.demo</groupId>
       <artifactId>integration-map-spring-boot-starter</artifactId>   <!-- или integration-map-spring-boot4-starter -->
       <version>0.1.0</version>
   </dependency>
   ```

   Код и тесты у вариантов общие, дескрипторы одинаковые, так что во время миграции на одной карте живут сервисы на
   обеих версиях. Без Docker оба стартера ставятся в `~/.m2` скриптом `./scripts/build-local.sh`.

2. Включите его и откройте эндпоинт. Дескриптор раскрывает внутреннюю топологию, поэтому на проде стартер лучше
   держать выключенным — проще всего так:

   ```yaml
   integration-map:
     enabled-profiles: "!prod"           # везде, кроме профиля prod; кавычки обязательны
     team: Card Production               # необязательно
     description: Собирает файлы эмбоссирования по открытым карточным счетам   # необязательно
     scan-packages: []                   # необязательно: доп. пакеты, например общая библиотека Feign-клиентов
   management:
     endpoints:
       web:
         exposure:
           include: health,integrations
   ```

   По умолчанию стартер выключен. `enabled-profiles` принимает выражения профилей Spring: `"!prod & !preprod"` —
   везде, кроме двух профилей, `dev, stage` — только в них. `enabled: true` включает стартер везде, `enabled: false`
   выключает его даже там, где профиль подходит. Подробнее — в [docs/real-services.md](docs/real-services.md).

3. Добавьте сервис в конфигурацию сервера карты (см. ниже).

Больше ничего: аннотации не нужны. Что читает стартер:

| Вид | Откуда |
|---|---|
| `REST_IN` | все обработчики `@RequestMapping` из пакетов сервиса (с context path и servlet path; аннотации на общих API-интерфейсах тоже учитываются) |
| `REST_OUT` | все бины `@FeignClient`, включая клиентов из общих библиотек; `url` и `path` с подставленными плейсхолдерами или `spring.cloud.openfeign.client.config.<name>.url` |
| `KAFKA_IN` | методы `@KafkaListener` (повторяемые, на уровне класса с `@KafkaHandler`); топики, шаблоны и группы вычисляются так же, как в Spring Kafka |
| `KAFKA_OUT` | вызовы `send(...)` у `KafkaTemplate`/`KafkaOperations`, найденные в байткоде; топик берётся из строковых констант, полей `@Value` и параметров конструктора, геттеров `@ConfigurationProperties`, полей `static final`, `ProducerRecord` или `@IntegrationInfo(topic = ...)` |
| `SCHEDULED` | методы `@Scheduled` (cron, fixed delay, fixed rate) |
| триггеры | для каждой точки входа — исходящие вызовы и отправки, до которых доходит её код (статический граф вызовов через сервисы, реализации интерфейсов, лямбды, анонимные классы, Kotlin-лямбды) |
| схемы | swagger-core (тот же движок, что у springdoc), поэтому `@Schema` и ограничения Jakarta Validation попадают в схемы; non-null свойства Kotlin — обязательные |

Безопасность: сканирование выполняется один раз, в фоновом daemon-потоке после `ApplicationReadyEvent`, никогда не
создаёт бинов, не трогает глобальное состояние swagger в springdoc (использует свой конвертер и копию
`ObjectMapper` сервиса) и превращает любой сбой в предупреждение `SCAN_FAILED`, а не в исключение. Пока
сканирование не закончено, эндпоинт отвечает 503, а сервер повторяет запрос.

**Spring Security**: откройте эндпоинт для сервера карты, например
`http.authorizeHttpRequests(a -> a.requestMatchers("/actuator/integrations").permitAll())` в профиле стенда, или
передавайте заголовок авторизации (`headers` у сервиса в конфигурации карты).

**Отдельный management-порт или base path** (`management.server.port`, `management.endpoints.web.base-path`):
задайте этому сервису `descriptor-url` в конфигурации сервера, например
`descriptor-url: http://my-service:8081/manage/integrations`.

### `@IntegrationInfo` (необязательно)

```java
@IntegrationInfo(description = "Сообщает о новой заявке", technical = false)
public void publishSubmitted(ApplicationSubmittedEvent event) { ... }

@IntegrationInfo(topic = "${app.audit-topic}", payload = AuditEvent.class)  // закрыть пробел, о котором сообщил сканер
public void publish(String region, AuditEvent event) { kafkaTemplate.send("card.audit." + region, event); }
```

Ставится на методы контроллеров, Feign-интерфейсы и их методы, слушатели, методы по расписанию и методы, которые
отправляют сообщения. `technical = true` помечает служебное, что можно скрыть. Если код и аннотация расходятся,
побеждает код и появляется предупреждение `ANNOTATION_MISMATCH`. Иначе описания берутся из swagger
`@Operation(summary)`.

## Настроить сервер

В демо `map-config/application.yml` монтируется в контейнер как `/app/config/application.yml`. После правки
нужен перезапуск, а не пересборка: `docker compose restart integration-map`. Без Docker тот же файл передаётся
через `--config=…`.

```yaml
integration-map:
  title: "Карточный процесс"              # необязательно: подпись под названием в шапке UI
  poll-interval: 30s                      # сервисы не в статусе UP опрашиваются каждые 5 с (retry-interval)
  services:
    - name: application-service           # имя на карте
      url: http://application-service:8080          # как сервер до него дотягивается, вместе с context path
      public-url: http://localhost:18081            # необязательно, для «Открыть Swagger UI»
      # descriptor-url: ...                          # необязательно, по умолчанию <url>/actuator/integrations
      # headers: { Authorization: "Bearer ${ACTUATOR_TOKEN}" }   # необязательно
  ui-path-patterns: ["/ui/**"]            # входящие REST: совпало — вызовы из UI, иначе внутренние
  technical-path-patterns: ["/internal/admin/**"]
  hub-min-callers: 3
  sensitive-field-patterns: ["(?i)passport", "(?i)^pan$", ...]
  presets: [...]
  # snapshot-dir: ./snapshot              # офлайн-режим: брать дескрипторы из папки, сервисы не опрашивать
```

### Добавить сценарий

Сценарий — это имя и точка входа; процесс трассируется от неё автоматически, руками его никто не рисует.

```yaml
  presets:
    - id: card-issue
      name: "Выпуск карты: от заявки до пластика"
      description: "..."
      entry: { service: application-service, method: POST, path: /ui/api/v1/card-applications }
    - id: decisions
      name: "Что происходит после решения"
      entry: { topic: card.decision.made }
    - id: nightly-embossing
      name: "Ночное эмбоссирование"
      entry: { service: embossing-service, operation: "SCHEDULED:EmbossBatchJob#buildNightlyBatch" }
```

Во вкладке «Процесс» трассировать можно от любой операции, а «Сохранить как сценарий» копирует такой YAML.
Сценарий, чьей точки входа больше нет, остаётся в списке — помеченным как сломанный, с причиной.

### Командная строка

```bash
java -jar integration-map-server.jar [--config=карта.yml] [--snapshot=папка] [--port=8080]
java -jar integration-map-server.jar export [--config=карта.yml] [--out=snapshot] [--header="Имя: значение"] [имя=]URL...
java -jar integration-map-server.jar describe СЕРВИС.jar... [--out=snapshot] [--profile=ПРОФИЛЬ] [--свойство=значение]...
java -jar integration-map-server.jar --help
```

Остальные параметры передаются в Spring как есть, например `--integration-map.read-timeout=20s`.

### API

| | |
|---|---|
| `GET /api/graph` | сервисы, операции, топики, внешние системы, связи (статус, контракт, чувствительные поля), проблемы, сценарии, статистика; `mode` — `LIVE` или `SNAPSHOT` |
| `GET /api/trace?from=<service>\|<operationId>` или `from=topic:<name>` | активации по шагам, связи (`possible`, `inferred`, `loop`), шаги |
| `GET /api/descriptors/{service}` | исходный дескриптор |
| `POST /api/refresh` | опросить все сервисы сейчас (в офлайн-режиме — перечитать папку) |
| `GET /api/status` | `{servicesConfigured, servicesUp, operations, links, issuesBySeverity, issuesByCode}` |

Все поля описаны в TypeScript-типах UI (`integration-map-ui/src/api/types.ts`).

## Проверки

| Код | Важность | Когда |
|---|---|---|
| `ENDPOINT_NOT_FOUND` | ERROR | Feign-вызов к известному сервису, подходящего эндпоинта нет |
| `CONTRACT_MISMATCH` | ERROR / WARN | получатель требует поле, которого нет у отправителя (ERROR), читает необязательное, которого нет (WARN; в REST-запросах это нормально), типы различаются (ERROR), отправитель шлёт значения enum, которых получатель не знает (WARN) |
| `NO_PRODUCER` | WARN | топик читают, но ни один известный сервис в него не пишет |
| `NO_CONSUMER` | INFO | в топик пишут, но на карте его никто не читает |
| `SENSITIVE_TO_EXTERNAL` | WARN | чувствительные поля уходят во внешнюю систему |
| `NO_KNOWN_CALLER` | INFO | внутренний не технический эндпоинт, который на карте никто не вызывает |
| `SERVICE_UNREACHABLE` | WARN | сервис недоступен (показаны последние данные) или данных нет |
| `UNRESOLVED_TOPIC`, `UNRESOLVED_URL`, `ANNOTATION_MISMATCH` | WARN | сообщает библиотека, с местом в коде и подсказкой |
| `UNKNOWN_PAYLOAD`, `TRIGGERS_INCOMPLETE` | INFO | сообщает библиотека |
| `SCAN_FAILED` | ERROR | сообщает библиотека |

## Слепые зоны

Карта читает объявления и байткод, поэтому не видит:

- работу, переданную через события Spring, рефлексию или таблицу в базе (задача по расписанию, которая забирает
  строки, показывается как «продолжение по расписанию» — это предположение);
- топики и URL, вычисляемые во время выполнения (конкатенация строк, параметры метода, `send(Message)`,
  `sendDefault`), — о них приходит предупреждение с подсказкой указать их через `@IntegrationInfo`;
- вызовы через интерфейсы JDK или библиотек, реализованные кодом приложения (например, `Runnable.run()`,
  вызываемый executor'ом), прослеживаются, только если код приложения сам создаёт вложенный/анонимный класс или
  лямбду;
- не входит в v1: шлюзы, прокси и переписывание URL (вызовы считаются прямыми); RestTemplate, WebClient и
  RestClient; паттерн outbox; Spring Cloud Stream; WebFlux; перехватчики во время выполнения; вход в UI;
  сервисы на Spring Boot 2.7 (javax).

Перестраховка: виртуальный вызов идёт во все реализации из приложения, поэтому трассировка может показать ветку,
которая для конкретного входа никогда не выполняется.

## Что дальше

- Шлюзы и прокси: читать конфигурацию маршрутизации (Spring Cloud Gateway, nginx, Istio) и переписывать URL
  перед сопоставлением.
- Вызовы RestTemplate, WebClient и RestClient с константными URL — тем же анализом байткода.
- Maven-плагин, который запускает сканер core на этапе сборки (`integration-map-core` для этого не зависит от
  Spring Boot), и проверка в CI, которая падает на новых неразрешённых местах.
- Описания и пересказ процессов по трассировкам, написанные агентом и проверенные человеком.
- Обнаружение сервисов на стенде (метки Kubernetes или сервисы, сами присылающие дескриптор) вместо статического
  списка.
- Аннотации классификации данных на уровне полей вместо шаблонов имён.
- Перенести ASM внутрь jar core (shade), если версия ASM в сервисе когда-нибудь будет конфликтовать.

## Структура репозитория

```
pom.xml                                 родительский: модули, BOM, версии (Spring Boot 3.5.16, Spring Cloud 2025.0.3, ...)
integration-map-core/                   модель дескриптора, JSON, анализ байткода (ASM); без Spring Boot
integration-map-spring-boot-starter/    автоконфигурация, сборщики, схемы, actuator-эндпоинт (+ тесты на фикстурах); Spring Boot 3
integration-map-spring-boot4-starter/   те же исходники и тесты, собранные на Spring Boot 4.1 (свой parent; без -Dno-boot4 входит в сборку)
integration-map-server/                 сбор, граф, проверки, трассировка, REST API, export, офлайн-режим, раздаёт UI (+ golden-тест)
integration-map-ui/                     React + TypeScript + Vite, @xyflow/react, elkjs, Tailwind
demo/                                   10 демо-сервисов (один на Kotlin)
map-config/application.yml              конфигурация сервера для демо: сервисы, сценарии, правила
docs/real-services.md                   как показать карту на своих сервисах без Docker
docs/at-work.md                         пошагово: карта из jar сервисов, которые не запустить
docs/map.example.yml                    шаблон конфигурации для своих сервисов
scripts/build-local.sh                  сборка без Docker: dist/integration-map-server.jar и стартер в ~/.m2
scripts/verify.mjs                      живая проверка демо (Node 18+, без зависимостей)
scripts/expected-demo.json              ожидаемые связи и находки демо
Dockerfile, docker-compose.yml, .env    одна многоэтапная сборка; Kafka + 10 сервисов + сервер карты
DECISIONS.md, PROGRESS.md               решения там, где спецификация оставляла выбор; этапы
```

## Разработка

Нужны JDK 21, Maven 3.9+ и Node 22.

```bash
mvn test
```

`mvn test` гоняет тесты стартера дважды — на Spring Boot 3.5 и на 4.1 (модуль `integration-map-spring-boot4-starter`;
первая сборка скачивает Spring Boot 4). `-Dno-boot4` его пропускает — так собирается Docker-демо.

UI в режиме разработки (горячая перезагрузка, `/api` проксируется на :8090, где работает демо в Docker):

```bash
cd integration-map-ui && npm ci && npm run dev
```

`npm run dev:mock` запускает UI на встроенных примерах данных, без сервера.

Базовые образы, зеркало Maven (`MAVEN_MIRROR_URL`) и реестр npm (`NPM_REGISTRY`) задаются в `.env` — для сборки в
закрытой сети; во время работы UI ничего не грузит с CDN.

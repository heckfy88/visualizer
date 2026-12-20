# Карта на своих сервисах — без Docker

Как показать карту интеграций на настоящих сервисах: подключить к ним стартер, один раз выгрузить данные и
открыть карту на любом ноутбуке — без Docker, Kafka и доступа к сервисам во время показа.

## Как это работает

```
сервис + стартер ──GET /actuator/integrations──▶ export ──▶ папка snapshot/ (по JSON-файлу на сервис)
                                                                       │
                    java -jar integration-map-server.jar --snapshot=snapshot ──▶ UI http://localhost:8090
```

1. **Стартер** (`integration-map-spring-boot-starter` для Spring Boot 3, `integration-map-spring-boot4-starter` для
   Spring Boot 4) — зависимость, которую добавляют в сервис. Сразу после
   старта он один раз сканирует сервис: контроллеры Spring MVC, Feign-клиенты, `@KafkaListener`, `@Scheduled`,
   байткод всех `KafkaTemplate.send(...)`, схемы DTO. Трафик для этого не нужен, ничего не перехватывается,
   бины не создаются; сканирование идёт в фоне, ошибки становятся предупреждениями. Результат — **дескриптор**
   (JSON) — сервис отдаёт по `GET /actuator/integrations`.
2. **Сервер карты** собирает дескрипторы всех сервисов и сам строит граф: связывает Feign-вызовы с эндпоинтами,
   продюсеров с консьюмерами через топики, сравнивает контракты, ищет проблемы и строит процессы. Всё, что видно
   в UI, вычисляется только из дескрипторов.
3. Поэтому дескрипторы можно **выгрузить один раз** (команда `export` или просто `curl`) и показывать карту из
   папки с файлами — это **офлайн-режим** («снимок»). Сервер в этом режиме сервисы не опрашивает.

## Что нужно

- Сервисы: Spring Boot 3.x или 4.x, Java 17+ (проверено на 3.5 и 4.1). Spring Boot 2.7 (javax) не поддерживается.
- Для сборки: JDK 21, Maven 3.9+, Node 20+. Для показа — только Java 21.

## 1. Собрать

```bash
./scripts/build-local.sh
```

Получится:

- `dist/integration-map-server.jar` — сервер карты с UI внутри (один файл, около 25 МБ);
- два стартера в локальном Maven-репозитории `~/.m2`: `com.demo:integration-map-spring-boot-starter:0.1.0`
  (Spring Boot 3) и `com.demo:integration-map-spring-boot4-starter:0.1.0` (Spring Boot 4).

На Windows или вручную — те же шаги:

```bash
cd integration-map-ui && npm ci && npm run build && cd ..
mkdir -p integration-map-server/src/main/resources/static
cp -R integration-map-ui/dist/. integration-map-server/src/main/resources/static/
mvn -DskipTests -pl integration-map-core,integration-map-spring-boot-starter,integration-map-spring-boot4-starter,integration-map-server -am install
```

Если сервисы собираются в CI из корпоративного Nexus/Artifactory, опубликуйте туда стартер вместе с core и
родительским pom (`-am` включает их все; `nexus` — id сервера с паролем из `settings.xml`):

```bash
mvn -DskipTests -pl integration-map-core,integration-map-spring-boot-starter,integration-map-spring-boot4-starter -am deploy \
    -DaltDeploymentRepository=nexus::https://nexus.example.local/repository/maven-releases/
```

## 2. Подключить стартер к сервисам

Стартер есть в двух вариантах — по версии Spring Boot сервиса. Код у них один и тот же (вариант для Boot 4 собирается
из тех же исходников), тесты одни и те же, дескрипторы получаются одинаковые:

| Сервис | artifactId |
|---|---|
| Spring Boot 3.x | `integration-map-spring-boot-starter` |
| Spring Boot 4.x | `integration-map-spring-boot4-starter` |

```xml
<dependency>
    <groupId>com.demo</groupId>
    <artifactId>integration-map-spring-boot-starter</artifactId>   <!-- на Spring Boot 4: integration-map-spring-boot4-starter -->
    <version>0.1.0</version>
</dependency>
```

Gradle: `implementation("com.demo:integration-map-spring-boot-starter:0.1.0")` (или `…-boot4-starter…`) и
`mavenLocal()` в `repositories`.

Во время миграции на одной карте спокойно живут сервисы на обеих версиях. Когда сервис переезжает на Spring Boot 4,
в нём меняется только `artifactId`; настройки остаются прежними.

На Spring Boot 4 сервис пишет JSON через Jackson 3, а схемы стартер строит на Jackson 2 (на нём работает
swagger-core). Если сервис меняет имена полей в JSON, задайте это свойством
`spring.jackson.property-naming-strategy` (например, `SNAKE_CASE`) — стартер его учтёт. Стратегия, заданная только
в коде (`JsonMapperBuilderCustomizer`), в схемы не попадёт.

Настройки. Дескриптор раскрывает внутреннюю топологию, поэтому на проде стартер лучше держать выключенным — для
этого есть `enabled-profiles`:

```yaml
spring:
  application:
    name: card-account-service          # обязательно: это имя сервиса на карте
integration-map:
  enabled-profiles: "!prod"             # включён везде, кроме профиля prod (по умолчанию выключен)
  team: Карточный процессинг            # необязательно
  description: Открывает карточные счета и блокирует карты   # необязательно
  scan-packages: []                     # необязательно: доп. пакеты, например общая библиотека Feign-клиентов
management:
  endpoints:
    web:
      exposure:
        include: health,info,integrations
```

Где стартер работает:

| Настройка | Где работает |
|---|---|
| ничего не задано | нигде (по умолчанию) |
| `enabled-profiles: "!prod"` | везде, кроме профиля `prod`, в том числе при локальном запуске без профилей |
| `enabled-profiles: "!prod & !preprod"` | везде, кроме `prod` и `preprod` |
| `enabled-profiles: dev, stage` | только в `dev` и `stage` |
| `enabled: true` | везде |
| `enabled: false` | нигде, даже если профиль подходит под `enabled-profiles` |

- Кавычки вокруг `"!prod"` обязательны: без них YAML примет `!prod` за тег. В `.properties` кавычки не нужны.
- Значения через запятую — это «или»: `"!prod, !preprod"` включит стартер и на проде (там не активен `preprod`).
  Чтобы исключить несколько профилей, соединяйте их через `&`.
- Если стенды отличаются не профилями Spring, а настройками развёртывания, задайте переменную окружения
  `INTEGRATIONMAP_ENABLED=true` только на тестовых стендах.

Аннотации не нужны. Где карта видит неоднозначность (например, топик собирается из строк во время выполнения),
она покажет предупреждение с подсказкой: такие места можно уточнить аннотацией `@IntegrationInfo(topic = "...")`.

Если есть Spring Security — откройте эндпоинт (`.requestMatchers("/actuator/integrations").permitAll()` в профиле
стенда) или передавайте заголовок авторизации (см. `headers` ниже).

Проверка — после старта сервиса:

```bash
curl -s http://card-account-service:8080/actuator/integrations | head -c 300
```

- `200` и JSON с `"formatVersion"` — всё работает;
- `503` — сервис ещё сканирует себя, повторите через несколько секунд;
- `404` — стартер не подключён или не включён на этом стенде (`enabled` / `enabled-profiles`), либо `integrations`
  нет в `exposure.include`.

## 3. Описать карту

Скопируйте [`docs/map.example.yml`](map.example.yml), например в `карта.yml`, и перечислите сервисы:

```yaml
integration-map:
  services:
    - name: card-account-service                         # имя на карте
      url: http://card-account-service.test.local:8080   # откуда брать дескриптор (с context path)
```

**Имена важны.** Вызов одного сервиса другим карта сопоставляет по хосту URL Feign-клиента: он должен совпасть
с именем сервиса на карте, с хостом из его `url` или с первой частью DNS-имени (`card-account-service.cards.svc`
→ `card-account-service`). Если URL нет, используется `name` Feign-клиента. Поэтому берите имена, по которым
сервисы зовут друг друга: `spring.application.name`, имя в Kubernetes или Eureka. Вызов, который не совпал ни с
одним сервисом, показывается как внешняя система — это подсказка, что сервис забыли добавить или назвали иначе.

Там же задаются сценарии (именованные процессы), шаблоны UI-эндпоинтов и чувствительные поля — всё
необязательно.

## 4. Выгрузить дескрипторы

```bash
java -jar integration-map-server.jar export --config=карта.yml --out=snapshot
```

```
Выгружаю дескрипторы: 3 сервиса → /home/me/map/snapshot
  ✓ card-account-service      8 операций, 1 предупреждение  → card-account-service.json
  ✓ scoring-service           4 операции  → scoring-service.json
  ✗ notification-service      соединение отклонено или хост недоступен

Выгружено 2 из 3.
```

Команду можно повторять: файлы перезаписываются. Код выхода `0` — выгружены все, `1` — не все.

Без конфигурации — адреса прямо в командной строке (имя возьмётся из дескриптора):

```bash
java -jar integration-map-server.jar export --out=snapshot \
    http://card-account-service:8080 scoring=https://scoring.test.local/scoring
```

Если actuator закрыт авторизацией — `--header="Authorization: Bearer $TOKEN"` или `headers` в конфигурации; если
он на отдельном порту — `descriptor-url`; если сервис доступен только внутри кластера —
`kubectl port-forward svc/<сервис> 18080:8080` и `url: http://localhost:18080`.

**Можно и без jar** — например, с jump-хоста, где есть только `curl`. Нужен один файл на сервис:

```bash
mkdir -p snapshot
curl -sf http://card-account-service:8080/actuator/integrations -o snapshot/card-account-service.json
curl -sf http://scoring-service:8080/actuator/integrations      -o snapshot/scoring-service.json
```

Имя файла — имя сервиса на карте; если в `карта.yml` такого имени нет, берётся имя из самого дескриптора.

## 5. Показать

```bash
java -jar integration-map-server.jar --snapshot=snapshot --config=карта.yml --port=8090
```

Откройте **http://localhost:8090**. В шапке — значок «Снимок» с датой выгрузки. Для показа на другом компьютере
достаточно скопировать три вещи: `integration-map-server.jar`, `карта.yml` и папку `snapshot/` — сеть не нужна.

- Кнопка «Обновить» перечитывает папку: можно положить туда новые файлы, не перезапуская сервер.
- Сервис из `карта.yml` без файла показывается как «нет данных» с подсказкой; файлы без записи в `карта.yml`
  добавляются на карту автоматически.
- Ссылки на сценарии: `http://localhost:8090/process?preset=<id>`.
- `--config` необязателен: без него карта строится только по файлам (без сценариев и правил).

## Живой режим без Docker

Если с ноутбука есть доступ к сервисам, сервер может опрашивать их сам — каждые 30 секунд:

```bash
java -jar integration-map-server.jar --config=карта.yml --port=8090
```

Последние полученные дескрипторы он хранит в `./data/descriptors` — это тоже готовая папка снимка.

## Если что-то не так

| Что видно | В чём дело |
|---|---|
| `HTTP 404` при выгрузке | стартер не подключён или не включён на этом стенде (`integration-map.enabled` / `enabled-profiles` — проверьте активный профиль), `integrations` не открыт в `management.endpoints.web.exposure.include`; либо actuator на другом порту — задайте `descriptor-url` |
| `HTTP 401` / `HTTP 403` | нужна авторизация — `headers` в конфигурации или `--header` |
| `HTTP 503` | сервис ещё сканирует себя — повторите через несколько секунд |
| «ответ не похож на дескриптор» | по адресу отвечает что-то другое (страница входа, gateway) — проверьте `url` |
| у сервиса на карте нет связей | имя на карте не совпадает с тем, как его вызывают другие (см. «Имена важны») |
| вызов ушёл во «внешнюю систему», хотя сервис есть на карте | то же: хост в URL клиента не совпал с именем или `url` сервиса |
| топики не соединились | топик вычисляется во время выполнения — смотрите предупреждение `UNRESOLVED_TOPIC` и укажите `@IntegrationInfo(topic = ...)` |
| два сервиса с именем `application` | в сервисах не задан `spring.application.name` |

Чего карта не видит вообще (RestTemplate, WebClient, gateway с переписыванием URL, Spring Cloud Stream и т. п.) —
в разделе «Слепые зоны» [README](../README.md#слепые-зоны).

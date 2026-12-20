# Как пользоваться на работе: карта из jar сервисов

Для случая, когда сервисы не поднять ни локально, ни в Docker (им нужны база, Kafka, Vault, другие сервисы), а
добавить в них стартер и выкатить на стенд нельзя или долго. Карта строится из собранных jar: сервисы не
запускаются, в их код и зависимости ничего не добавляется, к базе, Kafka и сети никто не подключается.

Понадобятся:

- **Java 21** — на ней работает карта;
- **jar карты** `integration-map-server.jar` — шаг 0;
- **jar сервисов** на Spring Boot 3.x или 4.x — шаг 1.

## 0. Jar карты

Собирается из этого репозитория. Нужны JDK 21, Maven 3.9+ и Node 20+:

```bash
./scripts/build-local.sh
```

Готовый файл — `dist/integration-map-server.jar` (около 35 МБ). В нём всё: UI, команда `describe` и стартеры для
Spring Boot 3 и 4. Поэтому его можно собрать на другом компьютере и просто перенести. На Windows скрипт запускается
в Git Bash; шаги вручную — в [real-services.md](real-services.md#1-собрать).

Если сборка падает на `npm ci` с `E401` / `Incorrect or missing password`, значит, npm не может войти в реестр пакетов:

- проверьте, какой реестр настроен: `npm config get registry`;
- если это корпоративный реестр — войдите в него (`npm login --registry=<адрес реестра>`) или обновите токен в
  `~/.npmrc`;
- частая причина — старый токен для `registry.npmjs.org` в `~/.npmrc`: удалите эту строку.

Если до реестра не достучаться совсем, соберите jar дома и принесите файл.

## 1. Jar сервисов

Нужен «толстый» jar, который собирает spring-boot-maven-plugin, — тот же, что уходит на стенд. В проекте сервиса:

```bash
mvn -DskipTests package
```

Jar появится в `target/`, например `target/card-account-service.jar`. Подойдёт и jar из CI или Nexus. Если сервис
собирается в образ через Jib и такого jar нет, используйте `--classpath` (см.
[real-services.md](real-services.md#без-запуска-сервисов-дескриптор-из-jar)).

## 2. Построить дескрипторы

```bash
java -jar integration-map-server.jar describe путь/к/card-account-service.jar путь/к/scoring-service.jar --profile=stage --out=snapshot
```

```
Строю дескрипторы без запуска сервисов: 2 сервиса → /home/me/map/snapshot
  ✓ card-account-service.jar  8 операций, 1 предупреждение  → card-account-service.json  (Spring Boot 3.5.16, 1 с)
  ✓ scoring-service.jar       4 операции  → scoring-service.json  (Spring Boot 3.5.16, 1 с)

Готово 2 из 2.
```

На сервис уходит секунда-две. Версию Spring Boot команда определяет сама. При повторном запуске файлы
перезаписываются.

Настройки берутся из `application.yml` внутри jar. То, что на стенде приходит снаружи (переменные окружения,
ConfigMap), передайте сами:

- `--profile=stage` — активный профиль (как `spring.profiles.active`);
- `--свойство=значение` — любое свойство, например `--spring.application.name=card-account-service`;
- `--spring.config.additional-location=file:./stage.yml` — целый файл настроек.

Важнее всего три вещи:

- `spring.application.name` — имя сервиса на карте;
- адреса Feign-клиентов: вызов соединится с сервисом, только если хост в адресе совпадёт с его именем на карте (см.
  «Имена важны» в [real-services.md](real-services.md#3-описать-карту));
- топики Kafka: по ним соединяются отправители и слушатели.

## 3. Показать

```bash
java -jar integration-map-server.jar --snapshot=snapshot --port=8090
```

Откройте http://localhost:8090. Для показа на другом компьютере достаточно jar карты и папки `snapshot/`. Сценарии
процессов и правила задаются в `карта.yml` и подключаются через `--config=карта.yml` (см.
[real-services.md](real-services.md#3-описать-карту)).

## Как это работает

Команда распаковывает jar во временную папку и запускает `main` сервиса в отдельной JVM. Сразу после загрузки
контекста она его останавливает, как это делает Spring при AOT-сборке. Настройки, профили и условия
(`@Profile`, `@ConditionalOn…`) применяются, определения бинов регистрируются, но бины сервиса не создаются. Дальше
работает тот же сканер, что в стартере. На демо дескрипторы из jar совпадают с выгруженными у работающих сервисов
байт в байт.

## Если что-то не так

При ошибке команда пишет причину одной строкой и путь к журналу запуска.

| Что видно | Что сделать |
|---|---|
| «нет Start-Class» | это не jar Spring Boot: соберите его через `mvn package` (spring-boot-maven-plugin) |
| `ConfigDataResourceNotFoundException`, `Could not resolve placeholder` | сервису не хватает настройки или файла: передайте её через `--свойство=значение`, профиль или файл |
| ошибка про Config Server, Vault или Consul | сервис обращается к ним ещё до загрузки контекста: соберите настройки в файл и передайте его вместо настроек из jar — `--spring.config.location=file:./describe.yml` |
| `UnsupportedClassVersionError` | сервис собран под Java новее 21 — укажите другую: `--java=путь/к/java` |
| сервис на карте называется `application` | не задан `spring.application.name` — передайте `--spring.application.name=…` |
| вызов ушёл во «внешнюю систему» | хост в адресе Feign-клиента не совпал с именем сервиса на карте |

По сравнению с работающим сервисом в дескрипторе из jar нет:

- значений, которые вычисляет только работающий код, например топика из `@PostConstruct` (вместо него будет
  предупреждение);
- SpEL со ссылками на бины;
- префиксов путей из `WebMvcConfigurer`;
- настроек ObjectMapper из кода: учитывается только `spring.jackson.property-naming-strategy`.

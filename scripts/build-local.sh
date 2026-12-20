#!/usr/bin/env bash
# Сборка без Docker.
#   dist/integration-map-server.jar — сервер карты с UI внутри (нужна Java 21, чтобы запустить);
#   ~/.m2 — стартеры для ваших сервисов: com.demo:integration-map-spring-boot-starter:0.1.0 (Spring Boot 3)
#           и com.demo:integration-map-spring-boot4-starter:0.1.0 (Spring Boot 4).
# Нужны JDK 21, Maven 3.9+ и Node 20+. Демо-сервисы не собираются.
set -euo pipefail
cd "$(dirname "$0")/.."

echo "1/3  UI (npm ci, vite build)"
(cd integration-map-ui && npm ci --no-audit --no-fund && npm run build)

echo "2/3  Maven: core, стартеры для Spring Boot 3 и 4, сервер (стартеры ставятся в локальный репозиторий ~/.m2)"
rm -rf integration-map-server/src/main/resources/static
mkdir -p integration-map-server/src/main/resources/static
cp -R integration-map-ui/dist/. integration-map-server/src/main/resources/static/
mvn -B --no-transfer-progress -DskipTests \
    -pl integration-map-core,integration-map-spring-boot-starter,integration-map-spring-boot4-starter,integration-map-server -am install

echo "3/3  dist/"
mkdir -p dist
cp integration-map-server/target/integration-map-server.jar dist/integration-map-server.jar

cat <<'EOF'

Готово.
  dist/integration-map-server.jar      сервер карты с UI
  ~/.m2/.../integration-map-spring-boot-starter/0.1.0    стартер для сервисов на Spring Boot 3
  ~/.m2/.../integration-map-spring-boot4-starter/0.1.0   стартер для сервисов на Spring Boot 4

Дальше — docs/real-services.md. Коротко:
  java -jar dist/integration-map-server.jar export --config=карта.yml --out=snapshot
  java -jar dist/integration-map-server.jar --snapshot=snapshot --config=карта.yml --port=8090
Если сервис не запустить — дескриптор из его jar, без запуска:
  java -jar dist/integration-map-server.jar describe путь/к/сервису.jar --out=snapshot
EOF

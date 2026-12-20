package com.demo.integrationmap.server.cli;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Short command-line options of the jar, turned into Spring properties. Everything else ({@code --server.port=…},
 * {@code --integration-map.…=…}) is passed to Spring unchanged.
 */
public final class Cli {

    public static final String USAGE = """
            Карта интеграций.

            Показать карту (UI на http://localhost:8080):
              java -jar integration-map-server.jar [--config=карта.yml] [--snapshot=папка] [--port=8080]

                --config=ФАЙЛ     конфигурация карты: сервисы, сценарии, правила (как map-config/application.yml)
                --snapshot=ПАПКА  офлайн-режим: взять дескрипторы из папки, сервисы не опрашивать
                --port=ПОРТ       порт UI, по умолчанию 8080

            Выгрузить дескрипторы работающих сервисов в папку:
              java -jar integration-map-server.jar export [--config=карта.yml] [--out=snapshot]
                                                          [--header="Имя: значение"]... [имя=]URL...

                --config=ФАЙЛ     взять список сервисов (name, url, descriptor-url, headers) из конфигурации
                --out=ПАПКА       куда писать <сервис>.json, по умолчанию ./snapshot
                --header=…        заголовок для всех запросов, например "Authorization: Bearer …"
                URL               адрес сервиса (с context path); имя возьмётся из дескриптора
                имя=URL           то же с явным именем

            Построить дескрипторы из jar, не запуская сервисы (без БД, Kafka и доступа к сети):
              java -jar integration-map-server.jar describe СЕРВИС.jar... [--out=snapshot] [--profile=ПРОФИЛЬ]
                                                            [--свойство=значение]...

                СЕРВИС.jar        jar сервиса на Spring Boot 3.x или 4.x, как его собирает mvn package
                --out=ПАПКА       куда писать <сервис>.json, по умолчанию ./snapshot
                --profile=…       активные профили сервиса (spring.profiles.active)
                --свойство=…      настройка сервиса, например --spring.application.name=card-service
                --main-class=…    главный класс, если в jar нет Start-Class
                --classpath=…     вместо jar: классы и библиотеки сервиса, например
                                  target/classes:target/dependency/* (вместе с --main-class)
                --boot=3|4        версия Spring Boot, если её не видно по библиотекам
                --java=ПУТЬ       другая java для сервиса (по умолчанию та же, что запускает карту)
            """;

    /** What {@code --config=…} becomes. */
    public static final String CONFIG_PREFIX = "--spring.config.additional-location=";

    private Cli() {
    }

    /** Thrown for a bad option; the message is for the user. */
    public static final class UsageException extends RuntimeException {
        public UsageException(String message) {
            super(message);
        }
    }

    public static boolean wantsHelp(String[] args) {
        for (String arg : args) {
            if (arg.equals("--help") || arg.equals("-h") || arg.equals("help")) {
                return true;
            }
        }
        return false;
    }

    /** Server mode: the short options as Spring properties. */
    public static String[] serverArgs(String[] args) {
        List<String> result = new ArrayList<>();
        for (String arg : args) {
            String converted = common(arg);
            if (converted != null) {
                result.add(converted);
            } else if (arg.startsWith("--snapshot=")) {
                Path dir = Path.of(value(arg)).toAbsolutePath().normalize();
                if (!Files.isDirectory(dir)) {
                    throw new UsageException("Папка снимка не найдена: " + dir);
                }
                result.add("--integration-map.snapshot-dir=" + dir);
            } else {
                result.add(arg);
            }
        }
        return result.toArray(String[]::new);
    }

    /** {@code --config} and {@code --port}, shared by both modes; null for other arguments. */
    static String common(String arg) {
        if (arg.startsWith("--config=")) {
            Path path = Path.of(value(arg)).toAbsolutePath().normalize();
            if (!Files.isRegularFile(path) && !Files.isDirectory(path)) {
                throw new UsageException("Файл конфигурации не найден: " + path);
            }
            // a file: URI, so Windows paths and non-ASCII names (карта.yml) work; a folder URI ends with "/"
            return CONFIG_PREFIX + path.toUri();
        }
        if (arg.startsWith("--port=")) {
            String port = value(arg);
            if (!port.matches("\\d{1,5}")) {
                throw new UsageException("Порт должен быть числом: " + port);
            }
            return "--server.port=" + port;
        }
        return null;
    }

    static String value(String arg) {
        String value = arg.substring(arg.indexOf('=') + 1).trim();
        if (value.isEmpty()) {
            throw new UsageException("Пустое значение: " + arg);
        }
        return value;
    }

    public static void printUsage(PrintStream out) {
        out.print(USAGE);
    }
}

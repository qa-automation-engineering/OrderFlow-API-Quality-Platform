# OrderFlow — платформа автоматизированного тестирования Backend API

**Java 21 · Распределённые системы · Контрактное тестирование и отказоустойчивость**

[English](README.md) · [Отчёт о тестировании](https://qa-automation-engineering.github.io/OrderFlow-API-Quality-Platform/) · [Релизы](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/releases) · [Архитектура](docs/system-architecture.md) · [API](contracts/openapi.yaml) · [Результаты](EVIDENCE_INDEX.md)

OrderFlow — полноценный синтетический backend маркетплейса и собственный Java-фреймворк тестирования. Пять микросервисов реализуют жизненный цикл заказа: резервирование товара, оплату, доставку, отмену, компенсации и восстановление после сбоев.

**Выбор языков:** Java 21 — язык пяти серверных сервисов, модели предметной области и фреймворка автотестов. Строгая типизация и единая экосистема Spring Boot/JVM позволяют согласованно сопровождать контракты, инварианты и интеграционные проверки. Python используется для вспомогательной автоматизации, проверок результатов и обработки отчётности, а не для основных backend-автотестов.

Статус релиза: на 11 декабря 2026 года v0.1.0 находится в черновике; проверенный исходный код и отчёт уже доступны.

## Подтверждённые результаты

| Проверка | Результат |
|---|---:|
| Тестовые сценарии | 210 |
| Исполнения в трёх чистых окружениях | 630/630 |
| Ошибки и пропуски | 0 |
| Контрольные сервисные дефекты | 8/8 |
| HTTP-операции | 34 |
| Pact Provider | 3/3 |
| Покрытие ядра (строки / ветви) | 96,4% / 88,0% |
| Покрытие фреймворка | 91,0% / 96,9% |
| Техническая приёмка | PASS |

[GitHub Actions](https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform/actions/runs/48614143278) · [Результаты JSON](docs/evidence/results.json) · [Каталог проверок](docs/evidence/scenarios.csv).

## Архитектура и технологии

Java 21, Spring Boot, REST Assured, TestNG, Kafka, PostgreSQL, Redis, gRPC, OpenAPI, Pact, Testcontainers, Docker Compose, WireMock, Allure, JaCoCo, Prometheus, Grafana и Jaeger. Python используется для проверки контрактов, отчётности и контроля качества.

Проверяются денежные и товарные инварианты, идемпотентность, согласованность межсервисных событий, гонки отмены и отгрузки, компенсации, ограниченные повторные попытки, DLT и карантин. [Подробная архитектура](docs/system-architecture.md).

## Запуск

JDK 21, Docker Compose v2, Python 3, доступ к репозиториям зависимостей. Maven Wrapper включён.

~~~bash
git clone https://github.com/qa-automation-engineering/OrderFlow-API-Quality-Platform.git
cd OrderFlow-API-Quality-Platform
./scripts/run-lab.sh full
~~~

Windows: `.\scripts\run-lab.ps1 -Profile full`.

Стенд создаёт изолированное окружение, выполняет тесты, сохраняет результаты и удаляет собственные временные контейнеры и тома. [Инструкция](docs/quick-start.md).

## Документация

[Архитектура](docs/system-architecture.md) · [Стратегия тестирования](docs/test-strategy.md) · [API](docs/api-specification.md) · [Модель данных](docs/database-model.md) · [События](docs/event-catalog.md) · [Восстановление](docs/recovery-runbook.md) · [Результаты](EVIDENCE_INDEX.md).

Лицензия MIT. Проект использует синтетические данные и локальные имитаторы внешних зависимостей.

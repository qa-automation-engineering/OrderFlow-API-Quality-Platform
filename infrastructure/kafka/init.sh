#!/usr/bin/env bash
set -euo pipefail
for i in {1..60}; do
  if /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --list >/dev/null 2>&1; then break; fi
  if [[ "$i" = 60 ]]; then echo 'Kafka readiness timed out' >&2; exit 1; fi
  sleep 2
done
for topic in orderflow.commands.v1 orderflow.events.v1 orderflow.commands.v1.DLT orderflow.events.v1.DLT orderflow.lifecycle.v1 orderflow.lifecycle.v1.DLT; do
  /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --create --if-not-exists --topic "$topic" --partitions 3 --replication-factor 1
done

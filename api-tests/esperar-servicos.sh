#!/usr/bin/env bash
esperar() {
  local nome="$1" url="$2" codigo
  for _ in $(seq 1 72); do
    codigo=$(curl -s -o /dev/null -w '%{http_code}' "$url" || true)
    if [ "$codigo" = "200" ]; then
      echo "$nome no ar"
      return 0
    fi
    sleep 5
  done
  echo "$nome não respondeu a tempo (último código: $codigo)"
  return 1
}

esperar usuarios-ms http://localhost:8082/v3/api-docs || exit 1
esperar salas-ms http://localhost:8083/v3/api-docs || exit 1
esperar reservas-ms http://localhost:8084/v3/api-docs || exit 1

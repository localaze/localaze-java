#!/usr/bin/env bash
# Builds both example services against the SDK as this repository builds it,
# then runs each against the contract's stub read API, as CI does:
#
#   1. pull the release from the stub; it must match what is checked in;
#   2. build and test;
#   3. start the service and ask it in Russian, and as a user stored as AZ;
#   4. release a wording fix on the stub, and watch the running service take it;
#   5. roll the stub back, and watch the service follow.
#
# Needs JDK 17 to 24 as JAVA_HOME, and Dart for the stub server unless one is
# already running on LOCALAZE_STUB_PORT (8787); it is left serving base.
#
#   examples/run-against-stub.sh [maven-service|gradle-service ...]

set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=$PWD
STUB_PORT=${LOCALAZE_STUB_PORT:-8787}
STUB=http://127.0.0.1:$STUB_PORT
SERVICES=("${@:-maven-service gradle-service}")
read -r -a SERVICES <<< "${SERVICES[*]}"
LOGS=$(mktemp -d)
PIDS=()

cleanup() {
  for pid in "${PIDS[@]:-}"; do [ -n "$pid" ] && kill "$pid" 2>/dev/null || true; done
}
trap cleanup EXIT

fail() {
  echo "FAILED: $*" >&2
  for log in "$LOGS"/*.log; do echo "--- $log" >&2; tail -40 "$log" >&2; done
  exit 1
}

wait_for() { # url, seconds
  for _ in $(seq 1 "$2"); do curl -fsS -o /dev/null "$1" 2>/dev/null && return 0; sleep 1; done
  return 1
}

expect() { # what, url, expected line, headers...
  local what=$1 url=$2 line=$3; shift 3
  local body; body=$(curl -fsS "$@" "$url") || fail "$what: $url did not answer"
  grep -qxF "$line" <<< "$body" || fail "$what: expected \"$line\", got: $body"
  echo "  ok  $what"
}

eventually() { # what, url, expected line, seconds, headers...
  local what=$1 url=$2 line=$3 seconds=$4; shift 4
  for _ in $(seq 1 "$seconds"); do
    curl -fsS "$@" "$url" 2>/dev/null | grep -qxF "$line" && { echo "  ok  $what"; return 0; }
    sleep 1
  done
  fail "$what: \"$line\" did not arrive in ${seconds}s"
}

echo "== The SDK, into build/m2"
./gradlew publishAllPublicationsToBuildRepository mavenPlugin -q --console=plain

echo "== The stub read API on $STUB"
if ! curl -fsS -o /dev/null "$STUB/control/scenarios" 2>/dev/null; then
  (cd contract/stub-server && exec dart run serve.dart --port "$STUB_PORT") > "$LOGS/stub.log" 2>&1 &
  PIDS+=($!)
  wait_for "$STUB/control/scenarios" 60 || fail "the stub server did not start"
fi

port=18080
for service in "${SERVICES[@]}"; do
  echo "== $service"
  cd "$ROOT/examples/$service"
  curl -fsS -o /dev/null "$STUB/control/serve/base"
  if [ -f pom.xml ]; then
    LOCALAZE_KEY=demo-key ./mvnw -B -ntp -q -U localaze:pull -Dlocalaze.baseUrl="$STUB" > "$LOGS/$service-pull.log" 2>&1 \
      || fail "$service: pull"
    ./mvnw -B -ntp -q -U verify > "$LOGS/$service-build.log" 2>&1 || fail "$service: build"
    jar=target/$service-1.0.0.jar
  else
    LOCALAZE_KEY=demo-key LOCALAZE_BASE_URL=$STUB ./gradlew localazePull -q --console=plain > "$LOGS/$service-pull.log" 2>&1 \
      || fail "$service: pull"
    ./gradlew build -q --console=plain > "$LOGS/$service-build.log" 2>&1 || fail "$service: build"
    jar=build/libs/$service-1.0.0.jar
  fi
  for file in manifest.json catalogs/az.json catalogs/ru.json; do
    cmp -s "src/main/localaze/$file" "$ROOT/contract/fixtures/$file" || fail "$service: the pulled $file is not the fixture project's"
  done
  echo "  ok  pulled, built and tested"

  port=$((port + 1))
  LOCALAZE_KEY=demo-key LOCALAZE_BASE_URL=$STUB LOCALAZE_REFRESH_INTERVAL=1s SERVER_PORT=$port \
    java -jar "$jar" > "$LOGS/$service.log" 2>&1 &
  pid=$!
  PIDS+=($pid)
  home=http://127.0.0.1:$port/api/v1/home
  wait_for "http://127.0.0.1:$port/actuator/health" 90 || fail "$service did not start"

  expect "Accept-Language: ru-RU renders Russian" "$home" "Выход" -H "Accept-Language: ru-RU"
  expect "a user stored as AZ renders Azerbaijani" "$home" "Cixis" -H "X-User: ayan" -H "Accept-Language: ru-RU"
  expect "a user stored as RUS renders Russian, through the alias" "$home" "У вас 21 сообщение" -H "X-User: ivan"

  curl -fsS -o /dev/null "$STUB/control/serve/patch"
  eventually "a wording fix arrives without a redeploy" "$home" "Выйти" 20 -H "Accept-Language: ru-RU"
  curl -fsS -o /dev/null "$STUB/control/serve/base"
  eventually "a rollback is followed" "$home" "Выход" 20 -H "Accept-Language: ru-RU"
  grep -q "Digest: ivan: У вас 21 сообщение" "$LOGS/$service.log" || fail "$service: the job did not render in the stored language"
  echo "  ok  the job renders each user's stored language"

  kill "$pid"
  wait "$pid" 2>/dev/null || true
done
curl -fsS -o /dev/null "$STUB/control/serve/base"
echo "== Both examples work against the stub"

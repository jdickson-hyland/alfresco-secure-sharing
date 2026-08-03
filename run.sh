#!/bin/sh

export COMPOSE_FILE_PATH="${PWD}/target/classes/docker/docker-compose.yml"

# Build via dmvn by default so the local Maven repo lives in a Docker volume,
# never on the host filesystem. Set DOCKER_MVN=false to use a host mvn instead.
if [ "${DOCKER_MVN}" = "false" ]; then
  if [ -z "${M2_HOME}" ]; then
    export MVN_EXEC="mvn"
  else
    export MVN_EXEC="${M2_HOME}/bin/mvn"
  fi
else
  # Prefer a global `dmvn` on PATH; fall back to one in the project root.
  export MVN_EXEC="$(command -v dmvn || echo "${PWD}/dmvn")"
fi

start() {
    docker volume create secure-sharing-acs-volume
    docker volume create secure-sharing-db-volume
    docker volume create secure-sharing-ass-volume
    docker compose -f "$COMPOSE_FILE_PATH" up --build -d
}

start_share() {
    docker compose -f "$COMPOSE_FILE_PATH" up --build -d secure-sharing-share
}

start_acs() {
    docker compose -f "$COMPOSE_FILE_PATH" up --build -d secure-sharing-acs
}

down() {
    if [ -f "$COMPOSE_FILE_PATH" ]; then
        docker compose -f "$COMPOSE_FILE_PATH" down
    fi
}

purge() {
    docker volume rm -f secure-sharing-acs-volume
    docker volume rm -f secure-sharing-db-volume
    docker volume rm -f secure-sharing-ass-volume
}

build() {
    $MVN_EXEC clean package
}

build_share() {
    docker compose -f "$COMPOSE_FILE_PATH" kill secure-sharing-share
    yes | docker compose -f "$COMPOSE_FILE_PATH" rm -f secure-sharing-share
    $MVN_EXEC clean package -pl secure-sharing-share,secure-sharing-share-docker
}

build_acs() {
    docker compose -f "$COMPOSE_FILE_PATH" kill secure-sharing-acs
    yes | docker compose -f "$COMPOSE_FILE_PATH" rm -f secure-sharing-acs
    $MVN_EXEC clean package -pl secure-sharing-integration-tests,secure-sharing-platform,secure-sharing-platform-docker
}

tail() {
    docker compose -f "$COMPOSE_FILE_PATH" logs -f
}

tail_all() {
    docker compose -f "$COMPOSE_FILE_PATH" logs --tail="all"
}

prepare_test() {
    $MVN_EXEC verify -DskipTests=true -pl secure-sharing-platform,secure-sharing-integration-tests,secure-sharing-platform-docker
}

test() {
    $MVN_EXEC verify -pl secure-sharing-platform,secure-sharing-integration-tests
}

case "$1" in
  build_start)
    down
    build
    start
    tail
    ;;
  build_start_it_supported)
    down
    build
    prepare_test
    start
    tail
    ;;
  start)
    start
    tail
    ;;
  stop)
    down
    ;;
  purge)
    down
    purge
    ;;
  tail)
    tail
    ;;
  reload_share)
    build_share
    start_share
    tail
    ;;
  reload_acs)
    build_acs
    start_acs
    tail
    ;;
  build_test)
    down
    build
    prepare_test
    start
    test
    tail_all
    down
    ;;
  test)
    test
    ;;
  *)
    echo "Usage: $0 {build_start|build_start_it_supported|start|stop|purge|tail|reload_share|reload_acs|build_test|test}"
esac
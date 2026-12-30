#!/bin/sh
# Runs something in the toolchain image with this repository in it, e.g.
#   sh scripts/run.sh ./gradlew test
# The image is built the first time. Nothing has to be installed but docker.
set -eu
cd "$(dirname "$0")/.."
docker image inspect brotikett-dev >/dev/null 2>&1 || docker build -t brotikett-dev docker
exec docker run --rm --init --cpus "${CPUS:-5}" --cpu-shares 256 -v "$PWD:/src" -v brotikett-gradle:/gradle -v brotikett-m2:/root/.m2 \
	${BROTIKETT_KEYSTORE:+-v "$BROTIKETT_KEYSTORE:/key.p12:ro" -e BROTIKETT_KEYSTORE=/key.p12 -e BROTIKETT_KEYSTORE_PASSWORD} \
	brotikett-dev "$@"

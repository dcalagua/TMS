#!/usr/bin/env bash
# Builds the OSRM routing data for TMS (ADR-010 addendum, V79). Run it on the host that will serve
# OSRM, NOT in CI and NOT on the TMS backend host: extracting Peru needs ~4-6 GB of RAM.
#
#   scripts/ops/osrm/prepare.sh [data-dir] [countries...]
#   scripts/ops/osrm/prepare.sh /srv/osrm-data peru ecuador
#
# Several countries are merged into one graph with osmium, so one osrm-routed serves both.
# Re-run weekly or monthly with a fresh extract; TMS needs no change (cached legs refresh within
# tms.routing.cache-ttl). Downloads come from Geofabrik's public extracts.
set -euo pipefail

DATA_DIR="${1:-./osrm-data}"
shift || true
if [ "$#" -eq 0 ]; then set -- peru ecuador; fi
COUNTRIES=("$@")
IMAGE="${OSRM_IMAGE:-osrm/osrm-backend:v5.27.1}"
OSMIUM_IMAGE="${OSMIUM_IMAGE:-stefda/osmium-tool:1.16.0}"

mkdir -p "$DATA_DIR"
cd "$DATA_DIR"

files=()
for country in "${COUNTRIES[@]}"; do
  file="${country}-latest.osm.pbf"
  echo "==> Downloading ${file}"
  curl -fL --retry 3 -o "${file}.tmp" "https://download.geofabrik.de/south-america/${file}"
  mv "${file}.tmp" "${file}"
  files+=("/data/${file}")
done

if [ "${#files[@]}" -gt 1 ]; then
  echo "==> Merging ${COUNTRIES[*]} with osmium"
  docker run --rm -v "$PWD:/data" "$OSMIUM_IMAGE" osmium merge "${files[@]}" -o /data/region.osm.pbf --overwrite
  base="region"
else
  cp "${COUNTRIES[0]}-latest.osm.pbf" region.osm.pbf
  base="region"
fi

echo "==> osrm-extract (car profile)"
docker run --rm -t -v "$PWD:/data" "$IMAGE" osrm-extract -p /opt/car.lua "/data/${base}.osm.pbf"
echo "==> osrm-partition"
docker run --rm -t -v "$PWD:/data" "$IMAGE" osrm-partition "/data/${base}.osrm"
echo "==> osrm-customize"
docker run --rm -t -v "$PWD:/data" "$IMAGE" osrm-customize "/data/${base}.osrm"

echo "==> Done. Start it with: docker compose -f scripts/ops/osrm/docker-compose.yml up -d"
echo "    (OSRM_DATA_DIR=$(pwd))"

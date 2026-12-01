# syntax=docker/dockerfile:1
#
# OSRM road routing for TMS by EBIM - Lima Metropolitana + Callao (ADR-010, OSRM addendum).
#
# Self-contained: a hosting platform builds it from the repository with no extra step.
#   docker build -t tms-osrm-lima ops/osrm
#   docker run --rm -p 5000:5000 tms-osrm-lima
# Backend: TMS_ROUTING_PROVIDER=OSRM
#          TMS_ROUTING_OSRM_BASE_URL=http://<host>:5000
#          TMS_ROUTING_OSRM_MAX_TABLE_LOCATIONS=300   (= --max-table-size below)
#
# The map is downloaded at build time from Geofabrik (daily OpenStreetMap extract, ODbL), so every
# rebuild gets fresh roads. Only Lima + Callao is kept: the whole of Peru needs 4-6 GB of RAM to
# prepare and ~1.5 GB to serve; this cut builds in minutes and serves in well under 512 MB.
# OSRM has no authentication: run it only on a private network (e.g. a Render Private Service).

ARG OSRM_IMAGE=ghcr.io/project-osrm/osrm-backend:v6.0.0

# --- 1. Download Peru and cut Lima Metropolitana + Callao -------------------------------------
FROM debian:bookworm-slim AS cut
# lon_min,lat_min,lon_max,lat_max. North: Ancon / Santa Rosa / Carabayllo. South: Lurin,
# Pachacamac, Punta Hermosa ... Pucusana. East: Chosica, Cieneguilla. West: Callao and La Punta.
ARG BBOX=-77.25,-12.55,-76.60,-11.55
ARG PBF_URL=https://download.geofabrik.de/south-america/peru-latest.osm.pbf
# osmium-tool is packaged by Debian (not by Alpine stable).
RUN apt-get update \
 && apt-get install -y --no-install-recommends ca-certificates curl osmium-tool \
 && rm -rf /var/lib/apt/lists/*
WORKDIR /data
RUN curl -fL --retry 3 --retry-delay 5 -o peru.osm.pbf "$PBF_URL" \
 && osmium extract --bbox "$BBOX" --strategy complete_ways --set-bounds \
        -o lima.osm.pbf peru.osm.pbf \
 && rm peru.osm.pbf \
 && ls -l lima.osm.pbf

# --- 2. Prepare the graph (MLD: extract -> partition -> customize) -----------------------------
FROM ${OSRM_IMAGE} AS prepare
WORKDIR /data
COPY --from=cut /data/lima.osm.pbf /data/lima.osm.pbf
RUN osrm-extract -p /opt/car.lua /data/lima.osm.pbf \
 && osrm-partition /data/lima.osrm \
 && osrm-customize /data/lima.osrm \
 && rm /data/lima.osm.pbf

# --- 3. Serve --------------------------------------------------------------------------------
FROM ${OSRM_IMAGE}
LABEL org.opencontainers.image.title="tms-osrm-lima" \
      org.opencontainers.image.description="OSRM (MLD, car) for Lima Metropolitana + Callao - TMS by EBIM" \
      org.opencontainers.image.licenses="BSD-2-Clause (OSRM); map data ODbL (c) OpenStreetMap contributors"
COPY --from=prepare /data /data
EXPOSE 5000
# Miraflores -> San Isidro must answer "Ok". busybox wget is in the (Alpine) base image.
HEALTHCHECK --interval=60s --timeout=10s --start-period=30s --retries=3 \
  CMD wget -qO- "http://127.0.0.1:5000/route/v1/driving/-77.0300,-12.1210;-77.0365,-12.0970?overview=false" | grep -q '"code":"Ok"' || exit 1
CMD ["osrm-routed","--algorithm","mld","--max-table-size","300","--port","5000","/data/lima.osrm"]

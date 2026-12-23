# Lingote Nexus OSS runtime image (packaging only).
# Build context must contain exactly one lingote-base-template-<version>.zip
# produced by the assemblies/lingote-base-template Maven module.
# The archive's OSS-LICENSE.txt and NOTICE.txt are kept in the install dir and
# also copied to /usr/share/doc/lingote.

ARG JRE_IMAGE=eclipse-temurin:17-jre-noble

FROM ${JRE_IMAGE} AS unpack
RUN apt-get update \
 && apt-get install -y --no-install-recommends unzip \
 && rm -rf /var/lib/apt/lists/*
COPY lingote-base-template-*.zip /tmp/dist.zip
RUN unzip -q /tmp/dist.zip -d /tmp/dist \
 && mv /tmp/dist/lingote-base-template-* /opt/lingote \
 && test -f /opt/lingote/OSS-LICENSE.txt \
 && test -f /opt/lingote/NOTICE.txt

FROM ${JRE_IMAGE}
LABEL org.opencontainers.image.title="lingote-nexus-oss" \
      org.opencontainers.image.licenses="EPL-1.0" \
      org.opencontainers.image.description="Lingote fork of Nexus Repository OSS"
# Apply published Ubuntu security fixes and drop base-image tools Lingote never
# runs (wget, GnuPG); curl stays for the HEALTHCHECK and registry bootstrap.
RUN apt-get update \
 && apt-get upgrade -y --no-install-recommends \
 && apt-get install -y --no-install-recommends curl \
 && apt-get purge -y --auto-remove wget gnupg dirmngr gpg gpg-agent gpgconf gpgsm keyboxd gnupg-utils \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd --system --gid 200 lingote \
 && useradd --system --uid 200 --gid 200 --home-dir /lingote-data --no-create-home lingote \
 && mkdir -p /lingote-data /usr/share/doc/lingote \
 && chown 200:200 /lingote-data
COPY --from=unpack /opt/lingote /opt/lingote
COPY registry-bootstrap.sh /opt/lingote/bin/registry-bootstrap
RUN cp /opt/lingote/OSS-LICENSE.txt /opt/lingote/NOTICE.txt /usr/share/doc/lingote/ \
 && chmod 0555 /opt/lingote/bin/registry-bootstrap
ENV KARAF_DATA=/lingote-data \
    JAVA_MAX_MEM=2703m
VOLUME ["/lingote-data"]
EXPOSE 8081 5000
# Readiness: the unauthenticated status endpoint answers 200 once Nexus can serve reads.
HEALTHCHECK --interval=30s --timeout=10s --start-period=300s --retries=3 CMD curl --fail --silent --output /dev/null http://localhost:8081/service/rest/v1/status || exit 1
USER 200:200
WORKDIR /opt/lingote
ENTRYPOINT ["/opt/lingote/bin/nexus", "server"]

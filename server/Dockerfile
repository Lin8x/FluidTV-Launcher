# FluidTV server: a small static Go binary on a distroless base.
FROM golang:1.27-alpine AS build
ARG VERSION=dev
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY *.go release-key.asc ./
RUN mkdir -p /out/data
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w -X main.version=${VERSION}" -o /fluidtv-server .

FROM gcr.io/distroless/static-debian12:nonroot
LABEL org.opencontainers.image.source="https://github.com/Lin8x/FluidTV-Launcher" org.opencontainers.image.licenses="Apache-2.0" org.opencontainers.image.title="FluidTV server"
COPY --from=build /fluidtv-server /fluidtv-server
# /data belongs to the nonroot user (65532), so a new named volume is writable.
COPY --from=build --chown=65532:65532 /out/data /data
ENV FLUIDTV_DATA=/data FLUIDTV_PORT=8686
VOLUME /data
EXPOSE 8686
USER nonroot
HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 CMD ["/fluidtv-server", "health"]
ENTRYPOINT ["/fluidtv-server"]

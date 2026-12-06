# FluidTV server: a small static Go binary on a distroless base.
FROM golang:1.27-alpine AS build
ARG VERSION=dev
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY *.go ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w -X main.version=${VERSION}" -o /fluidtv-server .

FROM gcr.io/distroless/static-debian12:nonroot
LABEL org.opencontainers.image.source="https://github.com/Lin8x/FluidTV-Launcher" org.opencontainers.image.licenses="Apache-2.0" org.opencontainers.image.title="FluidTV server"
COPY --from=build /fluidtv-server /fluidtv-server
ENV FLUIDTV_DATA=/data FLUIDTV_PORT=8686
VOLUME /data
EXPOSE 8686
USER nonroot
ENTRYPOINT ["/fluidtv-server"]

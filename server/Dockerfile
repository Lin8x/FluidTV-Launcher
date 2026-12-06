# FluidTV server: a small static Go binary on a distroless base.
FROM golang:1.27-alpine AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY *.go ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /fluidtv-server .

FROM gcr.io/distroless/static-debian12:nonroot
COPY --from=build /fluidtv-server /fluidtv-server
ENV FLUIDTV_DATA=/data FLUIDTV_PORT=8686
VOLUME /data
EXPOSE 8686
USER nonroot
ENTRYPOINT ["/fluidtv-server"]

#!/bin/sh
# Creates the service user and starts FluidTV server on port 8686.
id fluidtv >/dev/null 2>&1 || useradd --system --no-create-home --shell /usr/sbin/nologin fluidtv
systemctl daemon-reload >/dev/null 2>&1 || true
systemctl enable --now fluidtv-server >/dev/null 2>&1 || true
echo "FluidTV server is running on port 8686. See it: sudo fluidtv-server status --data /var/lib/fluidtv"

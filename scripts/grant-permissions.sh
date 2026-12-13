#!/usr/bin/env bash
# Grants FluidTV every permission it can use, from your computer: the same as adb-setup.sh.
#
#   ./scripts/grant-permissions.sh [--all | --serial X | --ip X]
exec "$(dirname "$0")/adb-setup.sh" "$@"

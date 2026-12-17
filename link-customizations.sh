#!/usr/bin/env bash
set -euo pipefail

# The link paths below are relative to the current directory, so only run from the script's own location (repo root).
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
if [[ "$(pwd -P)" != "$script_dir" ]]; then
  echo "Run this script from the repository root: cd ${script_dir} && ./$(basename "${BASH_SOURCE[0]}")" >&2
  exit 1
fi

echo "Linking customizations..."

ln -sfn ../../../app-customizations/client client/src/appCustomizations/myCustomizations
ln -sfn ../../../app-customizations/welcome welcome/src/appCustomizations/myCustomizations
ln -sfn ../../../../app-customizations/server server/src/main/resources/myCustomizations

echo "Restart the dev server / application to pick up the overrides."
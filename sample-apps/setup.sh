#!/usr/bin/env bash
#
# Builds the sample Symfony apps so each one has a compiled container at
# var/cache/dev/App_KernelDevDebugContainer.xml, ready to load in Container Inspector.
#
# Usage:
#   ./setup.sh                  # all apps
#   ./setup.sh huge edge-cases  # only the named apps
#
# Needs PHP and Composer on the PATH.

set -euo pipefail

cd "$(dirname "$0")"

apps=("$@")
if [ ${#apps[@]} -eq 0 ]; then
    apps=(small-baseline large-flat huge deep-chains edge-cases real-world-bundles)
fi

for app in "${apps[@]}"; do
    if [ ! -f "$app/composer.json" ]; then
        echo "Unknown app: $app" >&2
        exit 1
    fi

    echo "==> $app"
    (
        cd "$app"
        php bin/generate.php
        composer install --no-interaction --no-progress --no-scripts
        rm -rf var/cache/dev
        php -d memory_limit=-1 bin/console cache:warmup --env=dev
        test -f var/cache/dev/App_KernelDevDebugContainer.xml
        echo "    $(du -h var/cache/dev/App_KernelDevDebugContainer.xml | cut -f1) var/cache/dev/App_KernelDevDebugContainer.xml"
    )
done

#!/bin/sh
# Copies the check into the hooks of this clone; Git does not take hooks along by itself.
cp "$(dirname "$0")/pre-push.sh" "$(git rev-parse --path-format=absolute --git-common-dir)/hooks/pre-push" && chmod +x "$(git rev-parse --path-format=absolute --git-common-dir)/hooks/pre-push"

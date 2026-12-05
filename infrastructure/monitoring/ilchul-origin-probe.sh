#!/bin/sh
set -eu
cd "$RUNTIME_DIRECTORY"
ok=0
if status=$(curl --silent --show-error --max-time 8 --output region.tmp --write-out '%{http_code}' \
        -H 'Host: il-chul.com' http://127.0.0.1/api/region) &&
    [ "$status" = 200 ] &&
    jq -e '(.regions | type) == "array" and (.regions | length) > 0' region.tmp >/dev/null; then
    ok=1
fi
rm -f region.tmp
printf 'ilchul_origin_api_up %s\nilchul_origin_api_probe_timestamp_seconds %s\n' "$ok" "$(date +%s)" > region.tmp.prom.new
mv region.tmp.prom.new ilchul.prom
test "$ok" = 1

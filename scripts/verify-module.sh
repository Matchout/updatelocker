#!/usr/bin/env bash
set -euo pipefail
apk=app/build/outputs/apk/release/app-release-unsigned.apk
unzip -tq "$apk"
for entry in java_init.list module.prop scope.list; do
  path="META-INF/xposed/$entry"
  test -s "app/src/main/resources/$path"
  unzip -p "$apk" "$path" | cmp - "app/src/main/resources/$path"
done
grep -Fxq 'com.example.updatelocker.MainModule' app/src/main/resources/META-INF/xposed/java_init.list

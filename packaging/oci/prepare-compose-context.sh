#!/bin/sh
set -eu

repo_root=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
assembly_dir="$repo_root/assemblies/lingote-base-template/target"
context_dir="$repo_root/target/image-context"

if ! find "$assembly_dir" -maxdepth 1 -type f -name 'lingote-base-template-*.zip' -print -quit 2>/dev/null | grep -q .; then
  (
    cd "$repo_root"
    ./mvnw --batch-mode --no-transfer-progress install -Dpublic -DskipTests \
      -pl assemblies/lingote-base-template -am
  )
fi

set -- "$assembly_dir"/lingote-base-template-*.zip
if [ ! -f "$1" ] || [ "$#" -ne 1 ]; then
  echo "expected exactly one lingote-base-template ZIP in $assembly_dir" >&2
  exit 1
fi

mkdir -p "$context_dir"
find "$context_dir" -maxdepth 1 -type f -name 'lingote-base-template-*.zip' -delete
cp "$1" "$context_dir/"
cp "$repo_root/packaging/oci/Dockerfile" "$context_dir/Dockerfile"
cp "$repo_root/packaging/oci/registry-bootstrap.sh" "$context_dir/registry-bootstrap.sh"

echo "Prepared Docker context at $context_dir"

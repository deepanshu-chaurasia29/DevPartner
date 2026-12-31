#!/bin/bash
# The publisher and EC2 use ARM64. The GitHub deployment job uses x86-64.
set -euo pipefail
case "$(uname -sm)" in
    "Linux aarch64")
        arch=arm64
        checksum=26a0cc897d9237b828c997b767d096798cdb46184183e20765d623edaf3eba95 ;;
    "Linux x86_64")
        arch=amd64
        checksum=a3f9600ede822fa0eacc1160cb27243c1253f62cf2ddada7bebe203c551e6bb6 ;;
    *) echo "Unsupported ORAS platform."; exit 1 ;;
esac
work=$(mktemp -d)
trap 'rm -f -- "$work/oras.tgz" "$work/oras"; rmdir "$work"' EXIT
cd "$work"
curl -fsSL --max-time 90 --retry 2 \
    "https://github.com/oras-project/oras/releases/download/v1.5.0/oras_1.5.0_linux_${arch}.tar.gz" \
    -o oras.tgz
echo "$checksum  oras.tgz" | sha256sum --check -
tar xzf oras.tgz oras
sudo install -m 0755 -o root -g root oras /usr/local/bin/oras
/usr/local/bin/oras version

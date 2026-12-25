#!/usr/bin/env bash
# Builds a RAM-bootable Image.gz for POCO X3 NFC (surya / WCN3990)
# inside a case-sensitive Linux Docker volume.
#
# Expected workspace directory ($SURYA_WORKDIR, defaults to current directory):
#   $SURYA_WORKDIR/kernel-surya/      # Clean OEM kernel source tree (git repo)
#   $SURYA_WORKDIR/stock/config.gz    # Pulled from your own phone: /proc/config.gz
#
# Output:
#   $SURYA_WORKDIR/out/Image.gz
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WORKDIR="${SURYA_WORKDIR:-$PWD}"
VOL="${SURYA_DOCKER_VOLUME:-surya-ksrc}"
IMAGE="${SURYA_DOCKER_IMAGE:-surya-kbuild:24.04}"

if [ ! -d "$WORKDIR/kernel-surya" ]; then
  echo "ERROR: Missing kernel source tree at $WORKDIR/kernel-surya"
  echo "Set SURYA_WORKDIR to a directory containing kernel-surya/ and stock/config.gz"
  exit 1
fi
if [ ! -f "$WORKDIR/stock/config.gz" ]; then
  echo "ERROR: Missing stock kernel config at $WORKDIR/stock/config.gz"
  echo "Dump it from your own device: adb shell 'su -c \"cat /proc/config.gz\"' > stock/config.gz"
  exit 1
fi

echo "=== [1] Ensure Docker builder image $IMAGE exists ==="
if ! docker image inspect "$IMAGE" >/dev/null 2>&1; then
  docker build -t "$IMAGE" -f "$SCRIPT_DIR/Dockerfile.kbuild" "$SCRIPT_DIR"
fi

echo "=== [2] Ensure case-sensitive Docker volume $VOL exists ==="
docker volume create "$VOL" >/dev/null

echo "=== [3] Seed kernel tree into $VOL if empty ==="
if ! docker run --rm -v "$VOL:/src" "$IMAGE" test -f /src/Makefile; then
  echo "Streaming git archive HEAD from $WORKDIR/kernel-surya into Docker volume..."
  git -C "$WORKDIR/kernel-surya" archive --format=tar HEAD | \
    docker run --rm -i -v "$VOL:/src" "$IMAGE" tar -xf - -C /src
  echo "Seeded clean case-sensitive kernel tree."
fi

echo "=== [4] Apply surya AWDL patch + headers + stock config.gz ==="
docker run --rm \
  -v "$VOL:/src" \
  -v "$SCRIPT_DIR:/patches:ro" \
  -v "$WORKDIR/stock:/stock:ro" \
  "$IMAGE" bash -lc '
  set -euo pipefail
  cd /src
  if ! grep -q "awdl_rx_filter_reply" drivers/staging/qcacld-3.0/components/target_if/p2p/src/target_if_p2p.c; then
    patch -p1 < /patches/surya-awdl-edits.patch
  fi
  cp /patches/headers/wlan_awdl_api.h \
     drivers/staging/qcacld-3.0/core/hdd/inc/wlan_awdl_api.h
  cp /patches/headers/wlan_hdd_awdl.h \
     drivers/staging/qcacld-3.0/core/hdd/src/wlan_hdd_awdl.h
  cp /patches/headers/wma_awdl_bridge.h \
     drivers/staging/qcacld-3.0/core/wma/src/wma_awdl_bridge.h
  mkdir -p /src/out
  gzip -dc /stock/config.gz > /src/out/.config
  echo "CONFIG_LOCALVERSION_AUTO=n" >> /src/out/.config
'

echo "=== [5] Compile Image.gz with clang-19 / lld-19 (fallback clang / lld) ==="
mkdir -p "$WORKDIR/out"
docker run --rm -v "$VOL:/src" -v "$WORKDIR/out:/out" "$IMAGE" bash -lc '
  set -euo pipefail
  cd /src
  CC_BIN=$(command -v clang-19 || command -v clang)
  LD_BIN=$(command -v ld.lld-19 || command -v ld.lld)
  AR_BIN=$(command -v llvm-ar-19 || command -v llvm-ar)
  NM_BIN=$(command -v llvm-nm-19 || command -v llvm-nm)
  OBJCOPY_BIN=$(command -v llvm-objcopy-19 || command -v llvm-objcopy)
  OBJDUMP_BIN=$(command -v llvm-objdump-19 || command -v llvm-objdump)
  STRIP_BIN=$(command -v llvm-strip-19 || command -v llvm-strip)
  echo "Using CC=$CC_BIN ($($CC_BIN --version | head -n 1))"
  echo "Using LD=$LD_BIN ($($LD_BIN --version | head -n 1))"

  MAKE_ARGS=(
    O=/src/out
    ARCH=arm64
    CC="$CC_BIN"
    LD="$LD_BIN"
    AR="$AR_BIN"
    NM="$NM_BIN"
    OBJCOPY="$OBJCOPY_BIN"
    OBJDUMP="$OBJDUMP_BIN"
    STRIP="$STRIP_BIN"
    CLANG_TRIPLE=aarch64-linux-gnu-
    KBUILD_BUILD_USER=awdl
    KBUILD_BUILD_HOST=surya
    LOCALVERSION=""
  )

  make "${MAKE_ARGS[@]}" olddefconfig
  make "${MAKE_ARGS[@]}" -j"$(nproc)" Image.gz

  cp /src/out/arch/arm64/boot/Image.gz /out/Image.gz
  ls -lh /out/Image.gz
'

echo "Done! Next step: verify your stock boot.img and repack (see docs/KERNEL_SETUP.md)."
echo "NEVER use 'fastboot flash boot' — always test with 'fastboot boot'."

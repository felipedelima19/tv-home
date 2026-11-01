#!/bin/bash
# Converte as SUAS fotos em papéis de parede da tela inicial (só macOS: usa o sips, que já vem no sistema).
# Aceita jpg, png, heic (iPhone), webp e tiff. Cada foto vira 1920x1080: preenche a tela e corta o excesso no centro.
#
# Uso:  bash tools/preparar_papeis.sh [pasta-com-as-fotos]
#       (padrão: a pasta papeis-de-parede/ ao lado de tv-home/). Depois recompile o app.
set -eu
RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
ORIGEM="${1:-$RAIZ/../papeis-de-parede}"
DESTINO="$RAIZ/launcher/app/src/main/assets/wallpapers"
mkdir -p "$DESTINO"
rm -f "$DESTINO"/*.jpg
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

n=0
for f in "$ORIGEM"/*; do
  [ -f "$f" ] || continue
  ext="$(printf '%s' "${f##*.}" | tr '[:upper:]' '[:lower:]')"
  case "$ext" in jpg|jpeg|png|heic|heif|webp|tif|tiff) ;; *) continue ;; esac
  n=$((n + 1))
  t="$TMP/$n.jpg"
  sips -s format jpeg "$f" --out "$t" >/dev/null
  # fotos de celular guardam a rotação num campo à parte: gira os pixels de verdade
  case "$(sips -g orientation "$t" 2>/dev/null | awk '/orientation/{print $2}')" in
    3) sips --rotate 180 "$t" >/dev/null ;;
    6) sips --rotate 90 "$t" >/dev/null ;;
    8) sips --rotate 270 "$t" >/dev/null ;;
  esac
  w=$(sips -g pixelWidth "$t" | awk '/pixelWidth/{print $2}')
  h=$(sips -g pixelHeight "$t" | awk '/pixelHeight/{print $2}')
  if [ $((w * 1080)) -gt $((h * 1920)) ]; then sips --resampleHeight 1080 "$t" >/dev/null
  else sips --resampleWidth 1920 "$t" >/dev/null; fi
  sips --cropToHeightWidth 1080 1920 -s formatOptions 85 "$t" --out "$DESTINO/$(printf 'p%03d' "$n").jpg" >/dev/null
  echo "ok: $(basename "$f")"
done
echo "$n foto(s) prontas em $DESTINO"

#!/usr/bin/env bash
# Deja solo el último instalable de cada tipo (decisión 100, Raúl 1 dic 2026).
#  - Artefactos de Actions «instalador-windows» e «instalador-macos»: se queda el más reciente de cada uno.
#  - Releases (solo con LIMPIAR_RELEASES=1, es decir, al publicar): se queda la más reciente; las anteriores se borran con
#    sus .msi y .dmg. Los tags NO se tocan.
# Los registros de la instalación y los informes de pruebas no son instalables: no se tocan.
# Variables: GH_TOKEN, REPO (propietario/repositorio), DRY_RUN=1 (solo enseña lo que borraría), LIMPIAR_RELEASES=1.
set -euo pipefail

: "${REPO:?Falta REPO (propietario/repositorio)}"
dry="${DRY_RUN:-0}"

borrar() { # $1 = descripción, resto = comando de borrado
  local texto="$1"; shift
  if [ "$dry" = "1" ]; then echo "[en seco] borraría $texto"; return 0; fi
  if "$@" > /dev/null 2>&1; then echo "borrado $texto"; else echo "AVISO: no se pudo borrar $texto"; fi
}

for nombre in instalador-windows instalador-macos; do
  # Más reciente primero; solo los que no han caducado
  ids=$(gh api "repos/$REPO/actions/artifacts?per_page=100&name=$nombre" --paginate \
        --jq '.artifacts[] | select(.expired==false) | "\(.created_at) \(.id)"' | sort -r)
  if [ -z "$ids" ]; then echo "$nombre: no hay artefactos"; continue; fi
  echo "$nombre: se queda $(echo "$ids" | head -1)"
  echo "$ids" | tail -n +2 | while read -r creado id; do
    borrar "el artefacto $nombre $id ($creado)" gh api -X DELETE "repos/$REPO/actions/artifacts/$id"
  done
done

if [ "${LIMPIAR_RELEASES:-0}" = "1" ]; then
  releases=$(gh api "repos/$REPO/releases?per_page=100" --paginate --jq '.[] | "\(.created_at) \(.id) \(.tag_name)"' | sort -r)
  if [ -z "$releases" ]; then echo "releases: no hay"; else
    echo "releases: se queda $(echo "$releases" | head -1)"
    echo "$releases" | tail -n +2 | while read -r creado id tag; do
      borrar "la release $tag ($creado)" gh api -X DELETE "repos/$REPO/releases/$id"
    done
  fi
fi

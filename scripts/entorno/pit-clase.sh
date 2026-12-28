#!/bin/bash
# Mutación (PIT) de una o varias clases del backend, con la tabla antes/después que va a docs/fase-16.md (decisión 126).
# «Antes» = la clase tal como está en origin/main, con las pruebas de main (se mide en una copia aparte en /tmp/pit-base).
# «Después» = tu rama tal como está ahora. Cada medición es una pasada completa de PIT
# (PIT va incremental con el historial de backend/target/pit-history: decisión 140).
#
# Uso: bash scripts/entorno/pit-clase.sh 'com.socialhub.publishing.application.Clase1,com.socialhub.publishing.application.Clase2'
#      bash scripts/entorno/pit-clase.sh --sin-antes 'com.socialhub...Clase'   (solo «después»; reutiliza el «antes» anterior)
# Salida: tabla en pantalla, supervivientes de «después» y los informes en /tmp/pit-antes.xml y /tmp/pit-despues.xml.
# Una clase nueva sale con «antes» vacío. No ejecutes pruebas a la vez que PIT.
repo=$(cd "$(dirname "$0")/../.." && pwd)
export GIT_CONFIG_PARAMETERS="'safe.directory=$repo' 'safe.directory=/tmp/pit-base'"
sin_antes=0
if [ "$1" = "--sin-antes" ]; then sin_antes=1; export PIT_SIN_ANTES=1; shift; fi
clases="$1"
if [ -z "$clases" ]; then echo "Falta la lista de clases (nombres completos separados por comas)"; exit 2; fi
# El * recoge las clases internas (PIT no admite $ en el patrón); la tabla solo muestra las clases pedidas
objetivos=$(echo "$clases" | tr ',' '\n' | sed 's/^ *//;s/ *$//;/^$/d' | awk '{printf "%s%s*", (NR>1?",":""), $0}')
export PIT_CLASES="$clases"
chown -R claude "$repo" 2>/dev/null

mide() { # $1 = carpeta del repositorio, $2 = informe de salida
  (cd "$1/backend" && rm -f target/pit-reports/mutations.xml \
    && timeout 1500 /opt/jdk/mvnu -q -s /home/claude/.m2/settings.xml -Ppit-unitarias test-compile \
       org.pitest:pitest-maven:mutationCoverage -Dpit.targetClasses="$objetivos" > /tmp/pit-clase-salida.txt 2>&1)
  local code=$?
  if [ -f "$1/backend/target/pit-reports/mutations.xml" ]; then cp "$1/backend/target/pit-reports/mutations.xml" "$2"; else : > "$2"; fi
  return $code
}

if [ $sin_antes = 0 ]; then
  base=/tmp/pit-base
  git -C "$repo" fetch -q origin main || { echo "No pude actualizar origin/main"; exit 1; }
  git -C "$repo" worktree prune
  if [ -d "$base/.git" ] || [ -f "$base/.git" ]; then
    git -C "$base" checkout -q -f --detach origin/main || exit 1
  else
    git -C "$repo" worktree add -q --detach "$base" origin/main || exit 1
  fi
  # Mientras origin/main tenga el <param> único de targetClasses, una lista de varias clases no encuentra ninguna: se corrige en la copia
  python3 -I - "$base/backend/pom.xml" <<'PY'
import sys
p = sys.argv[1]
s = open(p, encoding="utf-8").read()
old = "<targetClasses>\n            <param>${pit.targetClasses}</param>\n          </targetClasses>"
open(p, "w", encoding="utf-8").write(s.replace(old, "<targetClasses>${pit.targetClasses}</targetClasses>"))
PY
  chown -R claude "$base" 2>/dev/null
  echo "Midiendo «antes» (origin/main $(git -C "$base" rev-parse --short HEAD))..."
  mide "$base" /tmp/pit-antes.xml || { echo "PIT falló en «antes»; mira /tmp/pit-clase-salida.txt"; exit 1; }
fi
echo "Midiendo «después» (tu rama)..."
mide "$repo" /tmp/pit-despues.xml || { echo "PIT falló en «después»; mira /tmp/pit-clase-salida.txt"; exit 1; }

python3 -I - <<'EOF'
import collections, os
import xml.etree.ElementTree as ET

DETECTED = {"KILLED", "TIMED_OUT"}
PEDIDAS = {c.strip() for c in os.environ["PIT_CLASES"].split(",") if c.strip()}

def leer(path):
    datos = collections.OrderedDict()   # clase -> [detectados, total]
    vivos = []                          # (clase, línea, estado, descripción)
    if not os.path.exists(path) or os.path.getsize(path) == 0:
        return datos, vivos
    for m in ET.parse(path).getroot().iter("mutation"):
        estado = m.get("status")
        if estado == "NON_VIABLE":
            continue
        clase = m.findtext("mutatedClass").split("$")[0]
        if clase not in PEDIDAS:
            continue
        d = datos.setdefault(clase, [0, 0])
        d[1] += 1
        if estado in DETECTED:
            d[0] += 1
        else:
            vivos.append((clase, int(m.findtext("lineNumber")), estado, m.findtext("description")))
    return datos, vivos

antes, _ = leer("/tmp/pit-antes.xml")
despues, vivos = leer("/tmp/pit-despues.xml")
faltan = sorted(PEDIDAS - set(despues))
if faltan:
    print("\nNo salió ninguna mutación de: " + ", ".join(faltan) + " (¿nombre mal escrito, adaptador web/persistencia excluido o clase sin mutantes?)")
    raise SystemExit(1)
if os.environ.get("PIT_SIN_ANTES") == "1" and PEDIDAS - set(antes):
    print("\nAviso: el «antes» guardado no incluye " + ", ".join(sorted(PEDIDAS - set(antes))) + ": puede ser de otras clases.")
print()
print("| Clase | Antes | Después |")
print("|---|---|---|")
for clase in sorted(set(antes) | set(despues)):
    a = antes.get(clase); d = despues.get(clase)
    f = lambda x: "—" if not x else f"{x[0]}/{x[1]}"
    print(f"| {clase.rsplit('.', 1)[-1]} | {f(a)} | {f(d)} |")
ta = [sum(v[0] for v in antes.values()), sum(v[1] for v in antes.values())]
td = [sum(v[0] for v in despues.values()), sum(v[1] for v in despues.values())]
print(f"| **Total** | {ta[0]}/{ta[1]} | {td[0]}/{td[1]} |")
if vivos:
    print("\nSupervivientes (después):")
    for clase, linea, estado, desc in sorted(vivos):
        print(f"- {clase.rsplit('.', 1)[-1]} L{linea} {estado}: {desc}")
else:
    print("\nSin supervivientes.")
EOF

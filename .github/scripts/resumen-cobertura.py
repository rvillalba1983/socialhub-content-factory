"""Resume la cobertura de LÍNEAS de JaCoCo (jacoco.xml) por módulo.

Imprime una tabla Markdown y, si existe GITHUB_STEP_SUMMARY, la añade al resumen del trabajo. El módulo es el tercer
segmento del paquete (com.socialhub.<módulo>). Ojo: en JaCoCo el nombre es el del PAQUETE (com/socialhub/ai), sin la
clase, así que bastan 3 segmentos; en resumen-mutacion.py el nombre es el de la CLASE y hacen falta 4. En «(raíz)» solo
queda lo que cuelga directamente de com/socialhub. Solo informativo: no hay umbral.
Uso: python3 resumen-cobertura.py backend/target/site/jacoco/jacoco.xml
"""
import collections
import os
import sys
import xml.etree.ElementTree as ET

path = sys.argv[1] if len(sys.argv) > 1 else "target/site/jacoco/jacoco.xml"
if not os.path.exists(path):
    print("Sin informe de cobertura (JaCoCo no generó jacoco.xml).")
    sys.exit(0)

# módulo -> [líneas cubiertas, líneas sin cubrir]
modules = collections.OrderedDict()
for package in ET.parse(path).getroot().iter("package"):
    parts = package.get("name", "").split("/")
    module = parts[2] if len(parts) > 2 else "(raíz)"
    for counter in package.findall("counter"):
        if counter.get("type") == "LINE":
            acc = modules.setdefault(module, [0, 0])
            acc[0] += int(counter.get("covered"))
            acc[1] += int(counter.get("missed"))


def total_of(a):
    return a[0] + a[1]


def pct(a):
    return 100.0 * a[0] / total_of(a) if total_of(a) else 0.0


total = [sum(a[0] for a in modules.values()), sum(a[1] for a in modules.values())]
lines = ["### Cobertura de líneas (JaCoCo, informativa)", "", "| Módulo | Cubiertas | Sin cubrir | Total | % |", "|---|---:|---:|---:|---:|"]
for name, a in sorted(modules.items(), key=lambda kv: (pct(kv[1]), kv[0])):
    lines.append(f"| {name} | {a[0]} | {a[1]} | {total_of(a)} | {pct(a):.0f} % |")
lines.append(f"| **Total** | **{total[0]}** | **{total[1]}** | **{total_of(total)}** | **{pct(total):.0f} %** |")
text = "\n".join(lines)
print(text)
summary = os.environ.get("GITHUB_STEP_SUMMARY")
if summary:
    with open(summary, "a", encoding="utf-8") as f:
        f.write(text + "\n")

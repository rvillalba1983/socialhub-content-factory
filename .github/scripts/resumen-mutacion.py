"""Resume el informe de PIT (mutations.xml) por módulo y por clase.

Imprime una tabla Markdown y, si existe GITHUB_STEP_SUMMARY, la añade al resumen del trabajo.
Cuentan como «matados» KILLED y TIMED_OUT. El porcentaje (matados / total) no cambia: los mutantes sin cobertura
(NO_COVERAGE) cuentan como vivos, igual que en el porcentaje de PIT. Pero se muestran aparte: «Sobreviven» son los
SURVIVED (alguna prueba los ejecuta y no los detecta: falta una comprobación) y «Sin cobertura» los NO_COVERAGE (ninguna
prueba del perfil unitario los ejecuta: falta una prueba). Otros estados (errores de memoria o de ejecución) suman en el
total y en «Otros». Se ignoran los no viables.
Un archivo vacío o no parseable se salta con un aviso a stderr y se lista al final.
Admite varios archivos (uno por módulo en la pasada semanal): se fusionan sumando por clase y por módulo.
Uso: python3 resumen-mutacion.py backend/target/pit-reports/mutations.xml [otro/mutations.xml ...]
"""
import collections
import os
import sys
import xml.etree.ElementTree as ET

paths = sys.argv[1:] or ["target/pit-reports/mutations.xml"]
paths = [p for p in paths if os.path.exists(p)]
if not paths:
    print("Sin informe de mutación (no había clases que mutar).")
    sys.exit(0)

KILLED = {"KILLED", "TIMED_OUT"}
# Acumulador: [matados, sobreviven, sin cobertura, otros]
modules = collections.OrderedDict()
classes = collections.defaultdict(lambda: [0, 0, 0, 0])
invalid = []
for path in paths:
    # Un mutations.xml vacío o roto (p. ej. un módulo cancelado) se salta con un aviso, sin tumbar el resumen
    try:
        root = ET.parse(path).getroot()
    except (ET.ParseError, OSError) as e:
        print(f"Aviso: se salta {path} (sin informe válido: {e})", file=sys.stderr)
        invalid.append(path)
        continue
    for m in root.iter("mutation"):
        status = m.get("status")
        if status in ("NOT_STARTED", "NON_VIABLE"):
            continue
        cls = m.findtext("mutatedClass", "")
        parts = cls.split(".")
        module = parts[2] if len(parts) > 3 else "(raíz)"
        top = cls.split("$")[0]
        slot = 0 if status in KILLED else 1 if status == "SURVIVED" else 2 if status == "NO_COVERAGE" else 3
        for acc in (modules.setdefault(module, [0, 0, 0, 0]), classes[top]):
            acc[slot] += 1


def total_of(a):
    return sum(a)


def pct(a):
    return 100.0 * a[0] / total_of(a) if total_of(a) else 0.0


total = [sum(a[i] for a in modules.values()) for i in range(4)]
others = total[3] > 0
extra_head = " Otros |" if others else ""
extra_sep = "---:|" if others else ""


def row(label, a, bold=False):
    cells = [str(a[0]), str(a[1]), str(a[2])] + ([str(a[3])] if others else []) + [str(total_of(a))]
    cells.append(f"{pct(a):.0f} %")
    if bold:
        cells = [f"**{c}**" for c in cells]
        label = f"**{label}**"
    return "| " + label + " | " + " | ".join(cells) + " |"


header = f"| ETIQUETA | Matados | Sobreviven | Sin cobertura |{extra_head} Total | % |"
sep = f"|---|---:|---:|---:|{extra_sep}---:|---:|"
lines = ["### Pruebas de mutación (PIT)", "", header.replace("ETIQUETA", "Módulo"), sep]
for name, a in sorted(modules.items(), key=lambda kv: pct(kv[1])):
    lines.append(row(name, a))
lines.append(row("Total", total, bold=True))
lines += ["", "<details><summary>Por clase (de menos a más)</summary>", "", header.replace("ETIQUETA", "Clase"), sep]
for name, a in sorted(classes.items(), key=lambda kv: (pct(kv[1]), kv[0])):
    lines.append(row(name.replace("com.socialhub.", ""), a))
lines += ["", "</details>"]
if invalid:
    lines += ["", "Módulos sin informe válido: " + ", ".join(invalid)]
text = "\n".join(lines)
print(text)
summary = os.environ.get("GITHUB_STEP_SUMMARY")
if summary:
    with open(summary, "a", encoding="utf-8") as f:
        f.write(text + "\n")

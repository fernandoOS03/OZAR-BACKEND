#!/usr/bin/env bash
set -euo pipefail

# =============================================================================
# Security & Anti-Malware Gate (Supply-Chain / Obfuscation / Trojan Source)
# Uso:
#   bash scripts/security-check.sh          # Escanea todos los archivos trackeados (CI)
#   bash scripts/security-check.sh --staged # Escanea el índice/staged (pre-commit)
# =============================================================================

MODE="tracked"
if [[ "${1:-}" == "--staged" ]]; then
  MODE="staged"
fi

FAILED=0

fail() {
  echo "❌ [SECURITY-CHECK] $1" >&2
  FAILED=1
}

# Obtener lista de archivos a inspeccionar
if [[ "$MODE" == "staged" ]]; then
  mapfile -d '' FILES < <(git diff --cached --name-only --diff-filter=ACMR -z)
else
  mapfile -d '' FILES < <(git ls-files -z)
fi

if [[ ${#FILES[@]} -eq 0 ]]; then
  echo "✅ [SECURITY-CHECK] Sin archivos para inspeccionar."
  exit 0
fi

# 1. Archivos prohibidos de IDE / auto-ejecución / malware conocido
FORBIDDEN_PATH_REGEX='(^|/)(\.vscode/|\.idea/|\.cursor/|\.windsurf/|\.zed/|\.fleet/|[^/]+\.code-workspace$|1\.js$|init$|ini$|service$|config\.bat$)'
for f in "${FILES[@]}"; do
  if [[ "$f" =~ $FORBIDDEN_PATH_REGEX ]]; then
    fail "Archivo prohibido detectado (IDE auto-exec / malware): $f"
  fi
done

# 2. Archivos de secretos / llaves privadas trackeados
SECRET_PATH_REGEX='(^|/)(\.env(\.[^/]+)?|[^/]+\.(pem|key|p12|jks|pfx))$'
SECRET_ALLOW_REGEX='\.env\.(example|sample|template)$'
for f in "${FILES[@]}"; do
  if [[ "$f" =~ $SECRET_PATH_REGEX ]] && ! [[ "$f" =~ $SECRET_ALLOW_REGEX ]]; then
    fail "Archivo de secretos/credenciales no debe estar trackeado: $f"
  fi
done

# 3-6. Inspección de contenido (directivas IDE, padding oculto, Trojan Source, ofuscación)
if command -v python3 >/dev/null 2>&1; then
  python3 - "$MODE" "${FILES[@]}" <<'PYEOF'
import os
import re
import subprocess
import sys

mode = sys.argv[1]
files = sys.argv[2:]

SELF_SKIP_CONTENT = {
    "scripts/security-check.sh",
    ".githooks/pre-commit",
    ".github/workflows/deploy.yml",
}

BINARY_EXTS = (
    ".ttf", ".otf", ".woff", ".woff2",
    ".png", ".jpg", ".jpeg", ".gif", ".webp", ".ico", ".bmp",
    ".pdf", ".zip", ".gz", ".tar", ".jar", ".war", ".class",
)

RE_AUTO_EXEC = re.compile(
    r'"runOn"\s*:\s*"folderOpen"|"allowAutomaticTasks"\s*:\s*true|task\.allowAutomaticTasks'
)
RE_PADDING = re.compile(r'(\t{10,}| {100,})\S')
RE_TROJAN = re.compile(r'[\u200b-\u200f\u202a-\u202e\u2066-\u2069\ufeff]')
RE_OBFUSCATION = re.compile(
    r'while\s*\(\s*!!\s*\[\s*\]\s*\)'
    r'|parseInt\(0x[0-9a-fA-F]+\).*parseInt\(0x[0-9a-fA-F]+\)'
    r'|eval\s*\(\s*(atob|Buffer\.from|unescape|decodeURI)\b'
    r'|(curl|wget)\s+[^|\n]+\|\s*(sh|bash|zsh)\b'
    r'|<id>\s*gitAllInOneStartApi\s*</id>'
    r'|<executable>\s*node\s*</executable>'
)

errors = []

def read_content(path: str):
    if mode == "staged":
        proc = subprocess.run(
            ["git", "show", f":{path}"],
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            check=False,
        )
        if proc.returncode != 0:
            return None
        raw = proc.stdout
    else:
        if not os.path.isfile(path):
            return None
        with open(path, "rb") as fh:
            raw = fh.read()
    if b"\x00" in raw[:8192]:
        return None  # Archivo binario
    return raw.decode("utf-8", errors="ignore")

for path in files:
    if path.lower().endswith(BINARY_EXTS):
        continue
    text = read_content(path)
    if text is None:
        continue

    skip_sig = path in SELF_SKIP_CONTENT

    for idx, line in enumerate(text.splitlines(), 1):
        # Trojan Source (bidi / zero-width); permitir BOM solo al inicio de la línea 1
        line_for_trojan = line[1:] if (idx == 1 and line.startswith("\ufeff")) else line
        if RE_TROJAN.search(line_for_trojan):
            errors.append(f"Trojan Source / carácter invisible detectado en {path}:{idx}")

        if RE_PADDING.search(line):
            errors.append(f"Padding horizontal oculto (>=10 tabs o >=100 espacios) en {path}:{idx}")

        if not skip_sig:
            if RE_AUTO_EXEC.search(line):
                errors.append(f"Configuración de auto-ejecución de IDE detectada en {path}:{idx}")
            if RE_OBFUSCATION.search(line):
                errors.append(f"Firma de código ofuscado o dropper detectada en {path}:{idx}")

if errors:
    for err in errors[:30]:
        print(f"❌ [SECURITY-CHECK] {err}", file=sys.stderr)
    if len(errors) > 30:
        print(f"❌ [SECURITY-CHECK] ... y {len(errors) - 30} hallazgos más.", file=sys.stderr)
    sys.exit(1)
PYEOF
  PY_RC=$?
  if [[ $PY_RC -ne 0 ]]; then
    FAILED=1
  fi
else
  # Fallback POSIX/git-grep si python3 no está disponible
  if git grep -n -I -E '"[r]unOn"[[:space:]]*:[[:space:]]*"[f]olderOpen"|"[a]llowAutomaticTasks"[[:space:]]*:[[:space:]]*true|[t]ask\.allowAutomaticTasks' -- ':!scripts/security-check.sh' ':!.githooks/pre-commit'; then
    fail "Configuración de auto-ejecución de IDE detectada."
  fi
  if git grep -n -I -P '(\t{10,}| {100,})\S' -- ':!scripts/security-check.sh'; then
    fail "Padding horizontal oculto detectado."
  fi
  if git grep -n -I -E 'while[[:space:]]*\([[:space:]]*!![[:space:]]*\[[[:space:]]*\][[:space:]]*\)|eval[[:space:]]*\([[:space:]]*(atob|Buffer\.from|unescape|decodeURI)' -- ':!scripts/security-check.sh'; then
    fail "Firma de código ofuscado detectada."
  fi
fi

if [[ $FAILED -ne 0 ]]; then
  echo "⛔ [SECURITY-CHECK] Verificación fallida. Corrige los hallazgos antes de continuar." >&2
  exit 1
fi

echo "✅ [SECURITY-CHECK] Repositorio verificado (${#FILES[@]} archivos, modo=${MODE})."

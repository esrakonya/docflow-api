#!/usr/bin/env bash
#
# Builds the buyer package: dist/docflow-api-<version>.zip
#
#   scripts/release.sh v1.0.0
#   scripts/release.sh v1.0.0 --license path/to/other-license.txt
#
# The package is made with `git archive` from a tag, so it holds only files that git tracks
# at that tag: an untracked .env, uploads/ or target/ cannot end up in it. On top of that:
#   - files marked export-ignore in .gitattributes are left out (this script, the portfolio LICENSE,
#     packaging/)
#   - the buyer's license is added as LICENSE: packaging/BUYER-LICENSE.txt at the tag, or the
#     file given with --license
#   - two README sections written for the public repo (clone, license) are rewritten for a buyer
#   - documentation/index.html is rendered from that README, for reading offline
#   - the result is checked for secrets and for the files a buyer needs; any problem stops the build
#
# Rendering the documentation calls GitHub's Markdown API through the `gh` CLI. Only the
# README is sent, and it is already public.

set -euo pipefail

die() { echo "release: $*" >&2; exit 1; }

TAG="${1:-}"
[[ "$TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "usage: scripts/release.sh vX.Y.Z [--license FILE]"
shift
LICENSE_FILE=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --license) LICENSE_FILE="${2:-}"; shift 2 ;;
    *) die "unknown argument: $1" ;;
  esac
done
if [[ -n "$LICENSE_FILE" ]]; then
  [[ -s "$LICENSE_FILE" ]] || die "license file not found or empty: $LICENSE_FILE"
  LICENSE_FILE="$(cd "$(dirname "$LICENSE_FILE")" && pwd)/$(basename "$LICENSE_FILE")"
fi

REPO="$(git rev-parse --show-toplevel)"
cd "$REPO"
git rev-parse -q --verify "refs/tags/$TAG" >/dev/null || die "tag $TAG does not exist"
command -v gh >/dev/null || die "the gh CLI is needed to render the documentation"

VERSION="${TAG#v}"
POM_VERSION="$(git show "$TAG:pom.xml" | python3 -I -c '
import sys, xml.etree.ElementTree as ET
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
print(ET.parse(sys.stdin).getroot().find("m:version", ns).text)')"
[[ "$POM_VERSION" == "$VERSION" ]] || die "pom.xml at $TAG says $POM_VERSION, tag says $VERSION"

NAME="docflow-api-$VERSION"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
git archive --format=tar --prefix="$NAME/" "$TAG" | tar -x -C "$WORK"
PKG="$WORK/$NAME"

# The buyer's license replaces the portfolio LICENSE. By default it is the one committed at the
# tag, so the package always carries the license text of the version it was built from.
if [[ -n "$LICENSE_FILE" ]]; then
  cp "$LICENSE_FILE" "$PKG/LICENSE"
else
  git show "$TAG:packaging/BUYER-LICENSE.txt" > "$PKG/LICENSE" 2>/dev/null \
    || die "packaging/BUYER-LICENSE.txt is not in $TAG; give the license with --license FILE"
  [[ -s "$PKG/LICENSE" ]] || die "packaging/BUYER-LICENSE.txt is empty in $TAG"
fi
# export-ignore can leave a folder empty (scripts/ holds only this script).
find "$PKG" -type d -empty -delete

# README: the public repo's install and license sections do not fit a buyer's copy.
python3 -I - "$PKG/README.md" <<'PY'
import sys
path = sys.argv[1]
text = open(path, encoding="utf-8").read()
replacements = [
    ("### 1. Clone\n\n```bash\ngit clone https://github.com/esrakonya/docflow-api.git\ncd docflow-api\n```",
     "### 1. Unpack\n\nUnzip the package and open a terminal in the unpacked folder:\n\n```bash\nunzip docflow-api-*.zip\ncd docflow-api-*/\n```"),
    ("DocFlow API is proprietary software. The source code is publicly visible for portfolio and evaluation purposes only; using, copying, or distributing it requires a license from the author. See [LICENSE](LICENSE).",
     "Your use of DocFlow API is governed by the license you received with this package. See [LICENSE](LICENSE)."),
]
for old, new in replacements:
    if text.count(old) != 1:
        sys.exit("release: README section not found (was the README changed?): " + old.splitlines()[0])
    text = text.replace(old, new)
open(path, "w", encoding="utf-8").write(text)
PY

# Offline documentation, rendered the way GitHub renders the README.
mkdir -p "$PKG/documentation"
gh api -X POST /markdown -f mode=gfm -F text=@"$PKG/README.md" > "$WORK/readme-body.html"
python3 -I - "$WORK/readme-body.html" "$PKG/documentation/index.html" "$VERSION" <<'PY'
import sys, re
body_path, out, version = sys.argv[1:]
body = open(body_path, encoding="utf-8").read()

# The Markdown API leaves headings without ids, so "#section" links would go nowhere offline.
# Give each heading the id GitHub would: lower case, punctuation dropped, spaces to hyphens,
# "-1", "-2", ... for repeats.
seen = {}
def add_id(match):
    level, inner = match.group(1), match.group(2)
    text = re.sub(r"<[^>]+>", "", inner).strip().lower()
    slug = re.sub(r"[^\w\- ]", "", text).replace(" ", "-")
    n = seen.get(slug, 0)
    seen[slug] = n + 1
    if n:
        slug = f"{slug}-{n}"
    return f'<h{level} id="{slug}">{inner}</h{level}>'
body = re.sub(r"<h([1-6])>(.*?)</h\1>", add_id, body, flags=re.S)
missing = sorted(set(re.findall(r'href="#([^"]+)"', body)) - set(re.findall(r' id="([^"]+)"', body)))
if missing:
    sys.exit("release: documentation links with no target: " + ", ".join(missing))

# Links and images that point at files in the package (LICENSE, docs/images/...) are
# one folder up from documentation/.
body = re.sub(r'(href|src)="(?!https?:|#|mailto:)([^"]+)"', r'\1="../\2"', body)
html = f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>DocFlow API {version} — Documentation</title>
<style>
  body {{ max-width: 980px; margin: 0 auto; padding: 32px 24px 64px; font: 16px/1.6 -apple-system, "Segoe UI", Helvetica, Arial, sans-serif; color: #1f2328; }}
  h1, h2 {{ border-bottom: 1px solid #d1d9e0; padding-bottom: .3em; }}
  h2 {{ margin-top: 2em; }}
  a {{ color: #0969da; }}
  code {{ background: #eff1f3; padding: .15em .35em; border-radius: 6px; font-size: 85%; }}
  pre {{ background: #f6f8fa; padding: 16px; border-radius: 6px; overflow: auto; }}
  pre code {{ background: none; padding: 0; font-size: 85%; }}
  table {{ border-collapse: collapse; display: block; overflow: auto; }}
  th, td {{ border: 1px solid #d1d9e0; padding: 6px 13px; }}
  tr:nth-child(2n) {{ background: #f6f8fa; }}
  img {{ max-width: 100%; }}
</style>
</head>
<body>
<p><small>DocFlow API {version} · offline copy of README.md</small></p>
{body}
</body>
</html>
"""
open(out, "w", encoding="utf-8").write(html)
PY

# Checks: nothing secret, everything a buyer needs.
cd "$WORK"
problems=()
while IFS= read -r f; do problems+=("forbidden file: $f"); done < <(
  find "$NAME" \( -name .env -o -name '*.pem' -o -name '*.key' -o -name '*.p12' -o -name cookies.txt \
       -o -path "$NAME/uploads" -o -path "$NAME/target" -o -name .idea -o -name .DS_Store \) -print)
while IFS= read -r hit; do problems+=("looks like a secret: $hit"); done < <(
  grep -rIEno 'sk_live_[A-Za-z0-9]{10,}|sk_test_[A-Za-z0-9]{20,}|rk_(live|test)_[A-Za-z0-9]{20,}|whsec_[A-Za-z0-9]{20,}|sk-ant-[A-Za-z0-9_-]{20,}|AIza[0-9A-Za-z_-]{30,}' "$NAME" | cut -c1-120 || true)
for required in README.md LICENSE CHANGELOG.md THIRD-PARTY-NOTICES.txt .env.example docker-compose.yml Dockerfile pom.xml mvnw documentation/index.html; do
  [[ -e "$NAME/$required" ]] || problems+=("missing: $required")
done
grep -q "esrakonya/docflow-api.git" "$NAME/README.md" && problems+=("README still tells the buyer to git clone")
[[ -e "$NAME/docs/marketplace" ]] && problems+=("the marketplace listing text is in the package")
[[ -e "$NAME/packaging" ]] && problems+=("the packaging folder is in the package")
# Every local link and image in the offline documentation must point at a file in the package.
while IFS= read -r ref; do problems+=("documentation points at a missing file: $ref"); done < <(
  python3 -I - "$NAME/documentation/index.html" <<'PY'
import sys, re, os
from urllib.parse import unquote
page = sys.argv[1]
html = open(page, encoding="utf-8").read()
for ref in sorted(set(re.findall(r'(?:href|src)="(?!https?:|#|mailto:)([^"#]+)', html))):
    if not os.path.exists(os.path.join(os.path.dirname(page), unquote(ref))):
        print(ref)
PY
)
git -C "$REPO" show "$TAG:LICENSE" | cmp -s - "$NAME/LICENSE" && problems+=("LICENSE is still the portfolio license")
if [[ ${#problems[@]} -gt 0 ]]; then
  printf 'release: %s\n' "${problems[@]}" >&2
  exit 1
fi

cd "$REPO"
mkdir -p dist
ZIP="dist/$NAME.zip"
rm -f "$ZIP"
(cd "$WORK" && zip -qrX - "$NAME") > "$ZIP"
echo "built $ZIP ($(unzip -Z1 "$ZIP" | grep -vc '/$') files)"
shasum -a 256 "$ZIP"

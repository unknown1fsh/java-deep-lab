"""Validate the shared README outline and the checked-in visual assets."""
import re
from pathlib import Path

root = Path(__file__).resolve().parents[1]
readmes = [root / name for name in ("README.md", "README.tr.md")]
outlines = []
for readme in readmes:
    source = readme.read_text(encoding="utf-8")
    structural_text = re.sub(r"```[^\n]*\n.*?^```$", "", source, flags=re.M | re.S)
    headings = re.findall(r"^(#+) (.+)$", structural_text, flags=re.M)
    sections = re.findall(r"^<!-- section:([a-z-]+) -->\n(#+) ", structural_text, flags=re.M)
    if len(sections) != len(headings) - 1 or len(set(sections)) != len(sections):
        raise SystemExit(f"{readme.name}: every section needs a unique shared ID")
    outlines.append((headings[0], sections))
    counterpart = next(path for path in readmes if path != readme)
    if f"]({counterpart.name})" not in source.splitlines()[0]:
        raise SystemExit(f"{readme.name}: missing language link")
    for asset in re.findall(r"docs/images/[\w.-]+", source):
        if not (root / asset).is_file():
            raise SystemExit(f"{readme.name}: missing asset {asset}")

if outlines[0] != outlines[1]:
    raise SystemExit("README headings differ in order, depth, or section ID")
assets = list((root / "docs/images").iterdir())
if sum(asset.stat().st_size for asset in assets if asset.is_file()) > 12_000_000:
    raise SystemExit("README asset directory exceeds 12 MB")
for gif in (root / "docs/images").glob("demo-*.gif"):
    if gif.stat().st_size > 8_000_000:
        raise SystemExit(f"{gif.name} exceeds 8 MB")
print(f"Verified {len(outlines[0][1])} sections in both READMEs and the visual asset budget")

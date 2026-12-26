#!/usr/bin/env python3
"""Generate matching app assets and static website legal draft pages."""
from html import escape
from pathlib import Path
import argparse
import json
import re

BASE = Path(__file__).resolve().parents[1]
CONFIG = BASE / "legal/operator.json"
TEMPLATES = BASE / "legal/templates"
DOCS = BASE / "docs"
PAGES = {
    "privacy": ("privacy.html", "app/src/main/assets/privacy_de.txt"),
    "privacy-play-test": ("privacy-play-test.html", "app/src/play/assets/privacy_de.txt"),
    "impressum": ("impressum.html", "app/src/main/assets/impressum_de.txt"),
    "nutzungsbedingungen": ("nutzungsbedingungen.html", "app/src/main/assets/terms_de.txt"),
    "website-datenschutz": ("website-datenschutz.html", None),
}
# Neither a filled config nor this check alone establishes compliance.
def require_public_ready(config, rendered):
    fields = ("legal_name", "postal_address", "additional_contact", "additional_disclosures")
    missing = [k for k in fields if not isinstance(config.get(k), str) or not config[k].strip()]
    if config.get("public_ready") is not True:
        missing.append("explicit public release approval")
    if any("vor Freigabe" in value or "vor öffentlicher Freigabe" in value or
           "Vor Freigabe" in value or "vor Veröffentlichung" in value
           for value in rendered.values()):
        missing.append("unresolved legal draft text")
    if missing:
        raise SystemExit("NOT PUBLICATION READY: " + ", ".join(missing))


def render_text(name, config):
    ready = config.get("public_ready") is True
    operator = "\n".join(filter(None, [
        config["brand"],
        config.get("legal_name") or "Rechtlicher Betreiber: noch nicht eingetragen.",
        config.get("postal_address") or "Ladungsfähige Anschrift: noch nicht eingetragen.",
        config["email"],
        config.get("additional_contact"),
    ]))
    if not ready:
        operator += "\nEntwurf für die Beta – noch nicht für die öffentliche Veröffentlichung freigegeben."
    text = (TEMPLATES / f"{name}.txt").read_text(encoding="utf-8")
    fields = {"OPERATOR": operator, "EMAIL": config["email"],
              "STATUS": "Freigegebene Fassung" if ready else "Entwurf · Beta",
              "DISCLOSURES": config.get("additional_disclosures") or
              "Weitere erforderliche Angaben (z. B. Register, Umsatzsteuer-ID, Verbraucherstreitbeilegung, soweit einschlägig) vor Freigabe prüfen und ergänzen."}
    for key, value in fields.items():
        text = text.replace("@" + key + "@", value)
    assert not re.search(r"@[A-Z_]+@", text), name
    return text


def page(title, content, ready):
    esc = escape
    robots = '' if ready else '<meta name="robots" content="noindex,nofollow">'
    notice = '' if ready else '<aside class="notice">Beta-Entwurf: Betreiberangaben und rechtliche Prüfung fehlen. Noch nicht zur öffentlichen Verwendung freigegeben.</aside>'
    return f"""<!doctype html>
<html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
{robots}
<title>{esc(title)} | TOVEX Studios</title><link rel="stylesheet" href="assets/site.css"></head>
<body><a class="skip" href="#content">Zum Inhalt</a>
<header class="site-header"><a class="brand" href="index.html">TOVEX<span>STUDIOS</span></a><nav aria-label="Hauptnavigation"><a href="index.html">MotoLean</a><a href="impressum.html">Impressum</a><a href="privacy.html">Datenschutz</a></nav></header>
<main id="content">{notice}
{content}
</main><footer><div><strong>TOVEX Studios</strong><p>Android-Apps &amp; digitale Projekte</p></div><nav aria-label="Rechtliches"><a href="impressum.html">Impressum</a><a href="privacy.html">App-Datenschutz</a><a href="privacy-play-test.html">Play-Test-Datenschutz</a><a href="nutzungsbedingungen.html">Nutzungshinweise</a><a href="website-datenschutz.html">Website-Datenschutz</a></nav></footer>
</body></html>
"""


def html_document(text, ready):
    parts = text.strip().split("\n\n")
    title, date = parts[0].splitlines()
    def linked(s):
        # Escape first; keep links clickable without loading external content.
        s = escape(s)
        def link(match):
            url = match.group(0).rstrip(".,;)")
            return '<a href="' + url + '">' + url + '</a>' + match.group(0)[len(url):]
        s = re.sub(r"https://[^\s<]+", link, s)
        return s
    blocks = [f'<h1>{escape(title)}</h1><p class="date">{escape(date)}</p>']
    for block in parts[1:]:
        lines = block.splitlines()
        blocks.append(f'<section class="legal-section"><h2>{escape(lines[0])}</h2><p>{linked(chr(10).join(lines[1:]))}</p></section>')
    return page(title, "\n".join(blocks), ready)


def outputs():
    config = json.loads(CONFIG.read_text(encoding="utf-8"))
    ready = config.get("public_ready") is True
    rendered = {name: render_text(name, config) for name in PAGES}
    if ready:
        require_public_ready(config, rendered)
    result = {BASE / "app/src/main/assets/support_email.txt": config["email"] + "\n"}
    for key, (html, asset) in PAGES.items():
        result[DOCS / html] = html_document(rendered[key], ready)
        if asset:
            result[BASE / asset] = rendered[key]
    template = (TEMPLATES / "index.html").read_text(encoding="utf-8")
    result[DOCS / "index.html"] = page("MotoLean", template.replace("@EMAIL@", escape(config["email"])), ready)
    return config, rendered, result


def generate(check=False, public=False):
    config, rendered, result = outputs()
    if public:
        require_public_ready(config, rendered)
    for path, content in result.items():
        if check:
            if not path.exists() or path.read_text(encoding="utf-8") != content:
                raise SystemExit(f"Generated legal document out of date: {path.relative_to(BASE)}")
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
    print("Legal documents:", "verified" if check else "generated", "(public approval:", config["public_ready"], ")")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--public-ready", action="store_true")
    args = parser.parse_args()
    generate(args.check, args.public_ready)

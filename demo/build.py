"""Junta la demo en un solo HTML que se abre con doble clic, con la página real de la pulsera dentro."""
import base64
import json
import re
from pathlib import Path

DEMO = Path(__file__).resolve().parent
WEARABLE = DEMO.parent / "wearable" / "src"
OUT = DEMO / "dist" / "index.html"


def block(source, tag):
    return re.search(rf"<{tag}>\n(.*?)</{tag}>", source, re.S).group(1)


def web_css(css):
    """Vela limita las líneas con `lines`; el navegador lo hace con line-clamp."""
    return re.sub(r"lines: (\d+);", r"display: -webkit-box; -webkit-box-orient: vertical; "
                  r"-webkit-line-clamp: \1; overflow: hidden;", css)


def main():
    page = (WEARABLE / "pages/live/live.ux").read_text(encoding="utf-8")
    modules = {f.name: f.read_text(encoding="utf-8") for f in (WEARABLE / "common").glob("*.js")}
    modules |= {name: (DEMO / name).read_text(encoding="utf-8") for name in ("phone.js", "channel.js", "app.js")}
    modules["live.js"] = f"export const template = {json.dumps(block(page, 'template'))}\n{block(page, 'script')}"

    # Un HTML abierto con doble clic no puede importar archivos: cada módulo viaja dentro como data: URL.
    imports = {}
    for name, code in modules.items():
        code = re.sub(r"from '[./]+(?:common/)?([\w-]+\.js)'", r"from '\1'", code)
        imports[name] = "data:text/javascript;base64," + base64.b64encode(code.encode()).decode()

    html = (DEMO / "index.html").read_text(encoding="utf-8")
    for mark, value in {"/*VELA_CSS*/": web_css(block(page, "style")),
                        "{/*IMPORTS*/}": json.dumps({"imports": imports})}.items():
        if html.count(mark) != 1:
            raise SystemExit(f"index.html debe tener una sola marca {mark}")
        html = html.replace(mark, value)
    OUT.parent.mkdir(exist_ok=True)
    OUT.write_text(html, encoding="utf-8", newline="\n")
    print(f"{OUT.relative_to(DEMO.parent).as_posix()}: {OUT.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()

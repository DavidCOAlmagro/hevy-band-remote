"""Valida los ejemplos del protocolo: los ok-* deben cumplir el esquema y los bad-* no."""
import json
import sys
from pathlib import Path

from jsonschema import Draft202012Validator

BASE = Path(__file__).resolve().parent.parent / "protocol"
MAX_BYTES = 1024


def main():
    schema = json.loads((BASE / "schema" / "message.schema.json").read_text(encoding="utf-8"))
    validator = Draft202012Validator(schema)
    errors = []
    files = sorted((BASE / "examples").glob("*.json"))
    for file in files:
        text = file.read_text(encoding="utf-8")
        valid = validator.is_valid(json.loads(text))
        if valid != file.name.startswith("ok-"):
            errors.append(f"{file.name}: valido={valid}, no es lo esperado")
        if len(text.encode("utf-8")) > MAX_BYTES:
            errors.append(f"{file.name}: supera {MAX_BYTES} bytes")
    print("\n".join(errors) or f"{len(files)} ejemplos correctos")
    return 1 if errors or not files else 0


if __name__ == "__main__":
    sys.exit(main())

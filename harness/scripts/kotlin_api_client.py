"""Read the app's Retrofit interfaces and Moshi DTOs for the common check-api-contract.py.

Model shape: harness/scripts/lib/openapi_contract.py in the common harness, which also puts source_text on
sys.path. What cannot be read is listed under "unresolved", never skipped.
"""

import re

from source_text import closing, line_of, split_top, strip_comments

_HTTP = re.compile(r"@(GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS|HTTP)\s*\(")
_FUN = re.compile(r"(?:\s|@\w+(?:\([^)]*\))?|suspend)*fun\s+(\w+)\s*\(")
_CLASS = re.compile(r"\bclass\s+(\w+Dto)\s*\(")
_FIELD = re.compile(r'((?:@[\w:.]+(?:\([^)]*\))?\s*)*)(?:(?:private|internal|public|override)\s+)*va[lr]\s+(\w+)\s*:\s*([^=]+?)\s*(=.*)?$', re.S)
_JSON_NAME = re.compile(r'@(?:field:|param:)?Json\(\s*name\s*=\s*"([^"]+)"')
_TO_JSON = re.compile(r"\bfun\s+toJson\s*\(([^)]*)\)\s*\{")
_SCALARS = {"String": "string", "Boolean": "boolean", "Int": "integer", "Long": "integer", "Double": "number", "Float": "number"}


def _type(text):
    """(model type or None when unknown, nullable)."""
    text = text.strip()
    nullable = text.endswith("?")
    text = text.rstrip("?").strip()
    if text in _SCALARS:
        return {"type": _SCALARS[text], **({"bits": 32} if text == "Int" else {})}, nullable
    array = re.fullmatch(r"(?:List|Set|Collection|Array)<(.+)>", text, re.S)
    if array:
        items, _ = _type(array.group(1))
        return (items and {"type": "array", "items": items}), nullable
    if re.fullmatch(r"\w+Dto", text):
        return {"type": "dto", "name": text}, nullable
    return None, nullable


def _null_writers(sources):
    """DTO -> wire names its registered custom adapter always writes, nulls included."""
    everything = "\n".join(sources.values())
    writers = {}
    for text in sources.values():
        for match in _TO_JSON.finditer(text):
            dto = re.search(r":\s*(\w+Dto)\b", match.group(1))
            owner = re.findall(r"\bclass\s+(\w+)", text[:match.start()])
            body = text[match.end() - 1:closing(text, match.end() - 1)]
            if dto and owner and re.search(rf"\.add\(\s*{owner[-1]}\(", everything):
                writers[dto.group(1)] = (set(re.findall(r'\.name\(\s*"([^"]+)"', body)), "serializeNulls = true" in body)
    return writers


def api_client_model(app_root):
    sources = {}
    for path in sorted((app_root / "app/src/main").rglob("*.kt")):
        sources[path.relative_to(app_root).as_posix()] = strip_comments(path.read_text(encoding="utf-8"))
    model = {"operations": [], "dtos": {}, "unresolved": []}
    writers = _null_writers(sources)
    for path, text in sources.items():
        for match in _CLASS.finditer(text):
            _read_dto(model, writers, path, text, match)
        for match in _HTTP.finditer(text):
            _read_operation(model, path, text, match)
    return model


def _read_dto(model, writers, path, text, match):
    name, where = match.group(1), f"{path}:{line_of(text, match.start())}"
    if name in model["dtos"]:
        model["unresolved"].append(f"{where}: {name} is declared more than once")
        return
    fields = {}
    for parameter in split_top(text[match.end():closing(text, match.end() - 1)]):
        field = _FIELD.match(parameter)
        kind, nullable = _type(field.group(3)) if field else (None, False)
        if not kind:
            model["unresolved"].append(f"{where}: {name} has a field this check cannot read: {' '.join(parameter.split())}")
            continue
        wire = _JSON_NAME.search(field.group(1))
        # Moshi leaves null out of a request, and uses the Kotlin default for a missing response value.
        fields[wire.group(1) if wire else field.group(2)] = {
            "type": kind, "absent_ok": nullable or bool(field.group(4)), "null_ok": nullable,
            "sends": ["value", "omit"] if nullable else ["value"]}
    if name in writers:
        written, explicit_null = writers[name]
        if written != set(fields):
            model["unresolved"].append(f"{where}: the custom adapter of {name} writes {sorted(written)}, its fields are {sorted(fields)}")
        for spec in fields.values():
            if explicit_null and "omit" in spec["sends"]:
                spec["sends"] = ["value", "null"]
    model["dtos"][name] = {"where": where, "fields": fields}


def _read_operation(model, path, text, match):
    where = f"{path}:{line_of(text, match.start())}"
    end = closing(text, match.end() - 1)
    arguments, method = text[match.end():end], match.group(1)
    if method == "HTTP":
        named = re.search(r'\bmethod\s*=\s*"([A-Z]+)"', arguments)
        method = named and named.group(1)
        route = re.search(r'\bpath\s*=\s*"([^"]+)"', arguments)
    else:
        route = re.fullmatch(r'\s*(?:value\s*=\s*)?"([^"]+)"\s*', arguments)
    function = _FUN.match(text, end + 1)
    if not (method and route and function):
        model["unresolved"].append(f"{where}: cannot read the {match.group(1)} call")
        return
    close = closing(text, function.end() - 1)
    query, request, problems = {}, None, []
    for parameter in split_top(text[function.end():close]):
        annotated = re.match(r'@(\w+)(?:\(\s*(?:value\s*=\s*)?"([^"]*)"[^)]*\))?\s*\w+\s*:\s*([^=]+)', parameter)
        kind = annotated and annotated.group(1)
        declared = _type(annotated.group(3))[0] if annotated else None
        if kind in ("Header", "Path"):
            continue
        if kind == "Query" and annotated.group(2) and declared:
            query[annotated.group(2)] = declared
        elif kind == "Body" and declared:
            request = declared
        else:
            problems.append(" ".join(parameter.split()))
    result = re.match(r"\s*:\s*((?:[\w.]+)(?:<[^\n]*>)?\??)", text[close + 1:])
    returned = re.sub(r"^(?:Response|Call)<(.+)>$", r"\1", result.group(1)) if result else "Unit"
    response = None if returned in ("Unit", "Void", "ResponseBody") else _type(returned)[0]
    if returned not in ("Unit", "Void", "ResponseBody") and response is None:
        problems.append(f"returns {returned}")
    model["unresolved"] += [f"{where}: {function.group(1)}: cannot read '{problem}'" for problem in problems]
    model["operations"].append({"method": method, "path": "/" + route.group(1).lstrip("/"), "query": query,
                                "request": request, "response": response, "where": where})

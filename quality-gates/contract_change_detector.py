#!/usr/bin/env python3
"""Conservative compatibility check for the project's own published OpenAPI/JSON schemas.
Not a substitute for provider verification. Unsupported schema constructs are flagged.
"""
from __future__ import annotations
import argparse
import json
from pathlib import Path
import yaml

HTTP = {"get", "post", "put", "patch", "delete", "head", "options", "trace"}

def deref(schema, doc):
    seen = set()
    while isinstance(schema, dict) and "$ref" in schema:
        ref = schema["$ref"]
        if not ref.startswith("#/") or ref in seen:
            raise ValueError(f"Unsupported or cyclic reference: {ref}")
        seen.add(ref)
        schema = doc
        for key in ref[2:].split("/"):
            schema = schema[key.replace("~1", "/").replace("~0", "~")]
    return schema

def compare_schema(old, new, old_doc, new_doc, path, mode, issues):
    old, new = deref(old, old_doc), deref(new, new_doc)
    if not isinstance(old, dict) or not isinstance(new, dict):
        if old != new: issues.append(f"{path}: schema changed")
        return
    for construct in ("oneOf", "anyOf", "allOf", "not", "if", "then", "else"):
        if old.get(construct) != new.get(construct): issues.append(f"{path}: {construct} changed; manual review required")
    for key in ("type", "format", "const"):
        if old.get(key) != new.get(key): issues.append(f"{path}: {key} changed")
    if old.get("nullable", False) != new.get("nullable", False): issues.append(f"{path}: nullability changed")
    a, b = old.get("enum"), new.get("enum")
    if a != b:
        if mode == "request" and (a is None or b is not None and not set(a) <= set(b)): issues.append(f"{path}: request enum narrowed")
        if mode == "response" and (b is None or a is not None and not set(b) <= set(a)): issues.append(f"{path}: response enum widened")
    for lower in ("minimum", "minLength", "minItems"):
        before, after = old.get(lower, float("-inf")), new.get(lower, float("-inf"))
        if (mode == "request" and after > before) or (mode == "response" and after < before): issues.append(f"{path}: incompatible {lower}")
    for upper in ("maximum", "maxLength", "maxItems"):
        before, after = old.get(upper, float("inf")), new.get(upper, float("inf"))
        if (mode == "request" and after < before) or (mode == "response" and after > before): issues.append(f"{path}: incompatible {upper}")
    if old.get("pattern") != new.get("pattern"): issues.append(f"{path}: pattern changed; manual review required")
    old_props, new_props = old.get("properties", {}), new.get("properties", {})
    old_required, new_required = set(old.get("required", [])), set(new.get("required", []))
    if mode == "request":
        for key in new_required - old_required: issues.append(f"{path}: new mandatory request property {key}")
        for key in old_props.keys() - new_props.keys(): issues.append(f"{path}: removed request property {key}")
    else:
        for key in old_required - new_required: issues.append(f"{path}: response property no longer guaranteed {key}")
        for key in old_props.keys() - new_props.keys(): issues.append(f"{path}: removed response property {key}")
    for key in old_props.keys() & new_props.keys(): compare_schema(old_props[key], new_props[key], old_doc, new_doc, f"{path}.{key}", mode, issues)
    if "items" in old or "items" in new: compare_schema(old.get("items", {}), new.get("items", {}), old_doc, new_doc, f"{path}[]", mode, issues)
    if old.get("additionalProperties", True) != new.get("additionalProperties", True): issues.append(f"{path}: additionalProperties changed; manual review required")

def content(old, new, old_doc, new_doc, path, mode, issues):
    for media, definition in old.get("content", {}).items():
        if media not in new.get("content", {}): issues.append(f"{path}: removed content type {media}"); continue
        compare_schema(definition.get("schema", {}), new["content"][media].get("schema", {}), old_doc, new_doc, path + " " + media, mode, issues)

def compare_openapi(old, new):
    issues = []
    for path, old_methods in old.get("paths", {}).items():
        new_methods = new.get("paths", {}).get(path, {})
        for method, operation in old_methods.items():
            if method not in HTTP: continue
            label = f"{method.upper()} {path}"
            if method not in new_methods: issues.append(f"{label}: removed operation"); continue
            other = new_methods[method]
            if operation.get("security") != other.get("security") or operation.get("x-role") != other.get("x-role"): issues.append(f"{label}: access contract changed")
            p = {(x["in"], x["name"]): x for x in operation.get("parameters", [])}
            q = {(x["in"], x["name"]): x for x in other.get("parameters", [])}
            for k, v in p.items():
                if k not in q: issues.append(f"{label}: removed parameter {k}"); continue
                if not v.get("required", False) and q[k].get("required", False): issues.append(f"{label}: parameter made required {k}")
                compare_schema(v.get("schema", {}), q[k].get("schema", {}), old, new, f"{label} {k}", "request", issues)
            for k in q.keys() - p.keys():
                if q[k].get("required", False): issues.append(f"{label}: new mandatory parameter {k}")
            a, b = operation.get("requestBody", {}), other.get("requestBody", {})
            if not a.get("required", False) and b.get("required", False): issues.append(f"{label}: request body made required")
            content(a, b, old, new, label + " request", "request", issues)
            for code, res in operation.get("responses", {}).items():
                if code not in other.get("responses", {}): issues.append(f"{label}: removed response {code}"); continue
                content(res, other["responses"][code], old, new, label + " response " + code, "response", issues)
    return sorted(set(issues))

def main():
    parser = argparse.ArgumentParser(); parser.add_argument("--baseline", type=Path, default=Path("contracts/baseline/openapi-v0.1.yaml")); parser.add_argument("--current", type=Path, default=Path("contracts/openapi.yaml")); parser.add_argument("--event-baseline", type=Path, default=Path("contracts/baseline/event-envelope-v1.json")); parser.add_argument("--event-current", type=Path, default=Path("contracts/event-envelope.schema.json")); args=parser.parse_args()
    issues = compare_openapi(yaml.safe_load(args.baseline.read_text()), yaml.safe_load(args.current.read_text()))
    old, new = json.loads(args.event_baseline.read_text()), json.loads(args.event_current.read_text())
    compare_schema(old, new, old, new, "event v1", "response", issues)
    for issue in issues: print("BREAKING:", issue)
    print(f"Contract gate: {len(issues)} compatibility issues")
    return bool(issues)

if __name__ == "__main__": raise SystemExit(main())

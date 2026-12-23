"""Shared resolver for the pinned UCP contract bundle (used by the check-ucp-* scripts)."""
from __future__ import annotations

import re
from pathlib import Path

METADATA_FILES = ("manifest.json", "provenance.json")


def candidate_locations(root: Path) -> list[Path]:
    """All automatic bundle locations, in search order."""
    return [
        root / "src/test/resources/ucp-contract/2026-08-25",                    # inside aionn-ucp
        root / "modules/ucp/src/test/resources/ucp-contract/2026-08-25",        # legacy modulith layout
        root.parent / "aionn-ucp/src/test/resources/ucp-contract/2026-08-25",   # sibling checkout
    ]


def resolve_bundle(root: Path, explicit: Path | None) -> Path:
    """Returns the bundle directory to use.

    An explicit path (``--bundle`` / ``UCP_BUNDLE``) is authoritative: it is returned as-is and is
    never replaced by a discovered candidate, so the caller's manifest/provenance checks validate
    exactly the requested directory. Without an explicit path, the candidate locations are searched
    in order and only a directory containing both metadata files qualifies.
    """
    if explicit is not None:
        return explicit.resolve()
    candidates = candidate_locations(root)
    for candidate in candidates:
        if all((candidate / name).is_file() for name in METADATA_FILES):
            return candidate.resolve()
    return candidates[0]


def not_found_message(root: Path, explicit: Path | None) -> str:
    if explicit is not None:
        return "pinned UCP contract bundle not found at %s; pass --bundle/--set UCP_BUNDLE to a directory with manifest.json and provenance.json" % explicit
    return "pinned UCP contract bundle not found; looked at %s" % ", ".join(str(c) for c in candidate_locations(root))


def patch_script(path: Path, fixture_mode: bool) -> None:
    s = path.read_text(encoding="utf-8")
    # drop the duplicated resolver block
    s2 = re.sub(r"\n\ndef _resolve_bundle\(explicit: Path \| None\) -> Path:.*?return candidates\[0\]\n", "\n", s, flags=re.S)
    if s2 == s:
        raise SystemExit("resolver block not found in %s" % path)
    s = s2
    # import the shared helper next to the other imports
    if "from ucp_contract_bundle import" not in s:
        s = s.replace("from pathlib import Path\n", "from pathlib import Path\n\nfrom ucp_contract_bundle import not_found_message, resolve_bundle\n", 1)
    s = s.replace("BUNDLE = _resolve_bundle(args.bundle)", "BUNDLE = resolve_bundle(ROOT, args.bundle)")
    if fixture_mode:
        s = s.replace('raise SystemExit(f"pinned UCP contract bundle not found (looked at {BUNDLE}); pass --bundle or set UCP_BUNDLE")',
                      "raise SystemExit(not_found_message(ROOT, args.bundle))")
    else:
        s = s.replace('fail(f"pinned UCP contract bundle not found (looked at {BUNDLE}); pass --bundle or set UCP_BUNDLE")',
                      "fail(not_found_message(ROOT, args.bundle))")
    path.write_text(s, encoding="utf-8")

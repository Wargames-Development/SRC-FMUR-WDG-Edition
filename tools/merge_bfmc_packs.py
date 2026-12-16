"""Consolidate the three unpacked add-ons into BFMC and sync Legendary names."""
import argparse
import json
from pathlib import Path
import re

from install_item_presentation import LANG, LEGENDARY, ROOT, canonical_names, fields


SOURCES = {
    "WDG IED": ROOT / "development_assets/demolition/ied_pack",
    "REAP-IR Thermal Scope": ROOT / "development_assets/reap_ir/content_pack",
    "M4A1 Lasers": ROOT / "development_assets/m4a1_lasers/content_pack",
}
SOUNDS = Path("assets/flansmod/sounds.json")


def update_names(path, names, translated=False):
    text = path.read_bytes().decode("utf-8")
    newline = "\r\n" if "\r\n" in text else "\n"
    for key, name in names.items():
        pattern = r"(?m)^" + re.escape(key) + r"=([^\r\n]*)"
        matches = re.findall(pattern, text)
        if len(matches) > 1:
            raise ValueError(f"Duplicate {key} in {path}")
        if translated:
            if not matches or not name.endswith(LEGENDARY):
                continue
            name = matches[0].removesuffix(LEGENDARY) + LEGENDARY
        if matches:
            text = re.sub(pattern, lambda _: key + "=" + name, text)
        else:
            text = text.rstrip("\r\n") + newline + key + "=" + name + newline
    return text.encode("utf-8")


def merge(root, check):
    root = root.resolve()
    pack = root / "BFMC Gun Pack"
    backup = root.parent / "bfmc-merge-backup"
    updates, archives, incoming = {}, [], {}
    names = canonical_names()
    bfmc, armor = {}, {}
    for key, name in names.items():
        if name.endswith(LEGENDARY):
            target = armor if key.startswith("item.tap") else bfmc
            target[key] = name

    for folder, source in SOURCES.items():
        active = root / folder
        if not source.is_dir():
            raise FileNotFoundError(source)
        files = {p.relative_to(source) for p in source.rglob("*") if p.is_file()}
        if active.exists():
            if active.resolve() != active or backup.resolve() != backup or (backup / folder).exists():
                raise ValueError(f"Unsafe or occupied backup path for {folder}")
            extra = {p.relative_to(active) for p in active.rglob("*") if p.is_file()} - files - {LANG}
            if extra:
                raise ValueError(f"Unexpected files in {folder}: {extra}")
            archives.append(active)
        for relative in sorted(files - {LANG, SOUNDS, Path("pack.mcmeta")}):
            destination = pack / relative
            # Prefer installed edits (including converted audio) over development originals.
            installed = active / relative
            if installed.is_file() and destination.exists() and installed.read_bytes() != destination.read_bytes():
                raise ValueError(f"Conflicting files at {destination} and {installed}")
            if not destination.exists():
                updates[destination] = (installed if installed.is_file() else source / relative).read_bytes()
            if relative.suffix == ".txt":
                short = fields((source / relative).read_text(encoding="utf-8"))["ShortName"]
                data = updates[destination] if destination in updates else destination.read_bytes()
                if fields(data.decode("utf-8")).get("ShortName") != short:
                    raise ValueError(f"Expected ShortName {short} for {destination}")
                incoming[short.encode("utf-8")] = destination
                key = f"item.{short}.name"
                bfmc[key] = names[key]

    for path in pack.glob("*/*.txt"):
        match = re.search(rb"(?m)^ShortName[ \t]+(\S+)", path.read_bytes())
        if match and match[1] in incoming and incoming[match[1]] != path:
            raise ValueError(f"Duplicate ShortName in {path} and {incoming[match[1]]}")

    sound_file = pack / SOUNDS
    text = sound_file.read_bytes().decode("utf-8")
    events = json.loads(text)
    laser = root / "M4A1 Lasers" / SOUNDS
    if not laser.exists():
        laser = SOURCES["M4A1 Lasers"] / SOUNDS
    added = []
    for key, event in json.loads(laser.read_bytes()).items():
        if key not in events:
            added.append(json.dumps(key) + ": " + json.dumps(event))
        elif events[key] != event:
            raise ValueError(f"Conflicting sound event: {key}")
    if added:
        # Preserve the existing manifest's formatting and event order.
        head, tail = text.rsplit("}", 1)
        updates[sound_file] = (head.rstrip() + ",\n" + ",\n".join(added) + "\n}" + tail).encode("utf-8")

    updates[pack / LANG] = update_names(pack / LANG, bfmc)
    for path in (pack / LANG).parent.glob("*.lang"):
        if path.name != LANG.name:
            updates[path] = update_names(path, bfmc, translated=True)
    tap = root / "TaP-Escalation" / LANG
    if tap.is_file():
        updates[tap] = update_names(tap, armor)

    changes = {p: data for p, data in updates.items() if not p.exists() or p.read_bytes() != data}
    if check and (archives or changes):
        raise ValueError("Merge required for " + ", ".join(str(p) for p in [*archives, *changes]))
    for path, data in changes.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
    for active in archives:
        backup.mkdir(exist_ok=True)
        active.rename(backup / active.name)
    print(f"BFMC: {len(changes)} files updated, {len(archives)} standalone packs archived.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack-root", type=Path, default=ROOT / "eclipse/Flan")
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    merge(args.pack_root, args.check)

"""Inspect the release APK; optionally verify lossless native stripping against a baseline."""
import argparse
import hashlib
import json
from pathlib import Path
import struct
import zipfile


def elf_sections(data):
    if data[:6] != b"\x7fELF\x02\x01":
        raise ValueError("Expected a little-endian 64-bit native library")
    header = struct.unpack_from("<16sHHIQQQIHHHHHH", data)
    rows = [struct.unpack_from("<IIQQQQIIQQ", data, header[6] + i * header[11])
            for i in range(header[12])]
    names_row = rows[header[13]]
    names = data[names_row[4]:names_row[4] + names_row[5]]
    return {names[row[0]:].split(b"\0", 1)[0].decode(): row for row in rows}


def runtime_sections(data):
    # SHF_ALLOC sections are used at runtime; SHT_NOBITS (.bss) has no file bytes.
    return {name: (row[1], row[2], row[3], row[5],
                   b"" if row[1] == 8 else data[row[4]:row[4] + row[5]])
            for name, row in elf_sections(data).items() if row[2] & 2}


def inspect(apk, baseline=None):
    report = {"apk_bytes": apk.stat().st_size,
              "apk_sha256": hashlib.sha256(apk.read_bytes()).hexdigest()}
    with zipfile.ZipFile(apk) as current:
        entries = current.infolist()
        assets = {i.filename: current.read(i) for i in entries if i.filename.startswith("assets/")}
        libraries = {i.filename: current.read(i) for i in entries if i.filename.endswith(".so")}
        assert libraries and all(n.startswith("lib/arm64-v8a/") for n in libraries), "Unexpected ABI"
        for name, data in libraries.items():
            assert not any(row[1] == 2 for row in elf_sections(data).values()), f"Unstripped symbols: {name}"
        for i in entries:
            if i.filename.endswith((".so", ".tflite.jpg", ".dex")):
                assert i.compress_type == zipfile.ZIP_STORED, f"Cannot map directly: {i.filename}"
            if i.filename.endswith(".dex"):
                data = current.read(i)
                for recorder in (b"CallAudioHelper", b"CallRecorderService", b"RecorderBridge", b"CallAudioClient"):
                    assert recorder not in data, f"Recorder class in messaging APK: {recorder}"
        report["groups"] = {}
        for i in entries:
            group = i.filename.split("/")[0]
            row = report["groups"].setdefault(group, {"entries": 0, "apk_bytes": 0})
            row["entries"] += 1
            row["apk_bytes"] += i.compress_size
        report["native_libraries"] = {name: len(data) for name, data in libraries.items()}
        report["asset_sha256"] = {name: hashlib.sha256(data).hexdigest() for name, data in assets.items()}
        if baseline:
            with zipfile.ZipFile(baseline) as old:
                old_assets = {i.filename: old.read(i) for i in old.infolist() if i.filename.startswith("assets/")}
                old_libraries = {i.filename for i in old.infolist() if i.filename.endswith(".so")}
                # DEX startup profiles are regenerated for the newly shrunk code.
                content = lambda rows: {n: b for n, b in rows.items() if not n.startswith("assets/dexopt/")}
                assert content(assets) == content(old_assets), "Bundled model assets changed"
                assert set(libraries) == old_libraries, "Native library set changed"
                for name, data in libraries.items():
                    assert runtime_sections(data) == runtime_sections(old.read(name)), f"Runtime sections changed: {name}"
            report["baseline_bytes"] = baseline.stat().st_size
            report["savings_bytes"] = report["baseline_bytes"] - report["apk_bytes"]
            report["savings_percent"] = round(100 * report["savings_bytes"] / report["baseline_bytes"], 2)
            report["identical_model_assets_and_native_runtime_sections"] = True
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--baseline", type=Path)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    result = json.dumps(inspect(args.apk, args.baseline), indent=2) + "\n"
    if args.report:
        args.report.write_text(result, encoding="utf-8")
    print(result, end="")

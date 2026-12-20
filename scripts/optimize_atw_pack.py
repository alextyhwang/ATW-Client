"""Build a verified ATW 1.8.9 resource pack from its private source folder.

The normal bundle step needs only Python. For a one-time texture optimization,
install Pillow and pyoxipng, then run with --optimize-png and a new output ZIP.
The verified ZIP can also be unpacked over a fresh folder of the original name.
"""

import argparse
import io
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZIP_DEFLATED, ZipFile


def read_pack(source: Path) -> dict[str, bytes]:
    files = {}
    for path in sorted(source.rglob("*")):
        if path.is_symlink() or (hasattr(path, "is_junction") and path.is_junction()):
            raise ValueError(f"Linked pack path: {path}")
        if path.is_file():
            files[path.relative_to(source).as_posix()] = path.read_bytes()
    if json.loads(files["pack.mcmeta"])["pack"]["pack_format"] != 1:
        raise ValueError("Expected Minecraft 1.8.9 pack format 1")
    if not any(name.startswith("assets/minecraft/") for name in files):
        raise ValueError("Missing assets/minecraft at pack root")

    # Some private seeds have a complete backup of the same pack next to
    # pack.mcmeta. Keep it if even one resource differs or is missing.
    backup = source.name + ".zip"
    if backup in files:
        with ZipFile(io.BytesIO(files[backup])) as archive:
            entries = [entry for entry in archive.infolist() if not entry.is_dir()]
            names = {entry.filename for entry in entries}
            if (len(entries) == len(names) and names == files.keys() - {backup}
                    and all(archive.read(entry) == files[entry.filename] for entry in entries)):
                print(f"Omitting verified duplicate pack archive ({len(files[backup]):,} bytes)")
                del files[backup]
    return files


def png_metadata(data: bytes) -> bytes:
    """Compare every byte outside the compressed image data, including the palette."""
    metadata = bytearray(data[:8])
    offset = 8
    while offset + 12 <= len(data):
        end = offset + 12 + int.from_bytes(data[offset:offset + 4], "big")
        kind = data[offset + 4:offset + 8]
        if kind != b"IDAT":
            metadata.extend(data[offset:end])
        offset = end
        if kind == b"IEND":
            metadata.extend(data[end:])
            return bytes(metadata)
    raise ValueError("PNG has no IEND")


def optimize_png(data: bytes) -> bytes:
    import oxipng
    from PIL import Image

    candidate = oxipng.optimize_from_memory(
        data, level=3, optimize_alpha=False, bit_depth_reduction=False,
        color_type_reduction=False, palette_reduction=False, grayscale_reduction=False,
        strip=oxipng.StripChunks.none(),
    )
    if len(candidate) >= len(data) or png_metadata(candidate) != png_metadata(data):
        return data
    with Image.open(io.BytesIO(data)) as before, Image.open(io.BytesIO(candidate)) as after:
        if before.n_frames != 1 or after.n_frames != 1:
            return data
        if before.convert("RGBA").tobytes() != after.convert("RGBA").tobytes():
            raise ValueError("Texture pixels changed during compression")
    return candidate


def build_pack(source: Path, output: Path, optimize: bool) -> None:
    if output.exists() or source.resolve() in output.resolve().parents:
        raise ValueError("Use a new output file outside the source folder")
    files = read_pack(source)
    original_size = sum(map(len, files.values()))
    if optimize:
        cache = {}
        for name, data in files.items():
            if name.lower().endswith(".png"):
                if data not in cache:
                    cache[data] = optimize_png(data)
                files[name] = cache[data]

    output.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=output.parent) as scratch:
        candidate = Path(scratch) / "pack.zip"
        with ZipFile(candidate, "w", ZIP_DEFLATED, compresslevel=9) as archive:
            for name, data in files.items():
                archive.writestr(name, data)
        with ZipFile(candidate) as archive:
            if archive.namelist() != list(files) or any(
                archive.read(name) != data for name, data in files.items()
            ):
                raise ValueError("Pack contents changed during archiving")
        candidate.rename(output)
    saved = original_size - sum(map(len, files.values()))
    print(f"Verified {len(files):,} files, saved {saved:,} PNG bytes, ZIP {output.stat().st_size:,} bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--optimize-png", action="store_true")
    args = parser.parse_args()
    build_pack(args.source, args.output, args.optimize_png)

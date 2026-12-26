import json
import struct
import sys
import zipfile
from pathlib import Path

SIG_BLOCK_MAGIC = b"APK Sig Block 42"
ALIGN_EXTRA_ID = 0xD935
V1_SIG_SUFFIXES = (".SF", ".RSA", ".DSA", ".EC")

BUNDLE_SIG_BLOCK = "apk_sig_block.bin"
BUNDLE_METADATA = "metadata.json"
BUNDLE_META_PREFIX = "meta_inf/"


def find_eocd(data: bytes) -> int:
    min_off = max(0, len(data) - 65557)
    pos = len(data) - 22
    while pos >= min_off:
        pos = data.rfind(b"PK\x05\x06", min_off, pos + 4)
        if pos < 0:
            break
        cmt_len = struct.unpack_from("<H", data, pos + 20)[0]
        if pos + 22 + cmt_len == len(data):
            return pos
        pos -= 1
    raise ValueError("Valid ZIP EOCD record not found")


def extract_apk_sig_block(apk_path: Path) -> bytes:
    data = apk_path.read_bytes()
    eocd = find_eocd(data)
    cd_off = struct.unpack_from("<I", data, eocd + 16)[0]
    if cd_off < 32 or data[cd_off - 16 : cd_off] != SIG_BLOCK_MAGIC:
        raise ValueError(f"APK Signing Block magic not found before cd_off={cd_off}")
    blk_size_tail = struct.unpack_from("<Q", data, cd_off - 24)[0]
    sig_start = cd_off - 8 - blk_size_tail
    if sig_start < 0:
        raise ValueError(f"Invalid APK Signing Block size: {blk_size_tail}")
    blk_size_head = struct.unpack_from("<Q", data, sig_start)[0]
    if blk_size_head != blk_size_tail:
        raise ValueError(f"Mismatched APK Signing Block sizes: {blk_size_head} != {blk_size_tail}")
    return data[sig_start:cd_off]


def safe_datetime(dt: tuple[int, ...] | list[int]) -> tuple[int, int, int, int, int, int]:
    y, m, d, hh, mm, ss = dt[:6]
    if y < 1980 or m < 1 or m > 12 or d < 1 or d > 31:
        return (1981, 1, 1, 1, 1, 2)
    return (y, m, d, hh, mm, ss)


def is_orig_sig_meta_entry(name: str) -> bool:
    upper = name.upper()
    if upper in ("META-INF/MANIFEST.MF", "META-INF/SIG-VSIGNER.TXT"):
        return True
    return upper.startswith("META-INF/") and "/" not in upper[9:] and upper.endswith(V1_SIG_SUFFIXES)


def make_align_extra(header_offset: int, fname_len: int, align: int) -> bytes:
    base = header_offset + 30 + fname_len
    if base % align == 0:
        return b""
    pad = (align - ((base + 6) % align)) % align
    return struct.pack("<HHH", ALIGN_EXTRA_ID, 2 + pad, align) + (b"\x00" * pad)


def cmd_extract(orig_apk: Path, out_bundle: Path) -> None:
    if not orig_apk.is_file():
        raise FileNotFoundError(f"Original APK not found: {orig_apk}")

    sig_block = extract_apk_sig_block(orig_apk)
    if not sig_block:
        raise ValueError("Extracted APK Signing Block is empty")

    orig_sig_entries: list[tuple[dict, bytes]] = []
    with zipfile.ZipFile(orig_apk, "r") as z_orig:
        for info in z_orig.infolist():
            if is_orig_sig_meta_entry(info.filename):
                payload = z_orig.read(info.filename)
                orig_sig_entries.append(
                    (
                        {
                            "filename": info.filename,
                            "date_time": list(info.date_time),
                            "external_attr": info.external_attr,
                            "create_system": info.create_system,
                            "file_size": len(payload),
                        },
                        payload,
                    )
                )

    if not orig_sig_entries:
        raise ValueError(f"No META-INF signature entries found in {orig_apk}")

    out_bundle.parent.mkdir(parents=True, exist_ok=True)
    tmp_bundle = out_bundle.with_suffix(".zip.tmp")

    metadata = {
        "format": 1,
        "source": orig_apk.name,
        "sig_block_size": len(sig_block),
        "entries": [meta for meta, _ in orig_sig_entries],
    }

    with zipfile.ZipFile(tmp_bundle, "w", compression=zipfile.ZIP_DEFLATED) as z_bundle:
        z_bundle.writestr(
            zipfile.ZipInfo(BUNDLE_SIG_BLOCK, (2026, 1, 1, 0, 0, 0)),
            sig_block,
            compress_type=zipfile.ZIP_DEFLATED,
        )
        z_bundle.writestr(
            zipfile.ZipInfo(BUNDLE_METADATA, (2026, 1, 1, 0, 0, 0)),
            json.dumps(metadata, indent=2).encode("utf-8"),
            compress_type=zipfile.ZIP_DEFLATED,
        )
        for meta, payload in orig_sig_entries:
            z_bundle.writestr(
                zipfile.ZipInfo(BUNDLE_META_PREFIX + meta["filename"], (2026, 1, 1, 0, 0, 0)),
                payload,
                compress_type=zipfile.ZIP_DEFLATED,
            )

    tmp_bundle.replace(out_bundle)
    print(
        f"[OK] Extracted signature bundle: {out_bundle} | "
        f"bundle_size={out_bundle.stat().st_size} bytes | "
        f"sig_entries={len(orig_sig_entries)} | sig_block={len(sig_block)} bytes"
    )


def load_signature_source(sig_src: Path) -> tuple[bytes, list[tuple[dict, bytes]]]:
    with zipfile.ZipFile(sig_src, "r") as z_sig:
        names = set(z_sig.namelist())
        if BUNDLE_SIG_BLOCK in names and BUNDLE_METADATA in names:
            sig_block = z_sig.read(BUNDLE_SIG_BLOCK)
            meta = json.loads(z_sig.read(BUNDLE_METADATA).decode("utf-8"))
            if len(sig_block) != meta["sig_block_size"] or len(sig_block) < 32:
                raise ValueError("Corrupted APK Signing Block in signature bundle")
            if sig_block[-16:] != SIG_BLOCK_MAGIC:
                raise ValueError("Invalid APK Signing Block magic in signature bundle")
            blk_size_tail = struct.unpack_from("<Q", sig_block, len(sig_block) - 24)[0]
            blk_size_head = struct.unpack_from("<Q", sig_block, 0)[0]
            if blk_size_head != blk_size_tail or blk_size_tail != len(sig_block) - 8:
                raise ValueError("Mismatched APK Signing Block internal sizes in signature bundle")

            entries: list[tuple[dict, bytes]] = []
            for entry_meta in meta["entries"]:
                payload = z_sig.read(BUNDLE_META_PREFIX + entry_meta["filename"])
                if "file_size" in entry_meta and len(payload) != entry_meta["file_size"]:
                    raise ValueError(f"Size mismatch for signature entry {entry_meta['filename']}")
                entries.append((entry_meta, payload))
            if not entries:
                raise ValueError("Signature bundle contains no META-INF signature entries")
            return sig_block, entries

        sig_block = extract_apk_sig_block(sig_src)
        entries = []
        for info in z_sig.infolist():
            if is_orig_sig_meta_entry(info.filename):
                payload = z_sig.read(info.filename)
                entries.append(
                    (
                        {
                            "filename": info.filename,
                            "date_time": list(info.date_time),
                            "external_attr": info.external_attr,
                            "create_system": info.create_system,
                            "file_size": len(payload),
                        },
                        payload,
                    )
                )
        if not entries:
            raise ValueError(f"No META-INF signature entries found in {sig_src}")
        return sig_block, entries


def cmd_repack(sig_src: Path, built_apk: Path, out_apk: Path) -> None:
    sig_block, orig_sig_entries = load_signature_source(sig_src)
    out_apk.parent.mkdir(parents=True, exist_ok=True)
    tmp_apk = out_apk.with_suffix(".apk.tmp")

    sig_names = {meta["filename"] for meta, _ in orig_sig_entries}

    with zipfile.ZipFile(built_apk, "r") as z_built, zipfile.ZipFile(tmp_apk, "w", allowZip64=False) as z_out:
        for meta, payload in orig_sig_entries:
            zi = zipfile.ZipInfo(meta["filename"], safe_datetime(meta["date_time"]))
            zi.external_attr = meta["external_attr"]
            zi.create_system = meta["create_system"]
            z_out.writestr(zi, payload, compress_type=zipfile.ZIP_DEFLATED)

        for info in z_built.infolist():
            if info.filename in sig_names or is_orig_sig_meta_entry(info.filename):
                continue
            payload = z_built.read(info.filename)
            zi = zipfile.ZipInfo(info.filename, safe_datetime(info.date_time))
            zi.external_attr = info.external_attr
            zi.create_system = info.create_system
            if info.compress_type == zipfile.ZIP_STORED:
                align = 4096 if info.filename.endswith(".so") else 4
                fname_len = len(info.filename.encode("utf-8"))
                zi.extra = make_align_extra(z_out.fp.tell(), fname_len, align)
                z_out.writestr(zi, payload, compress_type=zipfile.ZIP_STORED)
            else:
                z_out.writestr(zi, payload, compress_type=zipfile.ZIP_DEFLATED)

    buf = tmp_apk.read_bytes()
    eocd = find_eocd(buf)
    cd_off = struct.unpack_from("<I", buf, eocd + 16)[0]
    new_cd_off = cd_off + len(sig_block)
    if new_cd_off >= 0xFFFFFFFF:
        raise ValueError("Central Directory offset overflows 32-bit ZIP EOCD")

    patched_eocd = bytearray(buf[eocd:])
    struct.pack_into("<I", patched_eocd, 16, new_cd_off)

    out_apk.write_bytes(buf[:cd_off] + sig_block + buf[cd_off:eocd] + bytes(patched_eocd))
    tmp_apk.unlink()

    print(
        f"[OK] Repacked: {out_apk} | size={out_apk.stat().st_size} bytes | "
        f"sig_entries={len(orig_sig_entries)} | sig_block={len(sig_block)} bytes"
    )


def cmd_verify(sig_src: Path, repacked_apk: Path) -> None:
    if not repacked_apk.is_file():
        raise FileNotFoundError(f"Repacked APK not found: {repacked_apk}")

    expected_sig_block, expected_entries = load_signature_source(sig_src)
    actual_sig_block = extract_apk_sig_block(repacked_apk)
    if len(actual_sig_block) != 8192:
        raise ValueError(f"Expected 8192-byte APK Signing Block, got {len(actual_sig_block)} bytes")
    if actual_sig_block != expected_sig_block:
        raise ValueError("APK Signing Block mismatch against signature source")

    with zipfile.ZipFile(repacked_apk, "r") as z_out:
        out_names = set(z_out.namelist())
        for meta, expected_payload in expected_entries:
            name = meta["filename"]
            if name not in out_names:
                raise ValueError(f"Missing signature entry in APK: {name}")
            actual_payload = z_out.read(name)
            if actual_payload != expected_payload:
                raise ValueError(f"Signature entry byte mismatch: {name}")

    print(
        f"[OK] Verified: {repacked_apk} | size={repacked_apk.stat().st_size} bytes | "
        f"sig_entries={len(expected_entries)} | sig_block={len(actual_sig_block)} bytes"
    )


def main(argv: list[str]) -> int:
    if len(argv) < 2:
        print("Usage: repack_sig.py <extract|repack|verify> ...", file=sys.stderr)
        return 1

    mode = argv[1]
    if mode == "extract" and len(argv) == 4:
        cmd_extract(Path(argv[2]), Path(argv[3]))
        return 0
    if mode == "repack" and len(argv) == 5:
        cmd_repack(Path(argv[2]), Path(argv[3]), Path(argv[4]))
        return 0
    if mode == "verify" and len(argv) == 4:
        cmd_verify(Path(argv[2]), Path(argv[3]))
        return 0

    print(f"Invalid arguments for mode '{mode}'", file=sys.stderr)
    return 1


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))

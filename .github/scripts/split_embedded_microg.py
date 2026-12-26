#!/usr/bin/env python3
"""Split the embedded MicroG APK into DEX and resource-only patch payloads."""

import argparse
import struct
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile


def resource_packages(table: bytes) -> list[tuple[int, str]]:
    if len(table) < 12:
        raise SystemExit("MicroG resources.arsc is truncated")

    chunk_type, header_size, chunk_size = struct.unpack_from("<HHI", table, 0)
    if chunk_type != 0x0002 or chunk_size > len(table):
        raise SystemExit("MicroG resources.arsc has an invalid table header")

    packages = []
    offset = header_size
    while offset + 8 <= chunk_size:
        child_type, child_header_size, child_size = struct.unpack_from("<HHI", table, offset)
        if child_size < child_header_size or offset + child_size > chunk_size:
            raise SystemExit("MicroG resources.arsc contains an invalid chunk")
        if child_type == 0x0200:
            if child_header_size < 268:
                raise SystemExit("MicroG resources.arsc contains an invalid package header")
            package_id = struct.unpack_from("<I", table, offset + 8)[0]
            package_name = table[offset + 12:offset + 268].decode("utf-16le").split("\0", 1)[0]
            packages.append((package_id, package_name))
        offset += child_size

    return packages


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=Path)
    parser.add_argument("output_directory", type=Path)
    args = parser.parse_args()

    args.output_directory.mkdir(parents=True, exist_ok=True)
    dex_output = args.output_directory / "microg-runtime-dex.zip"
    resources_output = args.output_directory / "microg-resources.zip"

    with ZipFile(args.apk) as source:
        names = source.namelist()
        dex_names = sorted(
            name for name in names
            if name == "classes.dex" or (
                name.startswith("classes") and name.endswith(".dex")
                and name[7:-4].isdigit()
            )
        )
        resource_names = sorted(
            name for name in names
            if name == "resources.arsc" or name.startswith(("res/", "assets/", "lib/"))
        )
        if "classes.dex" not in dex_names or "resources.arsc" not in resource_names:
            raise SystemExit("Input APK must contain classes.dex and resources.arsc")
        if not any(name.startswith("lib/") and name.endswith("/libpot.so") for name in resource_names):
            raise SystemExit("Input APK is missing the Potoken native library (libpot.so)")

        packages = resource_packages(source.read("resources.arsc"))
        supported_package_names = {
            "$GMS_CORE_VENDOR_GROUP_ID.android.gms",
            "app.music.android.gms",
        }
        if not any(
            package_id == 0x80 and package_name in supported_package_names
            for package_id, package_name in packages
        ):
            raise SystemExit(
                "MicroG resources must use the separate app.music.android.gms (or vendor-placeholder) resource package "
                "at package id 0x80 so YouTube's 0x7f resource IDs remain intact"
            )

        for destination, selected in (
            (dex_output, dex_names),
            (resources_output, resource_names),
        ):
            with ZipFile(destination, "w", ZIP_DEFLATED, compresslevel=9) as output:
                for name in selected:
                    output.writestr(name, source.read(name))

    print(f"Wrote {dex_output} and {resources_output}")


if __name__ == "__main__":
    main()

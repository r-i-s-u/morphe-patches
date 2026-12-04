#!/usr/bin/env python3
"""Split the embedded MicroG APK into DEX and resource-only patch payloads."""

import argparse
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile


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
            if name == "resources.arsc" or name.startswith(("res/", "assets/"))
        )
        if "classes.dex" not in dex_names or "resources.arsc" not in resource_names:
            raise SystemExit("Input APK must contain classes.dex and resources.arsc")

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

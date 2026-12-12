#!/usr/bin/env python3
"""Create RentenInfo ODS files and combined ODS-plus-statements PDFs."""

from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from pypdf import PdfReader, PdfWriter


SCRIPT_DIR = Path(__file__).resolve().parent
CREATE_RENTENINFO = SCRIPT_DIR / "create_renteninfos.py"
EXTRACT_STATEMENTS = SCRIPT_DIR / "extract_renteninfo_statements.py"
DEFAULT_STATEMENTS = Path("/home/jngross/Dokumente/doc/tanja/bank/auszuege")
DEFAULT_OUTPUT = Path("Rententinfo")
FORBIDDEN_BALANCE_TEXT = (
    "alter kontostand",
    "neuer kontostand",
    "übertrag von blatt",
    "übertrag auf blatt",
)


class RententinfoError(RuntimeError):
    pass


def parse_years(values: list[str]) -> list[int]:
    years: set[int] = set()
    for value in values:
        for part in value.split(","):
            part = part.strip()
            if not part:
                continue
            if re.fullmatch(r"\d{4}-\d{4}", part):
                start, end = (int(item) for item in part.split("-"))
                if start > end:
                    raise ValueError(f"Ungültiger Jahresbereich: {part}")
                years.update(range(start, end + 1))
            elif re.fullmatch(r"\d{4}", part):
                years.add(int(part))
            else:
                raise ValueError(f"Ungültiges Jahr: {part}")
    if not years:
        raise ValueError("Mindestens ein Jahr angeben")
    return sorted(years)


def run_checked(
    command: list[str],
    *,
    env: dict[str, str] | None = None,
) -> None:
    try:
        result = subprocess.run(
            command,
            check=True,
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
    except FileNotFoundError as exc:
        raise RententinfoError(
            f"Benötigtes Programm fehlt: {command[0]}"
        ) from exc
    except subprocess.CalledProcessError as exc:
        details = (exc.stdout or "") + (exc.stderr or "")
        raise RententinfoError(
            f"Schritt fehlgeschlagen: {' '.join(command)}\n{details.strip()}"
        ) from exc
    if result.stdout.strip():
        print(result.stdout.strip())


def pdf_text(path: Path, *, first_page: int | None = None, last_page: int | None = None) -> str:
    command = ["pdftotext", "-layout"]
    if first_page is not None:
        command.extend(["-f", str(first_page)])
    if last_page is not None:
        command.extend(["-l", str(last_page)])
    command.extend([str(path), "-"])
    try:
        result = subprocess.run(
            command,
            check=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
    except (FileNotFoundError, subprocess.CalledProcessError) as exc:
        raise RententinfoError(f"PDF-Text nicht lesbar: {path}") from exc
    return result.stdout


def convert_ods_to_pdf(ods_path: Path, output_dir: Path, temp_root: Path) -> Path:
    profile = temp_root / "libreoffice-profile"
    runtime = temp_root / "libreoffice-runtime"
    profile.mkdir(parents=True, exist_ok=True)
    runtime.mkdir(parents=True, exist_ok=True)
    profile.mkdir(exist_ok=True)
    env = os.environ.copy()
    env["XDG_RUNTIME_DIR"] = str(runtime)
    env["SAL_USE_VCLPLUGIN"] = "svp"
    output_dir.mkdir(parents=True, exist_ok=True)
    run_checked(
        [
            "libreoffice",
            "--headless",
            "--norestore",
            "--nodefault",
            "--nofirststartwizard",
            f"-env:UserInstallation={profile.as_uri()}",
            "--convert-to",
            "pdf",
            "--outdir",
            str(output_dir),
            str(ods_path),
        ],
        env=env,
    )
    pdf_path = output_dir / f"{ods_path.stem}.pdf"
    if not pdf_path.is_file():
        raise RententinfoError(f"ODS-PDF wurde nicht erzeugt: {pdf_path}")
    return pdf_path


def merge_pdfs(
    year: int,
    ods_pdf: Path,
    statements_pdf: Path,
    output_path: Path,
) -> tuple[int, int]:
    ods_reader = PdfReader(str(ods_pdf))
    statements_reader = PdfReader(str(statements_pdf))
    ods_count = len(ods_reader.pages)
    statement_count = len(statements_reader.pages)
    if not ods_count or not statement_count:
        raise RententinfoError(
            f"Leeres Teil-PDF für {year}: ODS {ods_count}, Auszüge {statement_count}"
        )

    writer = PdfWriter()
    for page in ods_reader.pages:
        writer.add_page(page)
    for page in statements_reader.pages:
        writer.add_page(page)
    writer.add_outline_item(f"RentenInfo {year}", 0)
    writer.add_outline_item("Kontoauszugsbelege", ods_count)
    writer.add_metadata(
        {
            "/Title": f"Rententinfo TanjaGross {year}",
            "/Subject": "Rentenübersicht und markierte Kontoauszugsbelege",
            "/Author": "TanjaGross",
            "/Creator": "rententinfo",
        }
    )
    output_path.parent.mkdir(parents=True, exist_ok=True)
    with output_path.open("wb") as handle:
        writer.write(handle)
    return ods_count, statement_count


def verify_combined_pdf(
    year: int,
    path: Path,
    ods_pages: int,
    statement_pages: int,
) -> None:
    reader = PdfReader(str(path))
    expected_pages = ods_pages + statement_pages
    if len(reader.pages) != expected_pages:
        raise RententinfoError(
            f"{path.name}: {len(reader.pages)} statt {expected_pages} Seiten"
        )
    first_page_text = pdf_text(path, first_page=1, last_page=1).casefold()
    if f"zusammenfassung der rentenbeiträge {year}" not in first_page_text:
        raise RententinfoError(
            f"{path.name}: Zusammenfassung fehlt auf der ersten Seite"
        )
    all_text = pdf_text(path).casefold()
    remaining = [
        marker for marker in FORBIDDEN_BALANCE_TEXT if marker in all_text
    ]
    if remaining:
        raise RententinfoError(
            f"{path.name}: Kontensaldo nicht entfernt: {', '.join(remaining)}"
        )
    run_checked(["pdfinfo", str(path)])


def main() -> int:
    parser = argparse.ArgumentParser(
        description=(
            "Erstellt RentenInfo-ODS-Dateien und kombinierte PDFs mit "
            "vorangestellter ODS-Ausgabe und anschließenden Kontoauszügen."
        )
    )
    parser.add_argument("--years", nargs="+", required=True)
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=DEFAULT_OUTPUT,
    )
    parser.add_argument(
        "--statements-dir",
        type=Path,
        default=DEFAULT_STATEMENTS,
    )
    parser.add_argument("--overwrite", action="store_true")
    args = parser.parse_args()

    years = parse_years(args.years)
    output_dir = args.output_dir.resolve()
    statements_dir = args.statements_dir.resolve()
    destinations = {
        year: {
            "ods": output_dir / f"RentenInfo_TanjaGross_{year}.ods",
            "pdf": output_dir / f"RentenInfo_TanjaGross_{year}.pdf",
        }
        for year in years
    }
    conflicts = [
        path
        for artifacts in destinations.values()
        for path in artifacts.values()
        if path.exists()
    ]
    if conflicts and not args.overwrite:
        raise RententinfoError(
            "Ergebnisdateien existieren bereits; mit --overwrite ersetzen: "
            + ", ".join(str(path) for path in conflicts)
        )
    if not CREATE_RENTENINFO.is_file() or not EXTRACT_STATEMENTS.is_file():
        raise RententinfoError("Eingebettete Generatorskripte fehlen")
    if not statements_dir.is_dir():
        raise RententinfoError(f"Kontoauszug-Ordner fehlt: {statements_dir}")

    with tempfile.TemporaryDirectory(prefix="rententinfo-") as temp:
        temp_root = Path(temp)
        staged_ods = temp_root / "ods"
        rendered_ods = temp_root / "ods-pdf"
        staged_statements = temp_root / "statements"
        staged_output = temp_root / "output"
        staged_ods.mkdir()
        rendered_ods.mkdir()
        staged_statements.mkdir()
        staged_output.mkdir()

        run_checked(
            [
                sys.executable,
                str(CREATE_RENTENINFO),
                "--years",
                *map(str, years),
                "--output-dir",
                str(staged_ods),
            ]
        )

        reports = {}
        for year in years:
            ods_path = staged_ods / f"RentenInfo_TanjaGross_{year}.ods"
            if not ods_path.is_file():
                raise RententinfoError(f"ODS fehlt nach Generatorlauf: {ods_path}")
            ods_pdf = convert_ods_to_pdf(ods_path, rendered_ods, temp_root)
            statement_dir = staged_statements / str(year)
            run_checked(
                [
                    sys.executable,
                    str(EXTRACT_STATEMENTS),
                    "--years",
                    str(year),
                    "--renteninfo-dir",
                    str(staged_ods),
                    "--statements-dir",
                    str(statements_dir),
                    "--output-dir",
                    str(statement_dir),
                    "--overwrite",
                ]
            )
            statements_pdf = (
                statement_dir
                / f"RentenInfo_TanjaGross_{year}_Kontoauszuege.pdf"
            )
            if not statements_pdf.is_file():
                raise RententinfoError(
                    f"Auszugs-PDF fehlt nach Generatorlauf: {statements_pdf}"
                )
            combined_pdf = staged_output / f"RentenInfo_TanjaGross_{year}.pdf"
            ods_pages, statement_pages = merge_pdfs(
                year,
                ods_pdf,
                statements_pdf,
                combined_pdf,
            )
            verify_combined_pdf(
                year,
                combined_pdf,
                ods_pages,
                statement_pages,
            )
            shutil.copy2(ods_path, staged_output / ods_path.name)
            reports[year] = {
                "ods_pages": ods_pages,
                "statement_pages": statement_pages,
                "total_pages": ods_pages + statement_pages,
            }

        output_dir.mkdir(parents=True, exist_ok=True)
        for year, artifacts in destinations.items():
            for kind, destination in artifacts.items():
                staged = staged_output / destination.name
                temporary = destination.with_name(destination.name + ".tmp")
                shutil.copy2(staged, temporary)
                os.replace(temporary, destination)
                if kind == "pdf":
                    run_checked(["pdfinfo", str(destination)])

    for year, report in sorted(reports.items()):
        print(
            f"{year}: ODS {report['ods_pages']} PDF-Seiten + "
            f"{report['statement_pages']} Auszugsseiten = "
            f"{report['total_pages']} Gesamtseiten"
        )
        print(f"  {destinations[year]['ods']}")
        print(f"  {destinations[year]['pdf']}")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (RententinfoError, ValueError) as exc:
        print(f"FEHLER: {exc}", file=sys.stderr)
        raise SystemExit(1)

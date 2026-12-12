#!/usr/bin/env python3
"""Create one marked bank-statement evidence PDF per RentenInfo year."""

from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from dataclasses import dataclass
from datetime import date
from io import BytesIO
from pathlib import Path
from statistics import median
from typing import Iterable
from xml.etree import ElementTree as ET

try:
    from pypdf import PdfReader, PdfWriter
    from pypdf.generic import ArrayObject, ContentStream, TextStringObject
    from reportlab.lib.colors import Color
    from reportlab.pdfgen import canvas
except ImportError as exc:
    raise SystemExit(
        "Fehlende Python-Abhängigkeit. Benötigt werden pypdf und reportlab."
    ) from exc


DEFAULT_STATEMENTS = Path("/home/jngross/Dokumente/doc/tanja/bank/auszuege")
DEFAULT_RENTENINFO = Path("RentenInfos_TanjaGross")
DEFAULT_OUTPUT = Path("RentenInfo_TanjaGross_Kontoauszuege")


@dataclass(frozen=True)
class Product:
    name: str
    contract: str
    search: str


PRODUCTS = (
    Product("Generali-Rürup", "6.3903238.64", "6.3903238.64"),
    Product("Generali-RentePur", "4.1803793.41", "4.1803793.41"),
    Product("Riester", "LV-0001-0512-3252", "0512-3252"),
    Product("Ergo", "LV482093877", "482093877"),
)


@dataclass(frozen=True)
class Booking:
    booking_date: date
    product: Product
    account: str
    purpose: str
    amount: float

    @property
    def account_tail(self) -> str:
        match = re.search(r"(\d{4})\s*$", self.account)
        if not match:
            raise EvidenceError(
                f"Konto-Endziffern fehlen bei {self.product.name}: {self.account!r}"
            )
        return match.group(1)

    @property
    def amount_text(self) -> str:
        return f"{self.amount:.2f}".replace(".", ",")

    @property
    def date_text(self) -> str:
        return self.booking_date.strftime("%d.%m.")


@dataclass
class StatementPage:
    path: Path
    page_number: int
    text: str
    compact: str
    owner_iban: str


@dataclass
class PageEvidence:
    page: StatementPage
    bookings: list[Booking]
    creditor_ibans: list[str]


@dataclass(frozen=True)
class LineBox:
    text: str
    x1: float
    y1: float
    x2: float
    y2: float


@dataclass(frozen=True)
class HighlightRect:
    x: float
    y: float
    width: float
    height: float


class EvidenceError(RuntimeError):
    pass


def compact(value: str) -> str:
    return re.sub(r"\s+", "", value.upper())


def normalize_iban(value: str) -> str:
    return re.sub(r"[^A-Z0-9]", "", value.upper())


def parse_years(values: list[str] | None) -> list[int] | None:
    if not values:
        return None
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
    return sorted(years)


def run_checked(command: list[str]) -> str:
    try:
        result = subprocess.run(
            command,
            check=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
    except FileNotFoundError as exc:
        raise EvidenceError(f"Benötigtes Programm fehlt: {command[0]}") from exc
    except subprocess.CalledProcessError as exc:
        raise EvidenceError(
            f"Befehl fehlgeschlagen: {' '.join(command)}\n{exc.stderr.strip()}"
        ) from exc
    return result.stdout


ODS_NS = {
    "office": "urn:oasis:names:tc:opendocument:xmlns:office:1.0",
    "table": "urn:oasis:names:tc:opendocument:xmlns:table:1.0",
    "text": "urn:oasis:names:tc:opendocument:xmlns:text:1.0",
}


def qn(prefix: str, name: str) -> str:
    return f"{{{ODS_NS[prefix]}}}{name}"


@dataclass(frozen=True)
class OdsCell:
    text: str
    value_type: str
    value: str
    date_value: str


def paragraph_text(paragraph: ET.Element) -> str:
    parts: list[str] = []
    if paragraph.text:
        parts.append(paragraph.text)
    for child in paragraph:
        if child.tag == qn("text", "s"):
            count = int(child.attrib.get(qn("text", "c"), "1"))
            parts.append(" " * count)
        elif child.tag == qn("text", "tab"):
            parts.append("\t")
        elif child.tag == qn("text", "line-break"):
            parts.append("\n")
        else:
            parts.append("".join(child.itertext()))
        if child.tail:
            parts.append(child.tail)
    return re.sub(r"[ \t]+", " ", "".join(parts)).strip()


def ods_cell(cell: ET.Element) -> OdsCell:
    paragraphs = [
        paragraph_text(item)
        for item in cell.findall(f".//{qn('text', 'p')}")
    ]
    value_type = cell.attrib.get(qn("office", "value-type"), "")
    if value_type == "date":
        value = cell.attrib.get(qn("office", "date-value"), "")
    else:
        value = cell.attrib.get(qn("office", "value"), "")
    return OdsCell(
        text="\n".join(item for item in paragraphs if item),
        value_type=value_type,
        value=value,
        date_value=(
            cell.attrib.get(qn("office", "date-value"), "")
            if value_type == "date"
            else ""
        ),
    )


def ods_rows(table: ET.Element) -> Iterable[list[OdsCell]]:
    for row in table.findall(qn("table", "table-row")):
        row_repeat = min(
            int(row.attrib.get(qn("table", "number-rows-repeated"), "1")),
            100,
        )
        cells: list[OdsCell] = []
        for child in row:
            if child.tag not in (
                qn("table", "table-cell"),
                qn("table", "covered-table-cell"),
            ):
                continue
            repeat = min(
                int(
                    child.attrib.get(
                        qn("table", "number-columns-repeated"),
                        "1",
                    )
                ),
                100,
            )
            value = ods_cell(child)
            cells.extend([value] * repeat)
        for _ in range(row_repeat):
            yield cells


def parse_renteninfo(path: Path, year: int) -> list[Booking]:
    try:
        with zipfile.ZipFile(path) as archive:
            content = archive.read("content.xml")
        root = ET.fromstring(content)
    except (OSError, KeyError, zipfile.BadZipFile, ET.ParseError) as exc:
        raise EvidenceError(f"RentenInfo konnte nicht gelesen werden: {path}") from exc

    bookings: list[Booking] = []
    seen: set[tuple[date, str, str, str, float]] = set()
    for table in root.findall(f".//{qn('table', 'table')}"):
        current_product: Product | None = None
        for cells in ods_rows(table):
            populated = [cell for cell in cells if cell.text or cell.value]
            if not populated:
                continue
            first_text = next((cell.text for cell in cells if cell.text), "")
            heading = next(
                (
                    product
                    for product in PRODUCTS
                    if "Vertrag" in first_text and product.contract in first_text
                ),
                None,
            )
            if heading:
                current_product = heading
                continue

            first_value_index = next(
                (
                    index
                    for index, cell in enumerate(cells)
                    if cell.text or cell.date_value or cell.value
                ),
                None,
            )
            if first_value_index is None:
                continue
            first = cells[first_value_index]
            if not first.date_value or current_product is None:
                continue
            if len([cell for cell in cells if cell.text or cell.value]) < 4:
                continue

            amount_cell = next(
                (
                    cell
                    for cell in reversed(cells)
                    if cell.value_type == "float" and cell.value
                ),
                None,
            )
            if not amount_cell:
                continue
            account = cells[first_value_index + 1].text if len(cells) > first_value_index + 1 else ""
            purpose = cells[first_value_index + 2].text if len(cells) > first_value_index + 2 else ""
            booking_date = date.fromisoformat(first.date_value[:10])
            amount = round(float(amount_cell.value), 2)
            if booking_date.year != year:
                raise EvidenceError(
                    f"{path.name}: Buchung {booking_date} liegt nicht im Jahr {year}"
                )
            if not purpose or not account:
                raise EvidenceError(
                    f"{path.name}: Unvollständige Rentenbuchung am {booking_date}"
                )
            key = (booking_date, current_product.name, account, purpose, amount)
            if key in seen:
                continue
            seen.add(key)
            bookings.append(
                Booking(
                    booking_date=booking_date,
                    product=current_product,
                    account=account,
                    purpose=purpose,
                    amount=amount,
                )
            )
    if not bookings:
        raise EvidenceError(f"Keine Rentenbuchungen in {path} gefunden")
    return sorted(
        bookings,
        key=lambda item: (
            item.booking_date,
            item.product.name,
            item.account,
            item.amount,
        ),
    )


def extract_ibans(text: str) -> list[str]:
    text = compact(text)
    found = re.findall(
        r"IBAN:([A-Z]{2}\d{2}[A-Z0-9]{11,30})BIC:",
        text,
    )
    result: list[str] = []
    for iban in found:
        iban = normalize_iban(iban)
        if iban not in result:
            result.append(iban)
    return result


def page_text(path: Path, page_number: int) -> str:
    return run_checked(
        [
            "pdftotext",
            "-f",
            str(page_number),
            "-l",
            str(page_number),
            "-layout",
            str(path),
            "-",
        ]
    )


def scan_statement_pages(root: Path, year: int) -> list[StatementPage]:
    if not root.is_dir():
        raise EvidenceError(f"Kontoauszug-Ordner fehlt: {root}")
    files = sorted(
        path
        for path in root.rglob("*.pdf")
        if str(year) in path.parts and path.is_file()
    )
    if not files:
        raise EvidenceError(f"Keine Kontoauszug-PDFs für {year} unter {root}")

    pages: list[StatementPage] = []
    for path in files:
        try:
            reader = PdfReader(str(path))
            page_count = len(reader.pages)
        except Exception as exc:
            raise EvidenceError(f"PDF nicht lesbar: {path}") from exc
        texts = [
            page_text(path, page_number)
            for page_number in range(1, page_count + 1)
        ]
        document_ibans = extract_ibans(texts[0])
        if not document_ibans:
            raise EvidenceError(f"Keine Konten-IBAN im Kontoauszug: {path}")
        owner_iban = document_ibans[0]
        for page_number in range(1, page_count + 1):
            text = texts[page_number - 1]
            pages.append(
                StatementPage(
                    path=path,
                    page_number=page_number,
                    text=text,
                    compact=compact(text),
                    owner_iban=owner_iban,
                )
            )
    return pages


def page_matches(booking: Booking, page: StatementPage) -> bool:
    search = compact(booking.product.search)
    if search not in page.compact:
        return False
    if not re.search(
        rf"(?<!\d){re.escape(booking.date_text)}(?=\s)",
        page.text,
    ):
        return False
    if compact(booking.amount_text) not in page.compact:
        return False
    return page.owner_iban.endswith(booking.account_tail)


def creditor_iban_for(booking: Booking, page: StatementPage) -> str:
    search = compact(booking.product.search)
    start = page.compact.find(search)
    if start < 0:
        raise EvidenceError(
            f"Vertragssuchbegriff fehlt auf {page.path.name}, Seite {page.page_number}"
        )
    window = page.compact[start : start + 1000]
    matches = re.findall(
        r"IBAN:([A-Z]{2}\d{2}[A-Z0-9]{11,30})BIC:",
        window,
    )
    for value in matches:
        iban = normalize_iban(value)
        if iban != page.owner_iban:
            return iban
    raise EvidenceError(
        f"Versicherungs-IBAN fehlt im Buchungsblock: {booking.product.name}, "
        f"{booking.booking_date:%d.%m.%Y}, {page.path.name}, Seite {page.page_number}"
    )


def collect_evidence(
    bookings: list[Booking],
    pages: list[StatementPage],
) -> list[PageEvidence]:
    grouped: dict[tuple[Path, int], PageEvidence] = {}
    for booking in bookings:
        candidates = [page for page in pages if page_matches(booking, page)]
        if not candidates:
            raise EvidenceError(
                f"Keine Kontoauszugsseite gefunden für {booking.product.name}, "
                f"{booking.booking_date:%d.%m.%Y}, {booking.amount_text} EUR, "
                f"Konto …{booking.account_tail}"
            )
        if len(candidates) != 1:
            details = ", ".join(
                f"{page.path.name}:Seite {page.page_number}" for page in candidates
            )
            raise EvidenceError(
                f"Buchung nicht eindeutig: {booking.product.name}, "
                f"{booking.booking_date:%d.%m.%Y}, {booking.amount_text} EUR; "
                f"Kandidaten: {details}"
            )
        page = candidates[0]
        key = (page.path, page.page_number)
        if key not in grouped:
            grouped[key] = PageEvidence(
                page=page,
                bookings=[],
                creditor_ibans=[],
            )
        evidence = grouped[key]
        if booking not in evidence.bookings:
            evidence.bookings.append(booking)
        creditor_iban = creditor_iban_for(booking, page)
        if creditor_iban not in evidence.creditor_ibans:
            evidence.creditor_ibans.append(creditor_iban)

    for evidence in grouped.values():
        evidence.bookings.sort(
            key=lambda item: (
                item.booking_date,
                item.product.name,
                item.amount,
            )
        )
    return sorted(
        grouped.values(),
        key=lambda item: (
            min(booking.booking_date for booking in item.bookings),
            item.page.owner_iban,
            str(item.page.path),
            item.page.page_number,
        ),
    )


def bbox_lines(path: Path, page_number: int) -> tuple[float, float, list[LineBox]]:
    xml = run_checked(
        [
            "pdftotext",
            "-f",
            str(page_number),
            "-l",
            str(page_number),
            "-bbox-layout",
            str(path),
            "-",
        ]
    )
    try:
        root = ET.fromstring(xml)
    except ET.ParseError as exc:
        raise EvidenceError(
            f"PDF-Koordinaten nicht lesbar: {path.name}, Seite {page_number}"
        ) from exc
    def local_tag(element: ET.Element) -> str:
        return element.tag.rsplit("}", 1)[-1]

    page = next(
        (element for element in root.iter() if local_tag(element) == "page"),
        None,
    )
    if page is None:
        raise EvidenceError(f"Keine Seitengeometrie in {path.name}:{page_number}")
    lines: list[LineBox] = []
    for line in (element for element in root.iter() if local_tag(element) == "line"):
        words = [
            (word.text or "").strip()
            for word in line
            if local_tag(word) == "word"
            if (word.text or "").strip()
        ]
        if not words:
            continue
        lines.append(
            LineBox(
                text=" ".join(words),
                x1=float(line.attrib["xMin"]),
                y1=float(line.attrib["yMin"]),
                x2=float(line.attrib["xMax"]),
                y2=float(line.attrib["yMax"]),
            )
        )
    lines.sort(key=lambda item: (item.y1, item.x1))
    return (
        float(page.attrib["width"]),
        float(page.attrib["height"]),
        lines,
    )


def transaction_indexes(lines: list[LineBox]) -> list[int]:
    return [
        index
        for index, line in enumerate(lines)
        if re.match(r"^\d{2}\.\d{2}\.\s+\d{2}\.\d{2}\.", line.text)
    ]


def booking_rect(
    lines: list[LineBox],
    page_width: float,
    page_height: float,
    booking: Booking,
) -> HighlightRect:
    search = compact(booking.product.search)
    occurrences = [
        index
        for index, line in enumerate(lines)
        if search in compact(line.text)
    ]
    if not occurrences:
        raise EvidenceError(
            f"Buchungszeile nicht lokalisierbar: {booking.product.name}, "
            f"{booking.booking_date:%d.%m.%Y}"
        )
    transactions = transaction_indexes(lines)
    ranked: list[tuple[int, int]] = []
    for occurrence in occurrences:
        starts = [index for index in transactions if index <= occurrence]
        start = starts[-1] if starts else max(0, occurrence - 1)
        date_match = int(
            bool(
                re.search(
                    rf"(?<!\d){re.escape(booking.date_text)}(?=\s)",
                    lines[start].text,
                )
            )
        )
        ranked.append((date_match, start))
    _, start = max(ranked)

    later_transactions = [index for index in transactions if index > start]
    if later_transactions:
        end = later_transactions[0] - 1
    else:
        end = start
        current_bottom = lines[start].y2
        unique_deltas = [
            lines[index + 1].y1 - lines[index].y1
            for index in range(start, len(lines) - 1)
            if lines[index + 1].y1 > lines[index].y1
        ]
        gap_limit = max(16.0, median(unique_deltas or [12.0]) * 1.8)
        for index in range(start + 1, len(lines)):
            line = lines[index]
            if line.y1 - current_bottom > gap_limit:
                break
            if re.match(
                r"^(Übertrag|neuer Kontostand|Bitte beachten|0652)",
                line.text,
            ):
                break
            end = index
            current_bottom = max(current_bottom, line.y2)

    block = lines[start : end + 1]
    if not block:
        raise EvidenceError(
            f"Leerer Buchungsblock: {booking.product.name}, {booking.booking_date}"
        )
    y_top = min(line.y1 for line in block)
    y_bottom = max(line.y2 for line in block)
    top = max(0.0, y_top - 2.0)
    bottom = min(page_height, y_bottom + 2.0)
    return HighlightRect(
        x=max(0.0, 24.0),
        y=page_height - bottom,
        width=max(1.0, page_width - 34.0),
        height=max(1.0, bottom - top),
    )


def overlay_pdf(
    page_width: float,
    page_height: float,
    rectangles: list[HighlightRect],
):
    buffer = BytesIO()
    pdf = canvas.Canvas(buffer, pagesize=(page_width, page_height))
    for rectangle in rectangles:
        pdf.saveState()
        pdf.setFillColor(Color(1.0, 0.82, 0.05, alpha=0.30))
        pdf.setStrokeColor(Color(0.78, 0.0, 0.0, alpha=1.0))
        pdf.setLineWidth(1.6)
        pdf.rect(
            rectangle.x,
            rectangle.y,
            rectangle.width,
            rectangle.height,
            fill=1,
            stroke=1,
        )
        pdf.restoreState()
    pdf.save()
    buffer.seek(0)
    return PdfReader(buffer).pages[0]


STANDALONE_BALANCE = re.compile(
    r"^\s*\d{1,3}(?:\.\d{3})*,\d{2}\s+[HS]\s*$",
    re.IGNORECASE,
)


def shown_text(value) -> str:
    if isinstance(value, TextStringObject):
        return str(value)
    if isinstance(value, ArrayObject):
        return "".join(
            str(item)
            for item in value
            if isinstance(item, TextStringObject)
        )
    return ""


def is_balance_text(value: str) -> bool:
    folded = value.casefold()
    return (
        "kontostand" in folded
        or "bertrag von blatt" in folded
        or "bertrag auf blatt" in folded
        or bool(STANDALONE_BALANCE.fullmatch(value))
    )


def remove_balance_text(page, reader: PdfReader) -> None:
    """Blank balance rows in the text content while retaining transactions."""
    stream = ContentStream(page.get_contents(), reader)
    changed = False
    for operands, operator in stream.operations:
        if operator == b"TJ" and operands:
            value = operands[0]
            if is_balance_text(shown_text(value)):
                operands[0] = ArrayObject([TextStringObject("")])
                changed = True
        elif operator in (b"Tj", b"'", b'"') and operands:
            for index in range(len(operands) - 1, -1, -1):
                if isinstance(operands[index], TextStringObject):
                    if is_balance_text(str(operands[index])):
                        operands[index] = TextStringObject("")
                        changed = True
                    break
    if changed:
        page.replace_contents(stream)


def build_year_pdf(
    year: int,
    evidence: list[PageEvidence],
    output_path: Path,
) -> None:
    writer = PdfWriter()
    page_cache: dict[tuple[Path, int], tuple[list[LineBox], float, float]] = {}
    readers: dict[Path, PdfReader] = {}
    for output_index, item in enumerate(evidence):
        path = item.page.path
        if path not in readers:
            readers[path] = PdfReader(str(path))
        source_page = readers[path].pages[item.page.page_number - 1]
        if source_page.rotation:
            source_page.transfer_rotation_to_content()
        cache_key = (path, item.page.page_number)
        if cache_key not in page_cache:
            page_width, page_height, lines = bbox_lines(
                path,
                item.page.page_number,
            )
            page_cache[cache_key] = (lines, page_width, page_height)
        lines, page_width, page_height = page_cache[cache_key]
        rectangles = [
            booking_rect(
                lines,
                page_width,
                page_height,
                booking,
            )
            for booking in item.bookings
        ]
        overlay = overlay_pdf(page_width, page_height, rectangles)
        proof_page = writer.add_page(source_page)
        remove_balance_text(proof_page, readers[path])
        proof_page.merge_page(overlay, over=True)
        for booking in item.bookings:
            writer.add_outline_item(
                (
                    f"{booking.booking_date:%d.%m.%Y} · {booking.product.name} · "
                    f"{format_amount(booking.amount)} EUR"
                ),
                output_index,
            )

    writer.add_metadata(
        {
            "/Title": f"RentenInfo TanjaGross {year} – Kontoauszugsbelege",
            "/Subject": "Markierte Kontoauszugsseiten zu Rentenbeiträgen",
            "/Author": "TanjaGross",
            "/Creator": "create-tanja-renteninfo-bank-statements",
        }
    )
    output_path.parent.mkdir(parents=True, exist_ok=True)
    with output_path.open("wb") as handle:
        writer.write(handle)
    reader = PdfReader(str(output_path))
    if len(reader.pages) != len(evidence):
        raise EvidenceError(
            f"Seitenzahl falsch in {output_path}: {len(reader.pages)} statt "
            f"{len(evidence)}"
        )
    forbidden_balance_text = (
        "alter kontostand",
        "neuer kontostand",
        "übertrag von blatt",
        "übertrag auf blatt",
    )
    for page_number, page in enumerate(reader.pages, start=1):
        text = (page.extract_text() or "").casefold()
        remaining = [
            marker for marker in forbidden_balance_text if marker in text
        ]
        if remaining:
            raise EvidenceError(
                f"Kontensaldo nicht vollständig entfernt in {output_path.name}, "
                f"Seite {page_number}: {', '.join(remaining)}"
            )
    run_checked(["pdfinfo", str(output_path)])


def discover_renteninfos(
    directory: Path,
    years: list[int] | None,
) -> dict[int, Path]:
    if not directory.is_dir():
        raise EvidenceError(f"RentenInfo-Ordner fehlt: {directory}")
    discovered: dict[int, Path] = {}
    for path in sorted(directory.glob("RentenInfo_TanjaGross_*.ods")):
        match = re.search(r"_(\d{4})\.ods$", path.name)
        if not match:
            continue
        year = int(match.group(1))
        if years is not None and year not in years:
            continue
        if year in discovered:
            raise EvidenceError(
                f"Mehrere RentenInfo-Dateien für {year}: "
                f"{discovered[year]} und {path}"
            )
        discovered[year] = path
    missing = sorted(set(years or []) - set(discovered))
    if missing:
        raise EvidenceError(
            "RentenInfo-Datei fehlt für: " + ", ".join(map(str, missing))
        )
    if not discovered:
        raise EvidenceError(f"Keine passende RentenInfo-ODS in {directory}")
    return discovered


def format_amount(value: float) -> str:
    return f"{value:,.2f}".replace(",", "X").replace(".", ",").replace("X", ".")


def main() -> int:
    parser = argparse.ArgumentParser(
        description=(
            "Erstellt je RentenInfo-Jahr ein PDF mit den zugehörigen, "
            "markierten Kontoauszugsseiten."
        )
    )
    parser.add_argument("--years", nargs="+")
    parser.add_argument(
        "--renteninfo-dir",
        type=Path,
        default=DEFAULT_RENTENINFO,
    )
    parser.add_argument(
        "--statements-dir",
        type=Path,
        default=DEFAULT_STATEMENTS,
    )
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=DEFAULT_OUTPUT,
    )
    parser.add_argument("--overwrite", action="store_true")
    args = parser.parse_args()

    years = parse_years(args.years)
    renteninfos = discover_renteninfos(args.renteninfo_dir, years)
    destinations = {
        year: args.output_dir
        / f"RentenInfo_TanjaGross_{year}_Kontoauszuege.pdf"
        for year in renteninfos
    }
    conflicts = [
        path for path in destinations.values() if path.exists()
    ]
    if conflicts and not args.overwrite:
        raise EvidenceError(
            "Ergebnisdateien existieren bereits; mit --overwrite ersetzen: "
            + ", ".join(str(path) for path in conflicts)
        )

    reports: dict[int, dict[str, object]] = {}
    with tempfile.TemporaryDirectory(prefix="tanja-renteninfo-evidence-") as temp:
        staging = Path(temp)
        for year, renteninfo_path in renteninfos.items():
            bookings = parse_renteninfo(renteninfo_path, year)
            pages = scan_statement_pages(args.statements_dir, year)
            evidence = collect_evidence(bookings, pages)
            staged_output = staging / destinations[year].name
            build_year_pdf(year, evidence, staged_output)
            reports[year] = {
                "bookings": len(bookings),
                "pages": len(evidence),
                "owner_ibans": sorted(
                    {item.page.owner_iban for item in evidence}
                ),
                "creditor_ibans": sorted(
                    {
                        iban
                        for item in evidence
                        for iban in item.creditor_ibans
                    }
                ),
            }

        args.output_dir.mkdir(parents=True, exist_ok=True)
        for year, destination in destinations.items():
            staged = staging / destination.name
            temporary = destination.with_name(destination.name + ".tmp")
            shutil.copy2(staged, temporary)
            os.replace(temporary, destination)

    for year, report in sorted(reports.items()):
        print(
            f"{year}: {report['bookings']} Buchungen, "
            f"{report['pages']} Seiten, "
            f"Konten-IBANs {', '.join(report['owner_ibans'])}, "
            f"Versicherungs-IBANs {', '.join(report['creditor_ibans'])}"
        )
        print(f"  {destinations[year]}")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except EvidenceError as exc:
        print(f"FEHLER: {exc}", file=sys.stderr)
        raise SystemExit(1)

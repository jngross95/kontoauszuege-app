#!/usr/bin/env python3
"""Create full-width, stacked annual RentenInfo ODS files for TanjaGross."""

from __future__ import annotations

import argparse
import json
import os
import re
import signal
import subprocess
import sys
import tempfile
import time
from datetime import date, datetime
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from zoneinfo import ZoneInfo

import uno


API_BASE = "http://localhost:8084"
BERLIN = ZoneInfo("Europe/Berlin")
PRODUCTS = [
    {
        "name": "Generali-Rürup",
        "contract": "6.3903238.64",
        "search": "6.3903238.64",
    },
    {
        "name": "Generali-RentePur",
        "contract": "4.1803793.41",
        "search": "4.1803793.41",
    },
    {
        "name": "Riester",
        "contract": "LV-0001-0512-3252",
        "search": "0512-3252",
    },
    {
        "name": "Ergo",
        "contract": "LV482093877",
        "search": "482093877",
    },
]


def parse_years(values: list[str]) -> list[int]:
    years = set()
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


def get_json(path: str, params: dict[str, str] | None = None) -> list[dict]:
    url = f"{API_BASE}{path}"
    if params:
        url = f"{url}?{urlencode(params)}"
    request = Request(url, headers={"Accept": "application/json"})
    with urlopen(request, timeout=30) as response:
        content_type = response.headers.get_content_type()
        payload = response.read().decode("utf-8")
    if content_type != "application/json":
        raise RuntimeError(f"Keine JSON-Antwort von {url}: {content_type}")
    return json.loads(payload)


def local_date(value: str) -> date:
    return datetime.fromisoformat(value.replace("Z", "+00:00")).astimezone(BERLIN).date()


def account_names() -> dict[str, str]:
    names = {}
    for account in get_json("/api/bank-accounts"):
        iban = account.get("iban", "")
        name = account.get("name", "").strip()
        name = {
            "GiroGeschäftTanja": "Giro Geschäft",
            "GiroTanja": "Giro Tanja",
        }.get(name, name)
        names[iban] = f"{name} · …{iban[-4:]}" if iban else name
    return names


def clean_purpose(value: str) -> str:
    text = " ".join(line.strip() for line in value.splitlines() if line.strip())
    text = re.sub(r"\s+", " ", text)
    text = text.split("EREF:", 1)[0].strip()
    return re.sub(r"^(?:[A-Z0-9]{10,}\s+|[A-Z]\d{2}-\d{10,}\s+)", "", text)


def fetch_year(year: int, accounts: dict[str, str]) -> dict[str, list[dict]]:
    grouped = {}
    for product in PRODUCTS:
        rows = get_json(
            "/api/bank-statements",
            {"bookingDateRange": str(year), "filter": product["search"]},
        )
        contributions = []
        seen = set()
        for row in rows:
            searchable = (
                f'{row.get("empfaenger", "")}\n'
                f'{row.get("verwendungszweck", "")}'
            ).lower()
            if product["search"].lower() not in searchable:
                raise RuntimeError(
                    f"{product['name']}: Suchbegriff fehlt in "
                    f"Buchung {row.get('buchungsId')}"
                )
            amount = float(row.get("betrag", 0))
            if amount >= 0:
                continue
            booking_date = local_date(row["buchungsdatum"])
            if booking_date.year != year:
                continue
            iban = row.get("iban", "")
            dedup_key = (
                iban,
                row.get("buchungsId", ""),
                booking_date,
                round(amount, 2),
            )
            if dedup_key in seen:
                continue
            seen.add(dedup_key)
            contributions.append(
                {
                    "date": booking_date,
                    "account": accounts.get(iban, iban),
                    "purpose": clean_purpose(row.get("verwendungszweck", "")),
                    "amount": round(abs(amount), 2),
                    "reference": row.get("buchungsId", ""),
                }
            )
        grouped[product["name"]] = sorted(
            contributions,
            key=lambda item: (item["date"], item["reference"]),
        )
    return grouped


def property_value(name: str, value):
    item = uno.createUnoStruct("com.sun.star.beans.PropertyValue")
    item.Name = name
    item.Value = value
    return item


def start_libreoffice(temp_dir: str, port: int) -> subprocess.Popen:
    runtime_dir = Path(temp_dir) / "runtime"
    profile_dir = Path(temp_dir) / "profile"
    runtime_dir.mkdir(mode=0o700)
    profile_dir.mkdir(mode=0o700)
    env = os.environ.copy()
    env["XDG_RUNTIME_DIR"] = str(runtime_dir)
    env["SAL_USE_VCLPLUGIN"] = "svp"
    command = [
        "libreoffice",
        "--headless",
        "--norestore",
        "--nodefault",
        "--nofirststartwizard",
        f"--accept=socket,host=127.0.0.1,port={port};urp;StarOffice.ComponentContext",
        f"-env:UserInstallation={uno.systemPathToFileUrl(str(profile_dir))}",
    ]
    return subprocess.Popen(
        command,
        env=env,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        start_new_session=True,
    )


def connect_libreoffice(port: int, process: subprocess.Popen):
    resolver = uno.getComponentContext().ServiceManager.createInstanceWithContext(
        "com.sun.star.bridge.UnoUrlResolver", uno.getComponentContext()
    )
    url = (
        f"uno:socket,host=127.0.0.1,port={port};urp;"
        "StarOffice.ComponentContext"
    )
    deadline = time.monotonic() + 30
    last_error = None
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"LibreOffice wurde beendet: Exitcode {process.returncode}")
        try:
            return resolver.resolve(url)
        except Exception as exc:
            last_error = exc
            time.sleep(0.2)
    raise RuntimeError(f"Keine Verbindung zu LibreOffice: {last_error}")


def solid_border(color: int = 0x808080, width: int = 10):
    line = uno.createUnoStruct("com.sun.star.table.BorderLine2")
    line.Color = color
    line.InnerLineWidth = 0
    line.OuterLineWidth = width
    line.LineDistance = 0
    line.LineWidth = width
    line.LineStyle = uno.getConstantByName(
        "com.sun.star.table.BorderLineStyle.SOLID"
    )
    return line


def set_border(cell_range, color: int = 0x808080, width: int = 10):
    cell_range.TopBorder = solid_border(color, width)
    cell_range.BottomBorder = solid_border(color, width)
    cell_range.LeftBorder = solid_border(color, width)
    cell_range.RightBorder = solid_border(color, width)


def set_font(cell_range, size: float, bold: bool = False, color: int = 0):
    cell_range.CharFontName = "Liberation Sans"
    cell_range.CharHeight = size
    cell_range.CharWeight = 150.0 if bold else 100.0
    cell_range.CharColor = color


def set_alignment(cell_range, horizontal: str, vertical: str = "CENTER", wrap: bool = True):
    cell_range.HoriJustify = uno.Enum("com.sun.star.table.CellHoriJustify", horizontal)
    cell_range.VertJustify = uno.Enum("com.sun.star.table.CellVertJustify", vertical)
    cell_range.IsTextWrapped = wrap


def number_format_key(number_formats, code: str, locale) -> int:
    key = number_formats.queryKey(code, locale, True)
    if key == -1:
        key = number_formats.addNew(code, locale)
    return key


def style_cell(
    cell,
    *,
    background: int | None = None,
    font_size: float = 10,
    bold: bool = False,
    align: str = "LEFT",
    border_color: int = 0xA6A6A6,
    border_width: int = 8,
):
    if background is not None:
        cell.CellBackColor = background
    set_font(cell, font_size, bold)
    set_alignment(cell, align)
    set_border(cell, border_color, border_width)


def set_page_style(document, sheet):
    style = document.StyleFamilies.getByName("PageStyles").getByName(sheet.PageStyle)
    style.IsLandscape = False
    style.Width = 21000
    style.Height = 29700
    style.LeftMargin = 800
    style.RightMargin = 800
    style.TopMargin = 800
    style.BottomMargin = 800
    style.HeaderIsOn = False
    style.FooterIsOn = False
    style.PrintGrid = False
    style.PrintHeaders = False
    style.ScaleToPagesX = 1
    style.ScaleToPagesY = 0


def write_product_table(
    sheet,
    start_row: int,
    product: dict,
    rows: list[dict],
    slot_count: int,
    date_format: int,
    currency_format: int,
) -> tuple[int, str]:
    title_range = sheet.getCellRangeByPosition(0, start_row, 3, start_row)
    title_range.merge(True)
    title = sheet.getCellByPosition(0, start_row)
    title.String = f"{product['name']} · Vertrag {product['contract']}"
    title.CellBackColor = 0xD9D9D9
    set_font(title, 11.5, bold=True)
    set_alignment(title, "LEFT", wrap=False)
    set_border(title, 0x505050, 16)
    sheet.Rows.getByIndex(start_row).Height = 800

    header_row = start_row + 1
    headers = [
        ("Datum", "CENTER"),
        ("Konto", "LEFT"),
        ("Verwendungszweck", "LEFT"),
        ("Betrag", "RIGHT"),
    ]
    for column, (text, alignment) in enumerate(headers):
        cell = sheet.getCellByPosition(column, header_row)
        cell.String = text
        style_cell(
            cell,
            background=0xEFEFEF,
            font_size=10,
            bold=True,
            align=alignment,
            border_color=0x606060,
            border_width=12,
        )
    sheet.Rows.getByIndex(header_row).Height = 600

    data_start = header_row + 1
    if rows:
        for offset, row in enumerate(rows):
            row_index = data_start + offset
            fill = 0xF5F5F5 if offset % 2 else 0xFFFFFF
            date_cell = sheet.getCellByPosition(0, row_index)
            date_cell.Value = float((row["date"] - date(1899, 12, 30)).days)
            date_cell.NumberFormat = date_format
            style_cell(date_cell, background=fill, align="CENTER")

            account_cell = sheet.getCellByPosition(1, row_index)
            account_cell.String = row["account"]
            style_cell(account_cell, background=fill, align="LEFT")

            purpose_cell = sheet.getCellByPosition(2, row_index)
            purpose_cell.String = row["purpose"]
            style_cell(purpose_cell, background=fill, align="LEFT")

            amount_cell = sheet.getCellByPosition(3, row_index)
            amount_cell.Value = row["amount"]
            amount_cell.NumberFormat = currency_format
            style_cell(amount_cell, background=fill, align="RIGHT")
            sheet.Rows.getByIndex(row_index).Height = 600

        if len(rows) < slot_count:
            for offset in range(len(rows), slot_count):
                row_index = data_start + offset
                fill = 0xF5F5F5 if offset % 2 else 0xFFFFFF
                for column in range(4):
                    cell = sheet.getCellByPosition(column, row_index)
                    style_cell(cell, background=fill)
                sheet.Rows.getByIndex(row_index).Height = 600
    else:
        empty_start = data_start
        empty_end = data_start + slot_count - 1
        empty_range = sheet.getCellRangeByPosition(0, empty_start, 3, empty_end)
        empty_range.merge(True)
        empty_cell = sheet.getCellByPosition(0, empty_start)
        empty_cell.String = "keine Beiträge gefunden"
        style_cell(empty_cell, background=0xFFFFFF, align="CENTER")
        for row_index in range(empty_start, empty_end + 1):
            sheet.Rows.getByIndex(row_index).Height = 600

    sum_row = data_start + slot_count
    label_range = sheet.getCellRangeByPosition(0, sum_row, 2, sum_row)
    label_range.merge(True)
    label = sheet.getCellByPosition(0, sum_row)
    label.String = f"Summe {product['name']} {rows[0]['date'].year if rows else ''}".strip()
    style_cell(
        label,
        background=0xE2E2E2,
        font_size=10.5,
        bold=True,
        align="RIGHT",
        border_color=0x404040,
        border_width=18,
    )
    sum_cell = sheet.getCellByPosition(3, sum_row)
    sum_cell.Formula = f"=SUM(D{data_start + 1}:D{data_start + slot_count})"
    sum_cell.NumberFormat = currency_format
    style_cell(
        sum_cell,
        background=0xE2E2E2,
        font_size=10.8,
        bold=True,
        align="RIGHT",
        border_color=0x404040,
        border_width=18,
    )
    sheet.Rows.getByIndex(sum_row).Height = 700
    return sum_row, f"D{sum_row + 1}"


def write_year_document(
    desktop,
    year: int,
    grouped: dict[str, list[dict]],
    output_path: Path,
):
    document = desktop.loadComponentFromURL(
        "private:factory/scalc", "_blank", 0, (property_value("Hidden", True),)
    )
    try:
        document.DocumentProperties.Title = f"RentenInfo TanjaGross – {year}"
        document.DocumentProperties.Subject = f"Rentenversicherungsbeiträge {year}"
        document.DocumentProperties.Author = "TanjaGross"
        sheet = document.Sheets.getByIndex(0)
        sheet.Name = f"RentenInfo {year}"

        for index, width in enumerate((2500, 4300, 10200, 2400)):
            sheet.Columns.getByIndex(index).Width = width

        locale = uno.createUnoStruct("com.sun.star.lang.Locale")
        locale.Language = "de"
        locale.Country = "DE"
        number_formats = document.NumberFormats
        date_format = number_format_key(number_formats, "DD.MM.YYYY", locale)
        currency_format = number_format_key(
            number_formats, '#.##0,00 "€"', locale
        )

        sheet.getCellRangeByName("A1:D1").merge(True)
        title = sheet.getCellByPosition(0, 0)
        title.String = f"RentenInfo TanjaGross – {year}"
        set_font(title, 18, bold=True)
        set_alignment(title, "LEFT", wrap=False)
        sheet.Rows.getByIndex(0).Height = 1100

        sheet.getCellRangeByName("A2:D2").merge(True)
        subtitle = sheet.getCellByPosition(0, 1)
        subtitle.String = (
            f"Berichtsjahr {year}  ·  Datenquelle: gespeicherte Kontoauszüge, "
            "alle Konten  ·  Beträge in EUR"
        )
        set_font(subtitle, 9.5, color=0x404040)
        set_alignment(subtitle, "LEFT", wrap=False)
        sheet.Rows.getByIndex(1).Height = 600
        sheet.Rows.getByIndex(2).Height = 200

        slot_count = max(12, *(len(values) for values in grouped.values()))
        summary_start = 3
        sheet.getCellRangeByPosition(0, summary_start, 3, summary_start).merge(True)
        summary_title = sheet.getCellByPosition(0, summary_start)
        summary_title.String = f"Zusammenfassung der Rentenbeiträge {year}"
        summary_title.CellBackColor = 0xD9D9D9
        set_font(summary_title, 11.5, bold=True)
        set_alignment(summary_title, "LEFT", wrap=False)
        set_border(summary_title, 0x505050, 16)
        sheet.Rows.getByIndex(summary_start).Height = 800

        header_row = summary_start + 1
        product_header = sheet.getCellRangeByPosition(0, header_row, 2, header_row)
        product_header.merge(True)
        product_header_cell = sheet.getCellByPosition(0, header_row)
        product_header_cell.String = "Versicherung / Vertrag"
        amount_header_cell = sheet.getCellByPosition(3, header_row)
        amount_header_cell.String = "Jahresbeitrag"
        for cell, align in (
            (product_header_cell, "LEFT"),
            (amount_header_cell, "RIGHT"),
        ):
            style_cell(
                cell,
                background=0xEFEFEF,
                font_size=10,
                bold=True,
                align=align,
                border_color=0x606060,
                border_width=12,
            )
        sheet.Rows.getByIndex(header_row).Height = 600

        summary_end_row = header_row + 5
        product_start = summary_end_row + 3
        product_starts = []
        sum_addresses = []
        for _ in PRODUCTS:
            product_starts.append(product_start)
            product_sum_row = product_start + 2 + slot_count
            sum_addresses.append(f"D{product_sum_row + 1}")
            product_start = product_sum_row + 2

        summary_rows = []
        for offset, (product, source_sum) in enumerate(
            zip(PRODUCTS, sum_addresses)
        ):
            row_index = header_row + 1 + offset
            description = sheet.getCellRangeByPosition(0, row_index, 2, row_index)
            description.merge(True)
            description_cell = sheet.getCellByPosition(0, row_index)
            description_cell.String = (
                f"{product['name']} · Vertrag {product['contract']}"
            )
            style_cell(description_cell, background=0xFFFFFF, align="LEFT")

            amount_cell = sheet.getCellByPosition(3, row_index)
            amount_cell.Formula = f"={source_sum}"
            amount_cell.NumberFormat = currency_format
            style_cell(amount_cell, background=0xFFFFFF, align="RIGHT")
            sheet.Rows.getByIndex(row_index).Height = 600
            summary_rows.append(row_index + 1)

        total_row = summary_end_row
        total_label = sheet.getCellRangeByPosition(0, total_row, 2, total_row)
        total_label.merge(True)
        total_label_cell = sheet.getCellByPosition(0, total_row)
        total_label_cell.String = f"Gesamtsumme aller Rentenbeiträge {year}"
        style_cell(
            total_label_cell,
            background=0xE2E2E2,
            font_size=10.5,
            bold=True,
            align="RIGHT",
            border_color=0x404040,
            border_width=18,
        )
        total_cell = sheet.getCellByPosition(3, total_row)
        total_cell.Formula = f"=SUM(D{summary_rows[0]}:D{summary_rows[-1]})"
        total_cell.NumberFormat = currency_format
        style_cell(
            total_cell,
            background=0xE2E2E2,
            font_size=10.8,
            bold=True,
            align="RIGHT",
            border_color=0x404040,
            border_width=18,
        )
        sheet.Rows.getByIndex(total_row).Height = 700

        note_row = total_row + 1
        note_range = sheet.getCellRangeByPosition(0, note_row, 3, note_row)
        note_range.merge(True)
        note = sheet.getCellByPosition(0, note_row)
        note.String = (
            "Buchungsdatum in Europe/Berlin · Nur ausgehende "
            f"Beitragszahlungen berücksichtigt · Stand {date.today():%d.%m.%Y}"
        )
        set_font(note, 8, color=0x505050)
        set_alignment(note, "LEFT", wrap=False)
        sheet.Rows.getByIndex(note_row).Height = 350

        sum_rows = []
        for index, (product, start_row) in enumerate(
            zip(PRODUCTS, product_starts)
        ):
            if index == 2:
                sheet.Rows.getByIndex(start_row).IsStartOfNewPage = True
            sum_row, _ = write_product_table(
                sheet,
                start_row,
                product,
                grouped[product["name"]],
                slot_count,
                date_format,
                currency_format,
            )
            sum_rows.append(sum_row)
            sheet.Rows.getByIndex(sum_row + 1).Height = 500

        set_page_style(document, sheet)
        print_area = sheet.getCellRangeByPosition(
            0,
            0,
            3,
            max(note_row, sum_rows[-1]),
        ).RangeAddress
        sheet.setPrintAreas((print_area,))
        document.calculateAll()

        expected = {
            product["name"]: round(
                sum(row["amount"] for row in grouped[product["name"]]), 2
            )
            for product in PRODUCTS
        }
        actual = {
            product["name"]: round(sheet.getCellByPosition(3, sum_rows[index]).Value, 2)
            for index, product in enumerate(PRODUCTS)
        }
        actual_total = round(total_cell.Value, 2)
        expected_total = round(sum(expected.values()), 2)
        if actual != expected or actual_total != expected_total:
            raise RuntimeError(
                f"Summenfehler {year}: Produkte {actual} != {expected}; "
                f"Gesamt {actual_total} != {expected_total}"
            )

        output_path.parent.mkdir(parents=True, exist_ok=True)
        document.storeAsURL(
            uno.systemPathToFileUrl(str(output_path)),
            (
                property_value("FilterName", "calc8"),
                property_value("Overwrite", True),
            ),
        )
        print(f"{output_path}: {actual_total:.2f} EUR gesamt")
    finally:
        document.close(True)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--years", nargs="+", required=True)
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=Path.cwd() / "RentenInfos_TanjaGross",
    )
    args = parser.parse_args()
    years = parse_years(args.years)
    accounts = account_names()
    data = {year: fetch_year(year, accounts) for year in years}

    port = 2095
    with tempfile.TemporaryDirectory(prefix="tanja-renteninfo-") as temp_dir:
        process = start_libreoffice(temp_dir, port)
        try:
            context = connect_libreoffice(port, process)
            desktop = context.ServiceManager.createInstanceWithContext(
                "com.sun.star.frame.Desktop", context
            )
            for year in years:
                output_path = args.output_dir / f"RentenInfo_TanjaGross_{year}.ods"
                write_year_document(desktop, year, data[year], output_path)
            desktop.terminate()
        finally:
            if process.poll() is None:
                try:
                    os.killpg(process.pid, signal.SIGTERM)
                except ProcessLookupError:
                    pass
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    os.killpg(process.pid, signal.SIGKILL)
    return 0


if __name__ == "__main__":
    sys.exit(main())

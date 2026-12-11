#!/usr/bin/env python3
"""Analyse CIF/MCA fixed-width fields and emit a Markdown field catalog.

Reads one MCA file, tallies observed values per RSPS5046 field, and records
whether apps/local-timetable parsers already consume that field.

Layout source: RSPS5046 P-04-02 Timetable Information Data Feed Interface Spec.
Parser sources: server/src/cif.ts, mcaLoadSteps.ts, headerGate.ts,
                lambda/schematic_process/mca_journeys.py
"""

from __future__ import annotations

import argparse
import sys
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path


# CIF positions are 1-based inclusive. start/end below are 0-based Python slices.
@dataclass(frozen=True)
class Field:
    name: str
    start: int  # inclusive, 0-based
    end: int  # exclusive
    meaning: str
    # How the local-timetable parsers treat this field.
    # yes | no | partial | record-only
    parser_use: str
    parser_note: str = ""
    # Cap how many distinct values we keep in memory for free-text fields.
    high_cardinality: bool = False
    # If set (e.g. "place names"), do not list literals — only counts + this label.
    summarize_as: str | None = None


@dataclass(frozen=True)
class RecordLayout:
    code: str
    title: str
    fields: tuple[Field, ...]
    record_note: str = ""


# Value glosses for short coded fields (RSPS5046 + common CIF practice).
VALUE_GLOSS: dict[tuple[str, str], dict[str, str]] = {
    ("HD", "Update Indicator"): {
        "F": "Full extract",
        "U": "Update / incremental",
    },
    ("BS", "Transaction Type"): {
        "N": "New",
        "D": "Delete",
        "R": "Revise",
    },
    ("BS", "STP indicator"): {
        "C": "STP cancellation of permanent schedule",
        "N": "New STP schedule",
        "O": "STP overlay of permanent schedule",
        "P": "Permanent",
    },
    ("BS", "Bank Holiday Running"): {
        "X": "Does not run on bank holidays",
        "E": "Runs on bank holidays only (England/Wales)",
        "G": "Runs on Glasgow bank holidays only",
        "": "No special BH treatment (blank)",
    },
    ("BS", "Train Status"): {
        "P": "Passenger (timetabled)",
        "B": "Bus (WTT)",
        "F": "Freight",
        "T": "Trip",
        "1": "Passenger STP",
        "2": "Freight STP",
        "3": "Trip STP",
        "4": "Ship STP",
        "5": "Bus STP",
    },
    ("BS", "Reservations"): {
        "A": "Seat reservations compulsory",
        "E": "Reservations for bicycles essential",
        "R": "Seat reservations recommended",
        "S": "Seat reservations possible from any station",
        "": "None / blank",
    },
    ("BX", "Applicable Timetable Code"): {
        "Y": "Subject to Applicable Timetable (always Y in feed)",
    },
    ("AA", "Transaction Type"): {
        "N": "New",
        "D": "Delete",
        "R": "Revise",
    },
    ("AA", "Assoc Cat"): {
        "JJ": "Join",
        "VV": "Divide / split",
        "NP": "Next/Previous (operating — ignore for journey planners)",
    },
    ("AA", "Assoc Date Ind"): {
        "S": "Standard (same calendar day)",
        "N": "Over-next-midnight",
        "P": "Over-previous-midnight",
    },
    ("AA", "Association Type"): {
        "P": "Passenger use",
        "O": "Operating use",
        "": "Blank → treat as operating / ignore for planners",
    },
    ("AA", "STP indicator"): {
        "C": "STP cancellation of permanent association",
        "N": "New STP association",
        "O": "STP overlay",
        "P": "Permanent",
    },
    ("AA", "Diagram Type"): {
        "T": "Constant T in this feed",
    },
}

# Common 2-char activity codes seen in CIF location records.
ACTIVITY_GLOSS: dict[str, str] = {
    "TB": "Train begins",
    "TF": "Train finishes",
    "T ": "Stops to take up and set down passengers",
    "D ": "Stops to set down passengers only",
    "U ": "Stops to take up passengers only",
    "N ": "Stops for other than passenger reasons",
    "R ": "Stops for request only",
    "S ": "Stops for railway staff only",
    "A ": "Stops for examination purposes",
    "K ": "Passenger count point",
    "TFR": "Train finishes (rare 3-char packing — see raw)",
    "-D": "Stops to detach vehicles",
    "-T": "Stops to attach and detach vehicles",
    "-U": "Stops to attach vehicles",
    "X ": "Passes another train at this location",
}


LAYOUTS: dict[str, RecordLayout] = {
    "HD": RecordLayout(
        "HD",
        "Header",
        (
            Field("Record Identity", 0, 2, "Constant HD", "yes", "headerGate / accept_header"),
            Field("File Identity", 2, 22, "Feed file identity string", "no"),
            Field("Date of Extract", 22, 28, "Extract date ddmmyy", "no"),
            Field("Time of Extract", 28, 32, "Extract time hhmm", "no"),
            Field(
                "Current File Reference",
                32,
                39,
                "Unique file reference (often DFTTISS); fallback sequence source",
                "partial",
                "Used only when filename has no RJTTFnnn token",
            ),
            Field("Last-file-reference", 39, 46, "Previous file reference", "no"),
            Field(
                "Update Indicator",
                46,
                47,
                "F=full extract, U=update",
                "yes",
                "Must be F or U to accept the file",
            ),
            Field("Version", 47, 48, "CIF software version id", "no"),
            Field("Extract start date", 48, 54, "Often hardcoded quirk on full refresh", "no"),
            Field("Extract end date", 54, 60, "Often hardcoded quirk on full refresh", "no"),
            Field("Spare", 60, 80, "Unused padding", "no"),
        ),
    ),
    "TI": RecordLayout(
        "TI",
        "TIPLOC Insert",
        (
            Field("Record Identity", 0, 2, "Constant TI", "yes", "Record routed for tipCrs map"),
            Field(
                "TIPLOC code",
                2,
                9,
                "Timing point location (4–7 chars, space-padded)",
                "yes",
                "tipCrs key",
                summarize_as="place names (TIPLOC codes)",
            ),
            Field("Capitals", 9, 11, "TIPLOC capitalisation hints (ignore for planners)", "no"),
            Field(
                "National Location Code",
                11,
                17,
                "NLC",
                "no",
                summarize_as="place names (NLC codes)",
            ),
            Field("NLC Check Character", 17, 18, "NLC check digit/char", "no"),
            Field(
                "TPS Description",
                18,
                44,
                "Long location name from TPS",
                "no",
                high_cardinality=True,
                summarize_as="place names",
            ),
            Field(
                "STANOX",
                44,
                49,
                "TOPS STANOX location code",
                "no",
                summarize_as="place names (STANOX codes)",
            ),
            Field("PO MCP Code", 49, 53, "Historic Post Office location code (often unused)", "no"),
            Field(
                "CRS Code",
                53,
                56,
                "3-letter CRS station code",
                "yes",
                "tipCrs value when A–Z×3",
                summarize_as="place names (CRS codes)",
            ),
            Field(
                "Description",
                56,
                72,
                "LENNON short description",
                "no",
                high_cardinality=True,
                summarize_as="place names",
            ),
            Field("Spare", 72, 80, "Unused padding", "no"),
        ),
        record_note="Full MCA files carry TI inserts; TA/TD appear on update (CFA) files.",
    ),
    "TA": RecordLayout(
        "TA",
        "TIPLOC Amend",
        (
            Field("Record Identity", 0, 2, "Constant TA", "yes", "Same tipCrs path as TI if present"),
            Field(
                "TIPLOC code",
                2,
                9,
                "Existing TIPLOC",
                "yes",
                summarize_as="place names (TIPLOC codes)",
            ),
            Field("Capitals", 9, 11, "Capitalisation hints", "no"),
            Field(
                "National Location Code",
                11,
                17,
                "NLC",
                "no",
                summarize_as="place names (NLC codes)",
            ),
            Field("NLC Check Character", 17, 18, "NLC check", "no"),
            Field(
                "TPS Description",
                18,
                44,
                "TPS name",
                "no",
                high_cardinality=True,
                summarize_as="place names",
            ),
            Field(
                "STANOX",
                44,
                49,
                "STANOX",
                "no",
                summarize_as="place names (STANOX codes)",
            ),
            Field("PO MCP Code", 49, 53, "PO MCP", "no"),
            Field(
                "CRS Code",
                53,
                56,
                "CRS",
                "yes",
                summarize_as="place names (CRS codes)",
            ),
            Field(
                "Description",
                56,
                72,
                "LENNON description",
                "no",
                high_cardinality=True,
                summarize_as="place names",
            ),
            Field(
                "New TIPLOC",
                72,
                79,
                "Present only when TIPLOC itself changes",
                "no",
                summarize_as="place names (TIPLOC codes)",
            ),
            Field("Spare", 79, 80, "Unused", "no"),
        ),
    ),
    "TD": RecordLayout(
        "TD",
        "TIPLOC Delete",
        (
            Field("Record Identity", 0, 2, "Constant TD", "no", "Not handled by local-timetable parsers"),
            Field(
                "TIPLOC code",
                2,
                9,
                "TIPLOC to remove",
                "no",
                summarize_as="place names (TIPLOC codes)",
            ),
            Field("Spare", 9, 80, "Unused", "no"),
        ),
    ),
    "AA": RecordLayout(
        "AA",
        "Association",
        (
            Field("Record Identity", 0, 2, "Constant AA", "partial", "mcaLoadSteps wrongly routes AA through parseTiplocCrs"),
            Field("Transaction Type", 2, 3, "N/D/R", "no"),
            Field("Base UID", 3, 9, "Through-train UID", "no", high_cardinality=True),
            Field("Assoc UID", 9, 15, "Other train UID", "no", high_cardinality=True),
            Field("Assoc Start date", 15, 21, "yymmdd", "no"),
            Field("Assoc End date", 21, 27, "yymmdd", "no"),
            Field("Assoc Days", 27, 34, "MTWTFSS bit mask (1=runs)", "no"),
            Field("Assoc Cat", 34, 36, "JJ join / VV divide / NP next-prev", "no"),
            Field("Assoc Date Ind", 36, 37, "S/N/P midnight handling", "no"),
            Field(
                "Assoc Location",
                37,
                44,
                "TIPLOC where association occurs",
                "no",
                high_cardinality=True,
                summarize_as="place names (TIPLOC codes)",
            ),
            Field("Base Location Suffix", 44, 45, "Space or 2", "no"),
            Field("Assoc Location Suffix", 45, 46, "Space or 2", "no"),
            Field("Diagram Type", 46, 47, "Constant T", "no"),
            Field("Association Type", 47, 48, "P passenger / O operating", "no"),
            Field("Filler", 48, 79, "Unused", "no"),
            Field("STP indicator", 79, 80, "C/N/O/P like BS", "no"),
        ),
        record_note=(
            "Associations are ignored for journey building. "
            "TS tipCrs set incorrectly includes 'AA' — CRS at cols 54–56 on AA is filler noise."
        ),
    ),
    "BS": RecordLayout(
        "BS",
        "Basic Schedule",
        (
            Field("Record Identity", 0, 2, "Constant BS", "yes", "Starts a new schedule draft"),
            Field("Transaction Type", 2, 3, "N/D/R", "no", "Full MCA is effectively all New"),
            Field("Train UID", 3, 9, "Unique train id (6 chars)", "yes", "service_guid / journey key", high_cardinality=True),
            Field("Date Runs From", 9, 15, "yymmdd start of validity", "yes", "runDate / date_runs_from"),
            Field("Date Runs To", 15, 21, "yymmdd end of validity", "yes", "date_runs_to"),
            Field("Days Run", 21, 28, "7-char MTWTFSS mask", "yes", "days_run column"),
            Field("Bank Holiday Running", 28, 29, "X/E/G or blank", "no"),
            Field("Train Status", 29, 30, "P passenger, F freight, B bus, …", "no"),
            Field("Train Category", 30, 32, "XX express, OO ordinary, …", "no"),
            Field("Train Identity", 32, 36, "Reporting number / headcode face (e.g. 1H23)", "no"),
            Field("Headcode", 36, 40, "Legacy 4-char headcode", "no"),
            Field("Course Indicator", 40, 41, "Not used — always 1", "no"),
            Field("Train Service Code", 41, 49, "Profit centre / train service code", "no"),
            Field("Business Sector", 49, 50, "Now portion suffix for RSID", "no"),
            Field("Power Type", 50, 53, "EMU/DMU/HST/…", "no"),
            Field("Timing Load", 53, 57, "Traction timing load class", "no"),
            Field("Speed", 57, 60, "Max speed (mph)", "no"),
            Field("Operating Chars", 60, 66, "Operating characteristics flags", "no"),
            Field("Train Class", 66, 67, "Accommodation class indicator", "no"),
            Field("Sleepers", 67, 68, "Sleeper flag", "no"),
            Field("Reservations", 68, 69, "A/E/R/S reservation regime", "no"),
            Field("Connect Indicator", 69, 70, "Not used — always blank", "no"),
            Field("Catering Code", 70, 74, "On-board catering codes", "no"),
            Field("Service Branding", 74, 78, "Retail branding codes", "no"),
            Field("Spare", 78, 79, "Unused", "no"),
            Field("STP indicator", 79, 80, "C/N/O/P short-term plan flag", "yes", "service_guid suffix; default P"),
        ),
    ),
    "BX": RecordLayout(
        "BX",
        "Basic Schedule Extra Details",
        (
            Field("Record Identity", 0, 2, "Constant BX", "yes"),
            Field("Traction Class", 2, 6, "Not used — always blank", "no"),
            Field("UIC Code", 6, 11, "Channel Tunnel Europe trains only", "no"),
            Field("ATOC Code", 11, 13, "TOC code (e.g. LM, VT, GW)", "yes", "LM filter gate"),
            Field("Applicable Timetable Code", 13, 14, "Always Y in this feed", "no"),
            Field("Retail Service ID", 14, 22, "Retail / RSID", "no"),
            Field("Source", 22, 23, "Not used — always blank", "no"),
            Field("Spare", 23, 80, "Unused", "no"),
        ),
    ),
    "LO": RecordLayout(
        "LO",
        "Origin Location",
        (
            Field("Record Identity", 0, 2, "Constant LO", "yes"),
            Field(
                "Location",
                2,
                10,
                "TIPLOC (7) + location suffix (8th char, usually blank)",
                "partial",
                "Parser reads TIPLOC only (cols 3–9); suffix ignored",
                summarize_as="place names (TIPLOC codes)",
            ),
            Field(
                "Scheduled Departure Time",
                10,
                15,
                "Working WTT departure (HHMM + optional H half-min)",
                "partial",
                "Fallback when public departure is blank/0000",
                summarize_as="train times",
            ),
            Field(
                "Public Departure Time",
                15,
                19,
                "Advertised departure HHMM; 0000 = none",
                "yes",
                "originStd / publicDep",
                summarize_as="train times",
            ),
            Field("Platform", 19, 22, "Planned platform", "no"),
            Field("Line", 22, 25, "Departure line / track code", "no"),
            Field("Engineering Allowance", 25, 27, "Minutes engineering allowance", "no"),
            Field("Pathing Allowance", 27, 29, "Minutes pathing allowance", "no"),
            Field(
                "Activity",
                29,
                41,
                "Up to 6×2-char activity codes; first is TB",
                "no",
                "Parser hardcodes activity='origin'",
            ),
            Field("Performance Allowance", 41, 43, "Minutes performance allowance", "no"),
            Field("Spare", 43, 80, "Unused", "no"),
        ),
    ),
    "LI": RecordLayout(
        "LI",
        "Intermediate Location",
        (
            Field("Record Identity", 0, 2, "Constant LI", "yes"),
            Field(
                "Location",
                2,
                10,
                "TIPLOC + suffix",
                "partial",
                "TIPLOC only (cols 3–9)",
                summarize_as="place names (TIPLOC codes)",
            ),
            Field(
                "Scheduled Arrival Time",
                10,
                15,
                "Working arrival (or blank if pass)",
                "partial",
                "Fallback for public arrival",
                summarize_as="train times",
            ),
            Field(
                "Scheduled Departure Time",
                15,
                20,
                "Working departure (or blank if pass)",
                "partial",
                "Fallback for public departure",
                summarize_as="train times",
            ),
            Field(
                "Scheduled Pass",
                20,
                25,
                "Working pass time when not calling",
                "partial",
                "Used indirectly when public times absent (pass detection)",
                summarize_as="train times",
            ),
            Field(
                "Public Arrival",
                25,
                29,
                "Advertised arrival; 0000 = none",
                "yes",
                summarize_as="train times",
            ),
            Field(
                "Public Departure",
                29,
                33,
                "Advertised departure; 0000 = none",
                "yes",
                summarize_as="train times",
            ),
            Field("Platform", 33, 36, "Planned platform", "no"),
            Field("Line", 36, 39, "Line code", "no"),
            Field("Path", 39, 42, "Path code", "no"),
            Field(
                "Activity",
                42,
                54,
                "Up to 6×2-char activity codes",
                "partial",
                "Not read; activity inferred as call vs pass from times",
            ),
            Field("Engineering Allowance", 54, 56, "Engineering allowance", "no"),
            Field("Pathing Allowance", 56, 58, "Pathing allowance", "no"),
            Field("Performance Allowance", 58, 60, "Performance allowance", "no"),
            Field("Spare", 60, 80, "Unused", "no"),
        ),
        record_note="mca_journeys.py keeps TIPLOC only for layout; cif.ts also keeps public times.",
    ),
    "CR": RecordLayout(
        "CR",
        "Changes En Route",
        (
            Field("Record Identity", 0, 2, "Constant CR", "no", "Entire record ignored"),
            Field(
                "Location",
                2,
                10,
                "TIPLOC+suffix where change applies (precedes LI)",
                "no",
                high_cardinality=True,
                summarize_as="place names (TIPLOC codes)",
            ),
            Field("Train Category", 10, 12, "Category after change", "no"),
            Field("Train Identity", 12, 16, "Reporting number after change", "no"),
            Field("Headcode", 16, 20, "Headcode after change", "no"),
            Field("Course Indicator", 20, 21, "Course indicator", "no"),
            Field("Train Service Code", 21, 29, "Service code after change", "no"),
            Field("Business Sector", 29, 30, "Portion / sector", "no"),
            Field("Power Type", 30, 33, "Power type after change", "no"),
            Field("Timing Load", 33, 37, "Timing load after change", "no"),
            Field("Speed", 37, 40, "Speed after change", "no"),
            Field("Operating Chars", 40, 46, "Operating chars after change", "no"),
            Field("Train Class", 46, 47, "Class after change", "no"),
            Field("Sleepers", 47, 48, "Sleepers after change", "no"),
            Field("Reservations", 48, 49, "Reservations after change", "no"),
            Field("Connect Indicator", 49, 50, "Connect indicator", "no"),
            Field("Catering Code", 50, 54, "Catering after change", "no"),
            Field("Service Branding", 54, 58, "Branding after change", "no"),
            Field("Traction Class", 58, 62, "Traction class", "no"),
            Field("UIC Code", 62, 67, "UIC / Channel Tunnel", "no"),
            Field("Retail Service ID", 67, 75, "Retail service id after change", "no"),
            Field("Spare", 75, 80, "Unused", "no"),
        ),
        record_note="CR precedes the LI it modifies. Local parsers skip CR entirely.",
    ),
    "LT": RecordLayout(
        "LT",
        "Terminating Location",
        (
            Field("Record Identity", 0, 2, "Constant LT", "yes"),
            Field(
                "Location",
                2,
                10,
                "TIPLOC + suffix",
                "partial",
                "TIPLOC only (cols 3–9)",
                summarize_as="place names (TIPLOC codes)",
            ),
            Field(
                "Scheduled Arrival Time",
                10,
                15,
                "Working arrival",
                "partial",
                "Fallback when public arrival blank",
                summarize_as="train times",
            ),
            Field(
                "Public Arrival Time",
                15,
                19,
                "Advertised arrival; 0000 = none",
                "yes",
                summarize_as="train times",
            ),
            Field("Platform", 19, 22, "Planned platform", "no"),
            Field("Path", 22, 25, "Arrival path code", "no"),
            Field(
                "Activity",
                25,
                37,
                "Up to 6×2-char codes; first is TF",
                "no",
                "Parser hardcodes activity='destination'",
            ),
            Field("Spare", 37, 80, "Unused", "no"),
        ),
    ),
    "ZZ": RecordLayout(
        "ZZ",
        "Trailer",
        (
            Field("Record Identity", 0, 2, "Constant ZZ — end of file", "yes", "Stops the body scan"),
            Field("Spare", 2, 80, "Unused", "no"),
        ),
    ),
}


def slice_field(line: str, start: int, end: int) -> str:
    if len(line) < end:
        line = line.ljust(end, " ")
    return line[start:end]


def activity_tokens(raw: str) -> list[str]:
    padded = raw.ljust(12, " ")
    out: list[str] = []
    for i in range(0, 12, 2):
        tok = padded[i : i + 2]
        if tok.strip():
            out.append(tok)
    return out


def gloss_value(record: str, field_name: str, value: str) -> str:
    table = VALUE_GLOSS.get((record, field_name))
    if table is not None:
        if value in table:
            return table[value]
        if value.strip() == "" and "" in table:
            return table[""]
        return "unlisted code in this sample"
    if field_name == "Activity":
        parts = []
        for tok in activity_tokens(value):
            parts.append(f"{tok.strip() or repr(tok)}={ACTIVITY_GLOSS.get(tok, ACTIVITY_GLOSS.get(tok.strip(), '?'))}")
        return "; ".join(parts) if parts else "(blank)"
    if field_name in {"Days Run", "Assoc Days"}:
        labels = "MTWTFSS"
        days = "".join(labels[i] for i, ch in enumerate(value[:7]) if ch == "1")
        return f"runs {days or '(none)'}" if value.strip() else "(blank)"
    if not value.strip():
        return "(blank / unused in this row)"
    if field_name.endswith("Time") or "Time" in field_name or field_name.startswith("Public") or field_name.startswith("Scheduled"):
        return "clock time (HHMM, optional H half-minute on working times)"
    if "UID" in field_name or field_name in {"TIPLOC code", "Location", "Assoc Location", "New TIPLOC"}:
        return "identifier literal"
    if field_name in {"CRS Code"}:
        return "3-letter station CRS"
    if field_name in {"ATOC Code"}:
        return "Train Operating Company code"
    if field_name in {"TPS Description", "Description", "File Identity"}:
        return "free text"
    return "see field meaning"


def format_place_summary(label: str, distinct: int, nonblank: int, blank: int) -> str:
    return (
        f"- _{label}_ — literals not listed\n"
        f"- Distinct: **{distinct:,}**; non-blank rows: **{nonblank:,}**; blank: **{blank:,}**"
    )


def format_examples(
    counter: Counter[str],
    *,
    record: str,
    field_name: str,
    max_rows: int,
    list_all_below: int,
    summarize_as: str | None = None,
    nonblank: int = 0,
    row_total: int = 0,
) -> str:
    if summarize_as:
        distinct = len(counter)
        # blank key "" may be present
        blank = counter.get("", 0)
        if "" in counter and distinct:
            # distinct place values exclude the blank bucket when present
            place_distinct = distinct - (1 if "" in counter else 0)
        else:
            place_distinct = distinct
        return format_place_summary(
            summarize_as,
            place_distinct,
            nonblank,
            blank if blank else max(0, row_total - nonblank),
        )

    total_unique = len(counter)
    if total_unique == 0:
        return "_(no non-padding rows)_"

    def display(v: str) -> str:
        if v == "":
            return "`(blank)`"
        shown = v.replace(" ", "␣")
        return f"`{shown}`"

    items = counter.most_common(max_rows if total_unique > list_all_below else total_unique)
    lines: list[str] = []
    for value, count in items:
        meaning = gloss_value(record, field_name, value)
        lines.append(f"- {display(value)} × {count:,} — {meaning}")
    if total_unique > len(items):
        lines.append(f"- … and **{total_unique - len(items):,}** more distinct values")
    return "\n".join(lines)


def analyse(path: Path, max_examples: int, list_all_below: int) -> str:
    record_counts: Counter[str] = Counter()
    # field key -> Counter of raw (rstrip-preserving interior) values
    field_values: dict[tuple[str, str], Counter[str]] = defaultdict(Counter)
    # summarized fields (place names / train times): distinct set only, no literal dump
    place_distinct: dict[tuple[str, str], set[str]] = defaultdict(set)
    field_nonblank: Counter[tuple[str, str]] = Counter()
    unknown_records: Counter[str] = Counter()
    line_count = 0
    short_lines = 0

    with path.open("r", encoding="utf-8", errors="replace") as handle:
        for raw in handle:
            line_count += 1
            line = raw.rstrip("\r\n")
            if not line:
                continue
            if len(line) < 2:
                short_lines += 1
                continue
            code = line[:2]
            record_counts[code] += 1
            layout = LAYOUTS.get(code)
            if layout is None:
                unknown_records[code] += 1
                continue
            padded = line if len(line) >= 80 else line.ljust(80, " ")
            for field in layout.fields:
                raw_val = slice_field(padded, field.start, field.end)
                # Keep interior spaces; treat all-space as blank key ""
                key = "" if raw_val.strip() == "" else raw_val.rstrip("\r\n")
                if key:
                    field_nonblank[(code, field.name)] += 1
                if field.summarize_as:
                    if key:
                        place_distinct[(code, field.name)].add(key)
                    continue
                ctr = field_values[(code, field.name)]
                if field.high_cardinality and len(ctr) >= 5000 and key not in ctr:
                    # Still count via a sentinel bucket so unique estimate stays honest.
                    ctr["…(additional distinct values truncated)"] += 1
                else:
                    ctr[key] += 1

    lines_out: list[str] = []
    lines_out.append(f"# MCA field analysis — `{path.name}`")
    lines_out.append("")
    lines_out.append(f"- Source file: `{path}`")
    lines_out.append(f"- Lines read: {line_count:,}")
    if short_lines:
        lines_out.append(f"- Short (<2 char) lines skipped: {short_lines:,}")
    lines_out.append(
        "- Field positions follow **RSPS5046 P-04-02** (1-based CIF columns shown as `start–end`)."
    )
    lines_out.append(
        "- Parser column refers to `apps/local-timetable` consumers: "
        "`server/src/cif.ts`, `mcaLoadSteps.ts`, `headerGate.ts`, "
        "`lambda/schematic_process/mca_journeys.py`."
    )
    lines_out.append(
        "- Coded fields list observed distinct values (blank collapsed). "
        f"Full list when ≤{list_all_below} distinct; otherwise top {max_examples}."
    )
    lines_out.append(
        "- Place-name fields (TIPLOC / CRS / NLC / STANOX / location descriptions) "
        "and train-time fields are **not** listed — only labelled with distinct counts."
    )
    lines_out.append("")
    lines_out.append("## Record type counts")
    lines_out.append("")
    lines_out.append("| Record | Title | Count | Notes |")
    lines_out.append("| --- | --- | ---: | --- |")
    for code, count in record_counts.most_common():
        layout = LAYOUTS.get(code)
        title = layout.title if layout else "_(unknown)_"
        note = layout.record_note if layout else ""
        lines_out.append(f"| `{code}` | {title} | {count:,} | {note} |")
    if unknown_records:
        lines_out.append("")
        lines_out.append("Unknown record identities: " + ", ".join(f"`{k}`×{v}" for k, v in unknown_records.items()))

    order = ["HD", "TI", "TA", "TD", "AA", "BS", "BX", "LO", "CR", "LI", "LT", "ZZ"]
    seen_extra = [c for c in record_counts if c not in order]
    for code in order + seen_extra:
        if code not in record_counts:
            continue
        layout = LAYOUTS[code] if code in LAYOUTS else None
        if layout is None:
            continue
        lines_out.append("")
        lines_out.append(f"## `{code}` — {layout.title} ({record_counts[code]:,} rows)")
        if layout.record_note:
            lines_out.append("")
            lines_out.append(layout.record_note)
        lines_out.append("")
        lines_out.append(
            "| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |"
        )
        lines_out.append("| --- | --- | --- | --- | ---: | ---: | --- |")

        for field in layout.fields:
            cols = f"{field.start + 1}–{field.end}"
            nonblank = field_nonblank[(code, field.name)]
            use = field.parser_use
            use_cell = use if not field.parser_note else f"{use} — {field.parser_note}"
            if field.summarize_as:
                distinct = len(place_distinct[(code, field.name)])
                distinct_label = f"{distinct}"
                blank = record_counts[code] - nonblank
                preview = (
                    f"_{field.summarize_as}_ (not listed)<br>"
                    f"{distinct:,} distinct; {blank:,} blank"
                )
            else:
                ctr = field_values[(code, field.name)]
                distinct = len(ctr)
                truncated = ctr.get("…(additional distinct values truncated)", 0)
                if truncated:
                    distinct_label = f"{distinct - 1}+"
                else:
                    distinct_label = f"{distinct}"
                preview_parts: list[str] = []
                for value, count in ctr.most_common(8):
                    if value.startswith("…("):
                        continue
                    label = "`(blank)`" if value == "" else f"`{value.replace(' ', '␣')}`"
                    preview_parts.append(f"{label}×{count}")
                if distinct > 8:
                    preview_parts.append("…")
                preview = "<br>".join(preview_parts) if preview_parts else "—"
            meaning = field.meaning.replace("|", "\\|")
            use_cell = use_cell.replace("|", "\\|")
            lines_out.append(
                f"| {field.name} | {cols} | {meaning} | {use_cell} | {nonblank:,} | {distinct_label} | {preview} |"
            )

        lines_out.append("")
        lines_out.append(f"### `{code}` value detail")
        for field in layout.fields:
            nonblank = field_nonblank[(code, field.name)]
            # Skip pure spare-all-blank noise unless something interesting appears
            if field.name.startswith("Spare") or field.name == "Filler":
                if nonblank == 0:
                    continue
            lines_out.append("")
            lines_out.append(
                f"#### {field.name} (cols {field.start + 1}–{field.end}) — parser: **{field.parser_use}**"
            )
            if field.parser_note:
                lines_out.append("")
                lines_out.append(f"Parser note: {field.parser_note}")
            lines_out.append("")
            if field.summarize_as:
                distinct = len(place_distinct[(code, field.name)])
                blank = record_counts[code] - nonblank
                lines_out.append(
                    format_place_summary(field.summarize_as, distinct, nonblank, blank)
                )
            else:
                ctr = field_values[(code, field.name)]
                lines_out.append(
                    format_examples(
                        ctr,
                        record=code,
                        field_name=field.name,
                        max_rows=max_examples,
                        list_all_below=list_all_below,
                        nonblank=nonblank,
                        row_total=record_counts[code],
                    )
                )

    lines_out.append("")
    lines_out.append("## Parser coverage summary")
    lines_out.append("")
    lines_out.append(
        "| Use | Meaning |"
    )
    lines_out.append("| --- | --- |")
    lines_out.append("| yes | Field value is read and affects stored journeys / tipCrs / header gate |")
    lines_out.append("| partial | Record handled, but only part of the field (or a fallback path) is used |")
    lines_out.append("| no | Present in the feed; ignored by current parsers |")
    lines_out.append("")
    yes = partial = no = 0
    for code, layout in LAYOUTS.items():
        if code not in record_counts:
            continue
        for field in layout.fields:
            if field.parser_use == "yes":
                yes += 1
            elif field.parser_use == "partial":
                partial += 1
            else:
                no += 1
    lines_out.append(
        f"In this file’s record types: **{yes}** used, **{partial}** partial, **{no}** unused fields."
    )
    lines_out.append("")
    return "\n".join(lines_out) + "\n"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "mca",
        type=Path,
        help="Path to an MCA .txt file",
    )
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        default=None,
        help="Markdown output path (default: <mca-stem>-field-analysis.md beside the MCA)",
    )
    parser.add_argument(
        "--max-examples",
        type=int,
        default=40,
        help="Max distinct values listed per high-cardinality field (default 40)",
    )
    parser.add_argument(
        "--list-all-below",
        type=int,
        default=60,
        help="List every distinct value when unique count is ≤ this (default 60)",
    )
    args = parser.parse_args(argv)
    mca = args.mca.expanduser().resolve()
    if not mca.is_file():
        print(f"MCA not found: {mca}", file=sys.stderr)
        return 1
    out = args.output
    if out is None:
        out = mca.with_name(f"{mca.stem}-field-analysis.md")
    else:
        out = out.expanduser().resolve()

    print(f"Analysing {mca} …", file=sys.stderr)
    md = analyse(mca, max_examples=args.max_examples, list_all_below=args.list_all_below)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(md, encoding="utf-8")
    print(f"Wrote {out}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

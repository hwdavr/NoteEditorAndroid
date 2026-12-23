#!/usr/bin/env python3
"""Writes the blank fonts that shape the note editor's lines.

Two reserve room for an inline formula: each maps U+202F to an empty glyph, one reaching one em above the baseline
and nothing below, the other one em below and nothing above, so a placeholder pair sizes a line's two halves
separately. Two more are line struts: as a typeface's first font, with the system font behind it for every character,
each gives a line of 14 pt text its spacing (4 pt in the editor, 7 pt on the recovery views, as on iOS). Run from the
app root.
"""
import struct
from pathlib import Path


def checksum(data):
    data += bytes(-len(data) % 4)
    return sum(struct.unpack(f">{len(data) // 4}I", data)) & 0xFFFFFFFF


def cmap(code_point):
    segments = [(code_point, 1), (0xFFFF, 0)]
    count = len(segments)
    table = struct.pack(">7H", 4, 16 + 8 * count, 0, count * 2, 4, 1, count * 2 - 4)
    table += b"".join(struct.pack(">H", code) for code, _ in segments) + bytes(2)
    table += b"".join(struct.pack(">H", code) for code, _ in segments)
    table += b"".join(struct.pack(">H", (glyph - code) & 0xFFFF) for code, glyph in segments)
    table += bytes(2 * count)
    return struct.pack(">HHHHI", 0, 1, 3, 1, 12) + table


def names(family):
    data, records = b"", b""
    for name_id, text in ((1, family), (2, "Regular"), (4, family), (6, family)):
        encoded = text.encode("utf-16-be")
        records += struct.pack(">6H", 3, 1, 0x409, name_id, len(encoded), len(data))
        data += encoded
    return struct.pack(">3H", 0, 4, 6 + len(records)) + records + data


def box():
    """The outline a line strut draws for a character that no font has, as the system font does."""
    outer = [(50, 0), (50, 700), (450, 700), (450, 0)]
    inner = [(100, 50), (400, 50), (400, 650), (100, 650)]
    points = outer + inner
    steps = [[point[axis] - (points[i - 1][axis] if i else 0) for i, point in enumerate(points)] for axis in (0, 1)]
    glyph = struct.pack(">5h3H", 2, 50, 0, 450, 700, 3, 7, 0) + bytes([1] * len(points))
    glyph += b"".join(struct.pack(f">{len(points)}h", *axis) for axis in steps)
    return glyph + bytes(-len(glyph) % 4)


def font(family, ascent, descent, advance, code_point=0x202F, missing=None):
    outline = missing or b""
    glyphs = [(500, 50) if missing else (advance, 0), (advance, 0)]
    tables = {
        "head": struct.pack(">IIIIHHqqhhhhHHhhh", 0x00010000, 0, 0, 0x5F0F3CF5, 3, 1000, 0, 0,
                            0, descent, max(advance, 450), max(ascent, 700 if missing else 0), 0, 8, 2, 0, 0),
        "hhea": struct.pack(">IhhhHhhhhhh4hhH", 0x00010000, ascent, descent, 0, max(advance, 500), 0, 0, max(advance, 450),
                            1, 0, 0, 0, 0, 0, 0, 0, 2),
        "maxp": struct.pack(">IH13H", 0x00010000, 2, 8 if missing else 0, 2 if missing else 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0),
        "OS/2": struct.pack(">HhHHHhhhhhhhhhhh10sIIII4sHHHhhhHHIIhhHHH", 4, advance, 400, 5, 0,
                            500, 500, 0, 0, 500, 500, 0, 0, 50, 250, 0, bytes(10), 0, 0, 0, 0, b"NOTE",
                            0x40 | 0x80, code_point, code_point, ascent, descent, 0, ascent, -descent, 0, 0,
                            0, 0, 0, code_point, 0),
        "hmtx": b"".join(struct.pack(">Hh", width, left) for width, left in glyphs),
        "cmap": cmap(code_point),
        "loca": struct.pack(">3H", 0, len(outline) // 2, len(outline) // 2),
        "glyf": outline or bytes(4),
        "name": names(family),
        # The underline is drawn as the first font says, here as the system font does.
        "post": struct.pack(">IIhhIIIII", 0x00030000, 0, -73, 49, 0, 0, 0, 0, 0),
    }
    entries = sorted(tables.items())
    selector = len(entries).bit_length() - 1
    header = struct.pack(">IHHHH", 0x00010000, len(entries), 16 << selector, selector,
                         len(entries) * 16 - (16 << selector))
    offset, body = 12 + 16 * len(entries), b""
    for tag, table in entries:
        header += struct.pack(">4sIII", tag.encode(), checksum(table), offset + len(body), len(table))
        body += table + bytes(-len(table) % 4)
    return header + body


def main():
    folder = Path("app/src/main/res/font")
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "formula_spacer_above.ttf").write_bytes(font("FormulaSpacerAbove", 1000, 0, 1000))
    (folder / "formula_spacer_below.ttf").write_bytes(font("FormulaSpacerBelow", 0, -1000, 0))
    for spacing in (4, 7):
        # The system font's own reach is 0.92 em above and 0.23 em below; the strut's one glyph is a private use
        # character no text holds, so every character is drawn by the system font behind it.
        descent = -round(230 + spacing / 14 * 1000)
        data = font(f"LineStrut{spacing}", 920, descent, 0, code_point=0xE000, missing=box())
        (folder / f"line_strut_{spacing}.ttf").write_bytes(data)


if __name__ == "__main__":
    main()

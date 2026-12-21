"""Writes the generated GEDCOM fixtures next to this script.

three-generations.ged is written by hand and is not touched here.
Run from anywhere: python3 make_fixtures.py
"""

import pathlib
import unicodedata

HERE = pathlib.Path(__file__).resolve().parent

# The same people in every character set. Windows-1252 cannot hold the last two.
NAMES = [
    "Nicolò /Russo/",
    "José /Peña/",
    "François /Lefèvre/",
    "Jürgen /Strauß/",
    "Łucja /Kałęcka/",
    "Thị /Ngộ/",
]
WINDOWS_1252_NAMES = NAMES[:4]


def names_file(charset, names):
    lines = ["0 HEAD", "1 GEDC", "2 VERS 5.5.1", "2 FORM LINEAGE-LINKED", f"1 CHAR {charset}"]
    for number, name in enumerate(names, start=1):
        lines += [f"0 @I{number}@ INDI", f"1 NAME {name}"]
    lines.append("0 TRLR")
    return "\n".join(lines) + "\n"


# ANSEL writes a combining mark before the letter it modifies.
ANSEL_MARKS = {
    "\u0300": 0xE1,  # grave
    "\u0301": 0xE2,  # acute
    "\u0302": 0xE3,  # circumflex
    "\u0303": 0xE4,  # tilde
    "\u0308": 0xE8,  # diaeresis
    "\u0323": 0xF2,  # dot below
    "\u0327": 0xF0,  # cedilla
    "\u0328": 0xF1,  # ogonek
}
ANSEL_LETTERS = {"Ł": 0xA1, "ł": 0xB1, "ß": 0xCF}


def ansel(text):
    out = bytearray()
    for char in text:
        if ord(char) < 0x80:
            out.append(ord(char))
            continue
        if char in ANSEL_LETTERS:
            out.append(ANSEL_LETTERS[char])
            continue
        base, *marks = unicodedata.normalize("NFD", char)
        out.extend(ANSEL_MARKS[mark] for mark in marks)
        out.append(ord(base))
    return bytes(out)


MESSY = [
    "0 HEAD",
    "1 GEDC",
    "2 VERS 5.5",
    "1 CHAR UTF-8",
    "0 @I1@ INDI",
    "1 NAME Pietro /Greco/",
    "1 SEX X",
    "1 BIRT",
    "2 DATE 31 FEB 1900",
    "1 DEAT",
    "2 DATE INT 1960 (from the gravestone)",
    "   1 OCCU Fisherman",
    "1 NOTE @N9@",
    "1 FAMS @F1@",
    "this line is not GEDCOM",
    "0 @I2@ INDI",
    "1 name Teresa /Greco/",
    "1 FAMS @F1@",
    "1 FAMC @F9@",
    "0 @I2@ INDI",
    "1 NAME Duplicate /Record/",
    "0 INDI",
    "1 NAME Without /Xref/",
    "0 @I3@ INDI",
    "1 NAME Marco /Greco/",
    "1 FAMC @F1@",
    "0 @I4@ INDI",
    "1 NAME Elena /Greco/",
    "3 NOTE skips a level",
    "0 @I5@ INDI",
    "1 NAME Loop /One/",
    "0 @I6@ INDI",
    "1 NAME Loop /Two/",
    "0 @F1@ FAM",
    "1 HUSB @I1@",
    "1 WIFE @I2@",
    "1 HUSB @I4@",
    "1 CHIL @I99@",
    "1 CHIL @I1@",
    "0 @F2@ FAM",
    "1 HUSB @I5@",
    "1 CHIL @I6@",
    "0 @F3@ FAM",
    "1 HUSB @I6@",
    "1 CHIL @I5@",
    "0 @F4@ FAM",
    "1 MARR",
    "2 DATE 1900",
]


def main():
    (HERE / "names-utf8.ged").write_bytes(names_file("UTF-8", NAMES).encode("utf-8"))
    (HERE / "names-utf16.ged").write_bytes(b"\xff\xfe" + names_file("UNICODE", NAMES).encode("utf-16-le"))
    (HERE / "names-windows1252.ged").write_bytes(names_file("ANSI", WINDOWS_1252_NAMES).encode("cp1252"))
    (HERE / "names-ansel.ged").write_bytes(ansel(names_file("ANSEL", NAMES)))
    # Windows line endings, no TRLR: the file looks cut off.
    (HERE / "messy.ged").write_bytes(("\r\n".join(MESSY) + "\r\n").encode("utf-8"))


if __name__ == "__main__":
    main()

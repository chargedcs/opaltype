#!/usr/bin/env python3
# SPDX-License-Identifier: Unlicense
"""Build deterministically ordered Android assets from the upstream data in work/data."""
import gzip
import hashlib
import json
from pathlib import Path
import re
import tarfile
import unicodedata
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
source = root / "work/data"
assets = root / "app/src/main/assets"
licenses = assets / "licenses"
ns = {"t": "http://www.tei-c.org/ns/1.0"}

def lines(filename, data):
    (assets / filename).write_bytes(gzip.compress(
        ("\n".join(data) + "\n").encode(), mtime=0
    ))

def words(filename):
    for line in (source / filename).read_text(encoding="utf-8-sig").splitlines()[1:]:
        word = unicodedata.normalize("NFC", line.split("/", 1)[0].split("\t", 1)[0].strip().lower())
        if re.fullmatch(r"[^\W\d_]+(?:['’-][^\W\d_]+)*", word):
            yield word.replace("’", "'")

def lexicon(lang, names, regional):
    spellings = set(words(names))
    frequencies = (line.rsplit(" ", 1)[0] for line in
                   (source / f"{lang}.freq").read_text().splitlines())
    ranked = list(dict.fromkeys([*regional, *(w for w in frequencies if w in spellings)]))
    ranked += sorted(spellings.difference(ranked))
    lines(f"{lang}.pack", ranked)

def freedict(metadata, pair, version):
    upstream = next(d for d in metadata if d["name"] == pair and d["edition"] == version)
    release = next(r for r in upstream["releases"] if r["platform"] == "src")
    archive = source / f"{pair}.tar.xz"
    if hashlib.sha512(archive.read_bytes()).hexdigest() != release["checksum"]:
        raise ValueError(f"FreeDict checksum mismatch for {pair}")
    with tarfile.open(archive) as upstream_archive:
        original = upstream_archive.extractfile(f"{pair}/{pair}.tei").read()
        shutil_source = root / "docs/sources" / f"{pair}-{version}.tar.xz"
        shutil_source.parent.mkdir(parents=True, exist_ok=True)
        shutil_source.write_bytes(archive.read_bytes())
        (licenses / f"{pair}-GPL.txt").write_bytes(upstream_archive.extractfile(f"{pair}/COPYING").read())
    document = ET.fromstring(original)
    entries = []
    for entry in document.findall(".//t:entry", ns):
        for orth in entry.findall("t:form/t:orth", ns):
            headword = " ".join("".join(orth.itertext()).split())
            if not headword:
                continue
            for sense in entry.findall("t:sense", ns):
                label = " ".join(sense.findtext("t:gramGrp/t:pos", default="", namespaces=ns).split())
                translations = [" ".join("".join(q.itertext()).split()) for q in
                                sense.findall("t:cit[@type='trans']/t:quote", ns)]
                for translation in dict.fromkeys(filter(None, translations)):
                    entries.append(f"{headword}\t{label}\t{translation}")
    if len(entries) < 8000:
        raise ValueError(f"Too few translations for {pair}: {len(entries)}")
    lines(f"{pair}.pack", sorted(set(entries), key=lambda entry: (entry.casefold(), entry)))

def emojis():
    category = ""
    rows = []
    for line in (source / "emoji-test.txt").read_text().splitlines():
        if line.startswith("# group: "):
            category = line[9:]
        if not re.search(r";\s+fully-qualified\b", line):
            continue
        codepoints, remainder = line.split(";", 1)
        symbol = "".join(chr(int(cp, 16)) for cp in codepoints.split())
        name = re.split(r" E[\d.]+ ", remainder, maxsplit=1)[-1]
        rows.append(f"{category}\t{symbol}\t{name}")
    if not any(row.endswith("\tflag: Canada") for row in rows):
        raise ValueError("Missing Canadian flag in Unicode input")
    lines("emoji.pack", rows)

licenses.mkdir(parents=True, exist_ok=True)
lexicon("en", "en-CA.dic", "colour favour favourite neighbour centre metre theatre cheque grey behaviour honour labour travelled cancelled".split())
lexicon("fr", "fr.dic", "bonjour merci québec montréal dépanneur courriel clavardage fin de semaine magasiner débarbouillette".split())
metadata = json.loads((source / "freedict.json").read_text())
freedict(metadata, "eng-fra", "0.1.6")
freedict(metadata, "fra-eng", "0.4.1")
emojis()

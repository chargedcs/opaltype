#!/usr/bin/env python3
# SPDX-License-Identifier: Unlicense
"""Build deterministically ordered Android assets from the upstream data in work/data."""
import gzip
import hashlib
import json
from pathlib import Path
import re
import subprocess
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

def lexicon(lang, dictionary, regional):
    spellings = set(words(f"{dictionary}.dic"))
    frequencies = [line.rsplit(" ", 1)[0] for line in
                   (source / f"{lang}.freq").read_text().splitlines()]
    candidates = [w for w in frequencies if re.fullmatch(r"[^\W\d_]+", w)]
    rejected = set(subprocess.run(
        ["hunspell", "-w", "-i", "UTF-8", "--no-default-personal", "-d", str(source / dictionary)],
        input="\n".join(candidates) + "\n", encoding="utf-8", capture_output=True, check=True
    ).stdout.splitlines())
    spellings.update(w for w in candidates if w not in rejected)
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

def bangla():
    with gzip.open(root / "docs/sources/dakshina-bn-train.tsv.gz", "rt", encoding="utf-8") as training:
        pairs = {}
        for line in training:
            native, latin, votes = line.rstrip("\n").split("\t")
            native = unicodedata.normalize("NFC", native)
            latin = latin.casefold()
            if not re.fullmatch("[a-z]{1,40}", latin) or not native:
                continue
            if not all(0x0980 <= ord(letter) <= 0x09FF and
                       unicodedata.category(letter)[0] in "LM" for letter in native):
                continue
            pairs[latin, native] = max(int(votes), pairs.get((latin, native), 0))
    if len(pairs) < 50_000:
        raise ValueError(f"Incomplete Dakshina Bangla lexicon: {len(pairs)}")
    ranked = sorted(pairs, key=lambda pair: (-pairs[pair], pair))
    rows = []
    limits = {}
    for latin, native in ranked:
        listed = limits.get(latin, 0)
        if listed == 2:
            continue
        limits[latin] = listed + 1
        rows.append(f"{latin}\t{native}")
    lines("bangla.pack", rows)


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
lexicon("en", "en-CA", "colour favour favourite neighbour centre metre theatre cheque grey behaviour honour labour travelled cancelled".split())
lexicon("fr", "fr", "bonjour merci québec montréal dépanneur courriel clavardage fin de semaine magasiner débarbouillette".split())
metadata = json.loads((source / "freedict.json").read_text())
freedict(metadata, "eng-fra", "0.1.6")
freedict(metadata, "fra-eng", "0.4.1")
emojis()
bangla()

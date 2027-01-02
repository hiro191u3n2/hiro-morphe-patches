#!/usr/bin/env python3
"""Deterministic end-to-end cases. Pass only column 3 to the IME."""
import random
import sys
from pathlib import Path

KANA = {}
for group, syllables in (
    ("あいうえお", "a i u e o"), ("かきくけこ", "ka ki ku ke ko"),
    ("がぎぐげご", "ga gi gu ge go"), ("さしすせそ", "sa shi su se so"),
    ("ざじずぜぞ", "za ji zu ze zo"), ("たちつてと", "ta chi tsu te to"),
    ("だぢづでど", "da di du de do"), ("なにぬねの", "na ni nu ne no"),
    ("はひふへほ", "ha hi fu he ho"), ("ばびぶべぼ", "ba bi bu be bo"),
    ("ぱぴぷぺぽ", "pa pi pu pe po"), ("まみむめも", "ma mi mu me mo"),
    ("やゆよ", "ya yu yo"), ("らりるれろ", "ra ri ru re ro"),
    ("わをんー", "wa wo n -"),
):
    KANA.update(zip(group, syllables.split()))
for kana, head in zip("きぎしじちにひびぴみり", "ky gy sh j ch ny hy by py my ry".split()):
    for small, vowel in zip("ゃゅょ", "auo"):
        KANA[kana + small] = head + vowel


def romaji(kana):
    i = 0
    pieces = []
    while i < len(kana):
        double = kana[i] == "っ"
        i += int(double)
        token = kana[i:i + 2]
        if token not in KANA:
            token = kana[i]
        key = KANA[token]
        i += len(token)
        if key == "n" and i < len(kana) and kana[i] in "あいうえおやゆよ":
            key = "nn"
        pieces.append((key[0] if double else "") + key)
    return "".join(pieces)


def distance(a, b):
    # Unit-cost insertion, deletion, substitution and adjacent transposition.
    prev2, prev = None, list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        row = [i]
        for j, y in enumerate(b, 1):
            cost = min(row[-1] + 1, prev[j] + 1, prev[j-1] + (x != y))
            if i >= 2 and j >= 2 and x == b[j-2] and y == a[i-2]:
                cost = min(cost, prev2[j-2] + 1)
            row.append(cost)
        prev2, prev = prev, row
    return prev[-1]


NEIGHBORS = {}
for row in ("qwertyuiop", "asdfghjkl", "zxcvbnm"):
    for i, k in enumerate(row):
        NEIGHBORS[k] = row[max(0, i-1):i] + row[i+1:i+2]


def mutate(s, edits, rng, used):
    for attempt in range(500):
        places = rng.sample(range(1, len(s) - 2), len(edits))
        if any(abs(a - b) < 3 for i, a in enumerate(places) for b in places[:i]):
            continue
        out = s
        for i, op in sorted(zip(places, edits), reverse=True):
            k = s[i]
            if k not in NEIGHBORS or (op == 4 and s[i+1] in (k, "-")):
                break
            replacement = {1: rng.choice(NEIGHBORS[k]), 2: "", 3: k*2, 4: s[i+1] + k}[op]
            out = out[:i] + replacement + out[i + 1 + (op == 4):]
        else:
            if out not in used and distance(s, out) == len(edits):
                return out
    raise ValueError(("no non-overlapping typo placement", s, edits))


def cases(s, index):
    rng = random.Random(2167000 + index)
    out = [s] + [None] * 6 + [s[:-1], s[:-2], s[:-3]]
    for condition in range(1, 7):
        ops = [condition] if condition <= 4 else rng.sample([1, 2, 3, 4], condition - 3)
        out[condition] = mutate(s, ops, rng, out)
    if len(set(out)) != 10:
        raise ValueError("duplicate condition for " + s)
    return out


def main():
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).with_name("holdout.tsv")
    seen = set()
    for i, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        category, kana, expected = line.split("\t")
        keys = romaji(kana)
        if not category or not expected or keys in seen:
            raise ValueError(("empty or duplicate row", i))
        seen.add(keys)
        for c, typed in enumerate(cases(keys, i)):
            print(i, c, typed, expected, keys, sep="\t")


if __name__ == "__main__":
    main()

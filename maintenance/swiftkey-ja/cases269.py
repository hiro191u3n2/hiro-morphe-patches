#!/usr/bin/env python3
"""python3 cases269.py SOURCE.tsv KEYS.txt GOLD.tsv

The predictor receives only KEYS.txt, in the generated order. Keep the source
and scoring file outside its process. Reset composition and temporary state
between lines. Ten rows from one sentence are correlated evaluation units.
"""
from collections import Counter
from pathlib import Path
import random
import sys
import unicodedata

SEED = 2169000
KANA = {}
for letters, roman in (
    ("あいうえお", "a i u e o"), ("かきくけこ", "ka ki ku ke ko"),
    ("がぎぐげご", "ga gi gu ge go"), ("さしすせそ", "sa shi su se so"),
    ("ざじずぜぞ", "za ji zu ze zo"), ("たちつてと", "ta chi tsu te to"),
    ("だぢづでど", "da di du de do"), ("なにぬねの", "na ni nu ne no"),
    ("はひふへほ", "ha hi fu he ho"), ("ばびぶべぼ", "ba bi bu be bo"),
    ("ぱぴぷぺぽ", "pa pi pu pe po"), ("まみむめも", "ma mi mu me mo"),
    ("やゆよ", "ya yu yo"), ("らりるれろ", "ra ri ru re ro"),
    ("わをんー", "wa wo n -"), ("ぁぃぅぇぉ", "xa xi xu xe xo"),
    ("ゃゅょっゎゔ", "xya xyu xyo xtu xwa vu"),
):
    KANA.update(zip(letters, roman.split()))
for c, stem in zip("きぎしじちにひびぴみり", "ky gy sh j ch ny hy by py my ry".split()):
    for small, vowel in zip("ゃゅょ", "auo"):
        KANA[c + small] = stem + vowel
KANA.update({"ふぁ":"fa", "ふぃ":"fi", "ふぇ":"fe", "ふぉ":"fo",
             "しぇ":"she", "じぇ":"je", "ちぇ":"che", "うぃ":"wi",
             "うぇ":"we", "てぃ":"thi", "でぃ":"dhi", "とぅ":"twu",
             "どぅ":"dwu", "ゔぁ":"va", "ゔぃ":"vi", "ゔぇ":"ve", "ゔぉ":"vo"})


def romaji(kana):
    parts = []
    i = 0
    while i < len(kana):
        double = (kana[i] == "っ" and i + 1 < len(kana)
                  and kana[i + 1] not in "あいうえおんーっ")
        i += int(double)
        token = kana[i:i + 2]
        if token not in KANA:
            token = kana[i]
        if token not in KANA:
            raise ValueError("unmapped kana at character %d" % (i + 1))
        i += len(token)
        key = KANA[token]
        if key == "n" and i < len(kana) and kana[i] in "あいうえおやゆよ":
            key = "nn"
        parts.append((key[0] if double else "") + key)
    return "".join(parts)


def distance(a, b):
    """Unit-cost Damerau-Levenshtein, including adjacent transpositions."""
    if a == b:
        return 0
    m, n = len(a), len(b)
    cap = m + n
    d = [[0] * (n + 2) for _ in range(m + 2)]
    d[0][0] = cap
    for i in range(m + 1):
        d[i + 1][0], d[i + 1][1] = cap, i
    for j in range(n + 1):
        d[0][j + 1], d[1][j + 1] = cap, j
    last = {}
    for i, x in enumerate(a, 1):
        hit = 0
        for j, y in enumerate(b, 1):
            i0, j0 = last.get(y, 0), hit
            if x == y:
                hit = j
            d[i + 1][j + 1] = min(d[i][j] + int(x != y),
                                   d[i + 1][j] + 1, d[i][j + 1] + 1,
                                   d[i0][j0] + i - i0 + j - j0 - 1)
        last[x] = i
    return d[m + 1][n + 1]


# QWERTY key centers in quarter-key units. No hidden keyboard coordinates.
XY = {k: (4 * i + offset, j)
      for j, (row, offset) in enumerate((("qwertyuiop", 0), ("asdfghjkl", 1), ("zxcvbnm", 3)))
      for i, k in enumerate(row)}
NEAR = {k: [q for q, (u, v) in XY.items()
            if q != k and abs(u - x) <= 4 and abs(v - y) <= 1]
        for k, (x, y) in XY.items()}


def mutate(s, kind, rng, used, stats, index):
    # 1 neighboring substitution, 2 deletion, 3 duplicate, 4 swap.
    count = max(1, kind - 3)
    for attempt in range(300):
        group = (index + kind) % 4
        together = count > 1 and group in (0, 1)
        if count == 1:
            ops = [kind]
        elif attempt >= 100:
            # A short or repetitive reading may rule out the preferred mix.
            ops = [3] * count
            together = False
        elif group == 0:
            ops = [rng.choice((1, 2, 3))] * count
        elif group == 2:
            ops = [rng.choice((1, 2, 3, 4))] * count
        else:
            ops = rng.sample((1, 2, 3, 4), count)
        widths = [1 + int(op == 4) for op in ops]
        if sum(widths) > len(s):
            continue
        if together:
            start = rng.randrange(len(s) - sum(widths) + 1)
            pos = [start + sum(widths[:i]) for i in range(count)]
        else:
            pos = sorted(rng.sample(range(len(s)), count))
        if any(p + w > end for p, w, end in zip(pos, widths, pos[1:] + [len(s)])):
            continue
        out = s
        diagonal = False
        for p, op in reversed(list(zip(pos, ops))):
            c = s[p]
            if op == 1:
                choices = NEAR.get(c, [])
                if not choices:
                    break
                if count == 1:
                    subset = [q for q in choices if (XY[c][1] != XY[q][1]) == bool(index % 2)]
                    choices = subset or choices
                new = rng.choice(choices)
                diagonal |= XY[c][1] != XY[new][1]
            elif op == 2:
                new = ""
            elif op == 3:
                new = c + c
            else:
                if c == s[p + 1]:
                    break
                new = s[p + 1] + c
            out = out[:p] + new + out[p + 1 + int(op == 4):]
        else:
            if out in used or distance(s, out) != count:
                continue
            if count == 1 and kind == 1:
                stats["diagonal" if diagonal else "horizontal"] += 1
            if count > 1:
                if len(set(ops)) == 1:
                    stats["same_type_%d" % count] += 1
                if all(pos[j] + widths[j] == pos[j+1] for j in range(count-1)):
                    stats["consecutive_%d" % count] += 1
            return out
    raise ValueError("cannot generate distinct verified condition %d" % kind)


def cases(keys, index, stats):
    if len(keys) < 4 or len(set(keys)) == 1:
        raise ValueError("need >=4 keys with an unequal pair for 10 nonempty conditions")
    rng = random.Random(SEED + index)
    outputs = [keys] + [None] * 6 + [keys[:-1], keys[:-2], keys[:-3]]
    for k in range(1, 7):
        outputs[k] = mutate(keys, k, rng, outputs, stats, index)
    if len(set(outputs)) != 10:
        raise ValueError("duplicated condition")
    for typed, expected in zip(outputs, (0, 1, 1, 1, 1, 2, 3, 1, 2, 3)):
        if distance(keys, typed) != expected:
            raise ValueError("unverified input distance")
    return outputs


def main():
    if len(sys.argv) != 4:
        raise SystemExit("usage: python3 cases269.py SOURCE.tsv KEYS.txt GOLD.tsv")
    source, inputs, gold = map(Path, sys.argv[1:])
    paths = [source, inputs, gold]
    for i, path in enumerate(paths):
        for other in paths[:i]:
            if path.resolve() == other.resolve() or (path.exists() and other.exists() and path.samefile(other)):
                raise SystemExit("source, input and scoring paths must be distinct")
    groups, stats = Counter(), Counter()
    records = []
    for ident, line in enumerate(source.read_text(encoding="utf-8-sig").splitlines(), 1):
        fields = line.split("\t")
        if len(fields) != 3 or not all(f.strip() for f in fields):
            raise SystemExit("line %d needs 3 nonempty TSV fields" % ident)
        _, reading, target = fields
        try:
            keys = romaji(unicodedata.normalize("NFC", reading.strip()))
            variants = cases(keys, ident, stats)
        except ValueError as exc:
            raise SystemExit("source line %d: %s" % (ident, exc)) from exc
        groups[keys] += 1
        for kind, typed in enumerate(variants):
            records.append((ident, kind, typed, target, keys))
    if not records:
        raise SystemExit("empty input")
    random.Random(SEED).shuffle(records)
    with inputs.open("w", encoding="ascii", newline="\n") as key_out, \
            gold.open("w", encoding="utf-8", newline="\n") as score_out:
        for record in records:
            key_out.write(record[2] + "\n")
            score_out.write("\t".join(map(str, record)) + "\n")
    print("sentences=%d conditions=%d duplicate_reading_groups=%d duplicate_rows_retained=%d"
          % (sum(groups.values()), len(records), sum(n > 1 for n in groups.values()),
             sum(groups.values()) - len(groups)), file=sys.stderr)
    print("verified distances; seed=%d" % SEED, sorted(stats.items()), file=sys.stderr)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""The order of mixed Persian and Latin text (D-34): fixtures/bidi/cases.jsonl and the Blood tests made from it.

    tools/bidi_data.py tests       Blood tests, one for each case; tools/check adds them to its copy
    tools/bidi_data.py generate    write the fixture again, after comparing many random texts; needs libicuuc

`generate` is the reference. ICU is the library that Android itself orders text with. For each text and each way to break
it into lines, two results are compared:

  wanted  the paragraph is resolved once and then cut into lines, as android.widget.TextView does it
  shown   every line is resolved alone from its first strong letter, as Canvas.drawText does it for one line of Blood

They have to be equal when the text went through `shown()`, which core/ui/bidi.blood repeats. The places where a line may
start are those of vendor/blood/pkg/ui/text/soft_breaks.blood. Not covered: a word that is wider than a whole line, which
Blood cuts at any letter, and links with an "@".
"""
import ctypes
import ctypes.util
import json
import random
import sys
import unicodedata
from pathlib import Path

FILE = Path(__file__).resolve().parent.parent / "fixtures/bidi/cases.jsonl"
RLM, LRM, ALM, LRE, RLE, PDF = "\u200f\u200e\u061c\u202a\u202b\u202c"
MARKS = set(RLM + LRM + ALM + LRE + RLE + PDF)
ISOLATES = {"\u2066": 0, "\u2067": 1, "\u2068": None}
PDI = "\u2069"
ISOLATING = set(ISOLATES) | {PDI}
EMBEDDING = set("\u202a\u202b\u202c\u202d\u202e")
# Nothing of these is seen, so their place does not count.
UNSEEN = MARKS | ISOLATING | EMBEDDING | {"\u200b", "\u200c", "\u200d", "\ufeff"}
MOST = 125
kind = unicodedata.bidirectional


# --- The algorithm. core/ui/bidi.blood is the same in Blood.

def soft(s, i):
    """Blood may start a line at i, inside a word."""
    left, right = s[i - 1], s[i]
    if left == "?":
        return True
    if left != "/":
        return False
    if "0" <= right <= "9" and i >= 2 and "0" <= s[i - 2] <= "9":
        return False
    return right not in "/.,?!)]"


def part(s, i):
    """The same, but never inside of a number such as 3/4: a mark there would turn its two halves round."""
    return soft(s, i) and not (i >= 2 and kind(s[i]) in ("EN", "AN") and kind(s[i - 2]) in ("EN", "AN"))


def first(s):
    depth = 0
    for c in s:
        if c in ISOLATES:
            depth += 1
        elif c == PDI:
            depth = max(0, depth - 1)
        elif depth == 0 and kind(c) in ("L", "R", "AL"):
            return 0 if kind(c) == "L" else 1
    return 0


def resolve(icu, s, base):
    """Characters without isolates, their levels, and 1 where an isolate starts or 2 behind one. None: cannot be told."""
    if any(c in EMBEDDING for c in s):
        return None
    outer, spans, i = "", [], 0
    while i < len(s):
        c = s[i]
        if c == PDI:
            return None
        if c in ISOLATES:
            j = s.find(PDI, i)
            inside = s[i + 1:j]
            if j < 0 or any(k in ISOLATES for k in inside):
                return None
            own = ISOLATES[c]
            own = first(inside) if own is None else own
            levels = icu.levels(inside, own)
            if own != base:
                if own == 0:
                    if 1 in levels:
                        return None
                    levels = [2] * len(inside)
                elif any(kind(k) == "L" for k in inside):
                    return None
            spans.append((inside, levels))
            outer += "\ufffc"
            i = j + 1
        else:
            outer += c
            i += 1
    chars, levels, edges, behind, at = [], [], [], 0, 0
    for c, level in zip(outer, icu.levels(outer, base)):
        if c == "\ufffc" and at < len(spans):
            if level != base:
                return None
            for n, (k, own) in enumerate(zip(*spans[at])):
                chars.append(k)
                levels.append(own)
                edges.append(1 if n == 0 else 0)
            at += 1
            behind = 2
        else:
            chars.append(c)
            levels.append(level)
            edges.append(behind)
            behind = 0
    return chars, levels, edges


def shown(icu, s, base):
    """The text with marks. Every word that can start a line says the direction of the paragraph first, and every run of the
    other direction is embedded again at each such word, so that the rest of it stands right without the line above."""
    got = resolve(icu, s, base)
    if got is None or (base == 0 and not any("\u0590" <= c <= "\u08ff" or "\ufb00" <= c <= "\ufeff" for c in s)):
        return s
    s, levels, edges = got
    out, rtl, opened, arabic, kept = [], base == 1, 0, False, False
    own, opposite = (RLM, LRE) if rtl else (LRM, RLE)
    for i, c in enumerate(s):
        other = levels[i] != base
        start = c != " " and (i == 0 or s[i - 1] == " " or part(s, i))
        if opened and (not other or edges[i]):
            out.append(PDF * min(opened, MOST) + own)
            opened = 0
        if edges[i] == 1:
            kept, arabic = arabic, False
        elif edges[i] == 2:
            arabic = kept
        if other and c != " " and (start or not opened):
            # A number reads differently after an Arabic letter, so the mark in front of it is one, too.
            out.append((ALM if rtl and arabic else own) + opposite)
            if not rtl:
                out.append(ALM if arabic else RLM)
            opened += 1
        elif not other and start and rtl and weak(s, levels, i, base):
            out.append(own)
        if other and rtl and c == "/" and "".join(s[max(i - 1, 0):i + 2]) == "://":
            # Blood breaks a link in front of a "/", where no mark can stand. Without "://" it breaks behind it.
            out.append(LRM)
        out.append(c)
        if kind(c) in ("L", "R", "AL"):
            arabic = kind(c) == "AL"
    if opened:
        out.append(PDF * min(opened, MOST))
    return "".join(out)


def weak(s, levels, i, base):
    """The word at i has nothing that gives a line its direction, such as "…"."""
    j = i
    while j < len(s) and s[j] != " " and (j == i or not part(s, j)):
        if kind(s[j]) in ("R", "AL") or levels[j] != base:
            return False
        j += 1
    return True


# --- The reference

class Icu:
    def __init__(self):
        name = ctypes.util.find_library("icuuc") or sys.exit("libicuuc is missing")
        self.lib = ctypes.CDLL(name)
        self.end = "_" + name.rsplit(".so.", 1)[1].split(".")[0]
        self.fn("ubidi_open").restype = ctypes.c_void_p
        self.fn("ubidi_getLevels").restype = ctypes.POINTER(ctypes.c_uint8)
        self.text = ctypes.c_void_p(self.fn("ubidi_open")())
        self.line = ctypes.c_void_p(self.fn("ubidi_open")())

    def fn(self, name):
        return getattr(self.lib, name + self.end)

    def call(self, name, *args):
        error = ctypes.c_int(0)
        result = self.fn(name)(*args, ctypes.byref(error))
        if error.value > 0:
            sys.exit(f"{name}: {error.value}")
        return result

    def resolve(self, s, base):
        data = s.encode("utf-16-le")
        if len(data) != len(s) * 2:
            sys.exit("only characters of one UTF-16 unit")
        self.buffer = ctypes.create_string_buffer(data, len(data) + 2)
        self.call("ubidi_setPara", self.text, self.buffer, len(s), ctypes.c_uint8(base), None)

    def order(self, bidi, s):
        if not s:
            return ""
        places = (ctypes.c_int32 * len(s))()
        self.call("ubidi_getVisualMap", bidi, places)
        return "".join(s[i] for i in places if s[i] not in UNSEEN)

    def levels(self, s, base):
        if not s:
            return []
        self.resolve(s, base)
        found = self.call("ubidi_getLevels", self.text)
        return [found[i] for i in range(len(s))]

    def alone(self, s):
        """Canvas.drawText: UBIDI_DEFAULT_LTR."""
        self.resolve(s, 0xFE)
        return self.order(self.text, s)

    def lines(self, s, spans, base):
        self.resolve(s, base)
        out = []
        for a, b in spans:
            if a < b:
                self.call("ubidi_setLine", self.text, a, b, self.line)
            out.append(self.order(self.line, s[a:b]) if a < b else "")
        return out


def places(s):
    return [i for i in range(1, len(s)) if s[i - 1] == " " or (s[i] != " " and part(s, i))]


def allowed(s):
    """Where Blood itself breaks a word of `s`, counted without marks: `SoftBreaks.at` of the vendored toolkit."""
    data, found, at, seen = s.encode(), set(), 0, 0
    for c in s:
        left, right = data[at - 1] if at else 0, data[at]
        if left > 32 and right > 32:
            low, high = at - 1, at
            while low > 0 and data[low - 1] > 32:
                low -= 1
            while high < len(data) and data[high] > 32:
                high += 1
            word, l, r = data[low:high], chr(left), chr(right)
            if b"@" in word or b"://" in word:
                yes = (l in ":=&" or data[at - 2:at] == b"//"
                       or (l != "-" and (l != "/" and data[at + 1:at + 2] != b"/" if r == "/" else r in "?&=#%.,-_~")))
            else:
                yes = l == "?" or (l == "/" and r not in "/.,?!)]" and not (
                    r in "0123456789" and at >= 2 and chr(data[at - 2]) in "0123456789"))
            if yes:
                found.add(seen)
        at += len(c.encode())
        seen += c not in MARKS
    return found


def compare(icu, s, base, breaks):
    """Marked text, and for each line: the text, wanted, shown, and what Blood draws without marks."""
    seen = [i for i, c in enumerate(s) if c not in ISOLATING]
    clean = "".join(s[i] for i in seen)
    marked = shown(icu, s, base)
    if marked == s:
        # Nothing was changed: the isolates are still there.
        return marked, []
    spots = [i for i, c in enumerate(marked) if c not in MARKS]
    if "".join(marked[i] for i in spots) != clean:
        sys.exit(f"characters were lost: {ascii(s)}")
    # Marks must neither add nor take away a place to break. Links are the exception, on purpose.
    if allowed(marked) != {i for i in range(1, len(clean)) if clean[i] != " " and clean[i - 1] != " " and soft(clean, i)}:
        if "://" not in clean or (base == 1 and "https://" in clean):
            sys.exit(f"other breaks: {ascii(s)} {ascii(marked)}")
    ends, texts, spans, got, today = [0, *breaks, len(clean)], [], [], [], []
    for a, behind in zip(ends, ends[1:]):
        b = behind
        while b > a and clean[b - 1] == " ":
            b -= 1
        texts.append(clean[a:b])
        spans.append((seen[a], seen[b - 1] + 1) if b > a else (0, 0))
        # Marks in front of a break belong to the line that starts there, or to the space that is left out.
        low = spots[a - 1] + 1 if a else 0
        high = len(marked) if b == len(clean) else spots[b] if b < behind else spots[b - 1] + 1
        got.append(icu.alone(marked[low:high]) if b > a else "")
        today.append(icu.alone(s[spans[-1][0]:spans[-1][1]]) if b > a else "")
    return marked, list(zip(texts, icu.lines(s, spans, base), got, today))


ROW2 = "فایل core/app/main.blood تغییر کرد. پیش از ادامه، دستور tools/check fast را در پوشهٔ ~/Workspace/openhub اجرا کنید و نتیجه را بفرستید."
ROW3 = ROW2
for _part in ("core/app/main.blood", "tools/check fast", "~/Workspace/openhub"):
    ROW3 = ROW3.replace(_part, "\u2066" + _part + PDI)
NAMED = [
    # Name, direction, text, first words of the lines. The breaks are those of the photographs in D-34.
    ("row 2 at 100%", 1, ROW2, ["Workspace/"]),
    ("row 2 at 200%", 1, ROW2, ["main.blood"]),
    ("row 3 at 100%", 1, ROW3, ["Workspace/"]),
    ("row 3 at 200%", 1, ROW3, ["main.blood"]),
    ("row 7, the comment", 0, "# توضیح: run tools/check --fast", []),
    ("row 7, broken after the colon", 0, "# توضیح: run tools/check --fast", ["run"]),
    ("Latin with a line that starts in Persian", 0, "Say سلام دنیا to the user", ["سلام"]),
    ("a line of digits", 1, "مهلت تا ساعت ۱۴:۳۰ است", ["۱۴:۳۰"]),
    ("a percent sign behind a break", 1, "پیشرفت ۷۵٪", ["۷۵٪"]),
    ("a link", 1, "نشانی https://example.org/a/b?c=1 را ببینید", ["example", "b?"]),
    ("a command of several words", 1, "دستور tools/check fast --all را اجرا کنید", ["fast", "--all"]),
    ("only dots left over", 1, "صبر کنید …", ["…"]),
]
WORDS = [
    "سلام", "فایل", "را", "می\u200cشود", "core/app/main.blood", "tools/check", "fast", "--fast", "~/Workspace/openhub", "12", "12%",
    "۷۵٪", "۱۴:۳۰", "1,024", "0.0.14", "(abc)", "(سلام)", "«سلام", "دنیا»", ".", "…", "#", "توضیح:", "a", "x؟", "(", "a)", "-5",
    "+3%", "٣", "٣/٤", "۳/۴", "app/سلام", "سلام/app", "12/34", "what?yes", "https://a.b/c-d?e=f", "[x]", "$5", "é", "-",
]


LETTERS = "aZ09٣۴سلمَ .,:;/?!()[]{}<>«»-+#$%&*=_~|'\"é—…☃⟨⟩"


def random_text(rnd, isolates):
    if rnd.random() < 0.3:
        text = "".join(rnd.choice(LETTERS) for _ in range(rnd.randint(1, 24)))
        return " ".join(text.split())
    words = [rnd.choice(WORDS) for _ in range(rnd.randint(1, 9))]
    if isolates:
        i = rnd.randrange(len(words))
        words[i] = rnd.choice("\u2066\u2067\u2068") + words[i] + PDI
    return " ".join(words)


def generate():
    icu, rnd, cases = Icu(), random.Random(34), []
    for name, base, text, starts in NAMED:
        clean = "".join(c for c in text if c not in ISOLATING)
        marked, lines = compare(icu, text, base, [clean.index(word) for word in starts])
        wrong = [line for line in lines if line[1] != line[2]]
        if wrong or not lines:
            sys.exit(f"{name}: {wrong}")
        differs = sum(line[1] != line[3] for line in lines)
        print(f"{name}: right; without marks {differs} of {len(lines)} lines are wrong")
        cases.append({"name": name, "rtl": base == 1, "text": text, "shown": marked,
                      "lines": [{"text": line[0], "wanted": line[1], "before": line[3]} for line in lines]})
    total = before = unchanged = 0
    for n in range(100_000):
        text, base = random_text(rnd, n % 4 == 0), rnd.choice((0, 1))
        if not text:
            continue
        clean = "".join(c for c in text if c not in ISOLATING)
        spots = places(clean)
        marked, lines = compare(icu, text, base, sorted(rnd.sample(spots, min(len(spots), rnd.randint(0, 3)))))
        if not lines:
            unchanged += 1
        for line in lines:
            if line[1] != line[2]:
                sys.exit(f"wrong: {ascii(text)} {ascii(marked)} {line}")
        total += 1
        before += any(line[1] != line[3] for line in lines)
        # ICU gives an Arabic digit alone in an isolate no level of its own. It is right either way, but marked otherwise.
        if n < 600 and not ("٣" in text and any(c in ISOLATING for c in text)):
            cases.append({"name": f"random {n}", "rtl": base == 1, "text": text, "shown": marked})
    print(f"{total} random texts: {before} wrong without marks, 0 with them; {unchanged} stay as they are")
    FILE.write_text("".join(json.dumps(case, ensure_ascii=True) + "\n" for case in cases), encoding="ascii")


def blood(s):
    return '"' + "".join(c if c.isascii() and c not in '"\\$' else f"\\u{{{ord(c):X}}}" for c in s) + '"'


def tests():
    cases = [json.loads(line) for line in FILE.read_text(encoding="ascii").splitlines()]
    if not cases:
        sys.exit(f"{FILE}: no cases")
    named = [case for case in cases if "lines" in case]
    for case in named:
        print(f'\ntest "order: {case["name"].replace("%", " percent")}" {{ same({blood(case["text"])}, {str(case["rtl"]).lower()}, {blood(case["shown"])}) }}')
    rest = [case for case in cases if "lines" not in case]
    for at in range(0, len(rest), 50):
        print(f'\ntest "order: random texts from {at}" {{')
        for case in rest[at:at + 50]:
            print(f'    same({blood(case["text"])}, {str(case["rtl"]).lower()}, {blood(case["shown"])})')
        print("}")


if __name__ == "__main__":
    modes = {"tests": tests, "generate": generate}
    if len(sys.argv) != 2 or sys.argv[1] not in modes:
        sys.exit("usage: tools/bidi_data.py tests|generate")
    modes[sys.argv[1]]()

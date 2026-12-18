#!/usr/bin/env python3
"""Pick the unit tests a push needs, so CI does not run all ~2,100 every time.

Reads what changed between BASE and HEAD and prints one of:
  ALL               run every unit test (build files, test data, this script, or no usable base)
  NONE              no unit test can be affected (only pictures, layouts, strings, docs)
  <class> <class>   the test classes to run, for Gradle's --tests

Each source file is cut into its top-level declarations (a class, an object, a function, a
constant). A declaration uses another when its text names it: by an import, or by a name
declared in the same package. A test class runs when it reaches a changed declaration,
followed all the way down: the test uses A, A uses B, B changed, so the test runs.
Over-picking is fine; the point is never to skip a test whose code changed.

Usage: pick-tests.py BASE [HEAD]
"""
import os
import re
import subprocess
import sys

TEST_DIR = "app/src/test/java/"
SRC_EXT = (".kt", ".java")
TEST_SUFFIX = ("Test.kt", "Test.java")
PKG_RE = re.compile(r"^\s*package\s+([\w.]+)", re.M)
# A top-level Kotlin declaration starts at column 0; members are indented.
DECL_RE = re.compile(
    r"^(?:(?:public|internal|private|protected|open|abstract|sealed|data|enum|annotation|inline|value|"
    r"inner|const|lateinit|suspend|operator|infix|tailrec|external|expect|actual|fun)\s+)*"
    r"(?:class|interface|object|typealias|fun|val|var)\s+(?:<[^>]*>\s*)?(?:[\w.<>?, ]+\.)?`?(\w+)"
)
WORD_RE = re.compile(r"[A-Za-z_]\w*")
IMPORT_RE = re.compile(r"^\s*import\s+(?:static\s+)?([\w.]+?)(\.\*)?\s*(?:as\s+\w+)?\s*;?\s*$", re.M)
HUNK_RE = re.compile(r"^\+\+\+ (?:b/)?(.*)$|^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@", re.M)

# Not in the app's unit tests: the startup profile recorder, and MediaServiceCore's own tests.
IGNORED = ("baselineprofile/", "mediaservicecore/src/test/")

# A change to any of these can alter how every test builds or runs.
ALL_PATTERNS = [
    re.compile(r"(^|/)[^/]*\.gradle(\.kts)?$"),
    re.compile(r"^gradle/"),
    re.compile(r"(^|/)gradle\.properties$"),
    re.compile(r"^app/src/test/resources/"),
    re.compile(r"^\.github/scripts/pick-tests\.py$"),
]


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, check=True).stdout


def is_test(path):
    return path.startswith(TEST_DIR) and path.endswith(TEST_SUFFIX)


def source_files():
    for path in git("ls-files", "*.kt", "*.java").splitlines():
        if path.startswith(IGNORED) or "/src/androidTest/" in path or "/src/screenshotTest/" in path:
            continue
        if "/src/test/" in path and not path.startswith(TEST_DIR):
            continue
        yield path


def read(path):
    try:
        with open(path, encoding="utf-8", errors="replace") as f:
            return f.read()
    except OSError:
        return ""


def without_comments(line, in_block):
    """Blank out comments on one line, keeping its length so words stay put."""
    out, i = [], 0
    while i < len(line):
        if in_block:
            end = line.find("*/", i)
            if end < 0:
                return "".join(out), True
            i, in_block = end + 2, False
        elif line.startswith("/*", i):
            in_block, i = True, i + 2
        elif line.startswith("//", i):
            break
        else:
            out.append(line[i])
            i += 1
    return "".join(out), in_block


class Decl:
    __slots__ = ("path", "name", "first", "last", "words")

    def __init__(self, path, name, first):
        self.path, self.name, self.first, self.last, self.words = path, name, first, first, set()


def parse(path):
    """Package, imports and top-level declarations of one file. Line numbers count from 1."""
    lines = read(path).split("\n")
    text = "\n".join(lines)
    m = PKG_RE.search(text)
    pkg = m.group(1) if m else ""
    imports = IMPORT_RE.findall(text)

    header = Decl(path, None, 1)  # package and imports
    decls = [header]
    in_block = False
    pending = None  # first line of the annotations and doc comment above the next declaration
    for n, raw in enumerate(lines, 1):
        code, was_block = None, in_block
        code, in_block = without_comments(raw, in_block)
        stripped = raw.strip()
        m = DECL_RE.match(code) if path.endswith(".kt") and not was_block else None
        if m:
            d = Decl(path, m.group(1), pending or n)
            decls[-1].last = d.first - 1
            decls.append(d)
            pending = None
        elif raw[:1] in ("@", "/") or (was_block and stripped.startswith("*")):
            pending = pending or n
        elif stripped:
            pending = None
        decls[-1].words.update(WORD_RE.findall(code))
        decls[-1].last = n
    if len(decls) == 1 or path.endswith(".java"):
        # Java, or nothing recognised: the whole file is one declaration named after the file.
        whole = Decl(path, os.path.basename(path).rsplit(".", 1)[0], 1)
        whole.last = len(lines)
        for d in decls:
            whole.words |= d.words
        decls = [header, whole]
    return pkg, imports, decls


def changed_lines(base, head):
    """{path: set of new-side line numbers touched}. A pure deletion marks the line it sits at."""
    out, path = {}, None
    for m in HUNK_RE.finditer(git("diff", "-U0", "--no-color", f"{base}...{head}")):
        if m.group(1) is not None:
            path = m.group(1)
            continue
        start, count = int(m.group(2)), int(m.group(3) if m.group(3) is not None else 1)
        out.setdefault(path, set()).update(range(start, start + max(count, 1)) if count else {start, start + 1})
    return out


def pick(base, head):
    try:
        changed = [p for p in git("diff", "--name-only", f"{base}...{head}").splitlines() if p]
        lines = changed_lines(base, head)
    except subprocess.CalledProcessError:
        return "ALL"
    changed = [p for p in changed if not p.startswith(IGNORED)]
    if any(rx.search(p) for p in changed for rx in ALL_PATTERNS):
        return "ALL"

    files = {}  # path -> (package, imports, decls)
    by_pkg = {}  # package -> {name: [Decl]}
    for path in source_files():
        files[path] = pkg, imports, decls = parse(path)
        table = by_pkg.setdefault(pkg, {})
        for d in decls[1:]:
            table.setdefault(d.name, []).append(d)

    def uses(path):
        """For each declaration of a file, the declarations it names."""
        pkg, imports, decls = files[path]
        visible = dict(by_pkg.get(pkg, {}))  # same package: every name, no import needed
        for name, star in imports:
            if star:
                for n, ds in by_pkg.get(name, {}).items():
                    visible.setdefault(n, []).extend(ds)
                continue
            parts = name.split(".")
            # a.b.C, a.b.C.Inner and a.b.topLevelFun: find the package, then the declared name.
            for i in range(len(parts) - 1, 0, -1):
                table = by_pkg.get(".".join(parts[:i]))
                if table is not None:
                    visible.setdefault(parts[i], []).extend(table.get(parts[i], ()))
                    break
        return {id(d): [u for w in d.words & visible.keys() for u in visible[w] if u is not d] for d in decls[1:]}

    graph = {}
    for path in files:
        graph.update(uses(path))

    # What changed: declarations whose lines the diff touched. A change in a file's imports
    # alone changes nothing by itself. A deleted file's declarations are gone, so every
    # declaration that named them changed too (or the build fails), and those are counted.
    changed_decls = set()
    gone_pkgs = set()
    for path in changed:
        if not path.endswith(SRC_EXT):
            continue
        if path not in files:
            for root in ("/src/main/java/", "/src/main/kotlin/", "/src/test/java/"):
                if root in path:
                    gone_pkgs.add(path.split(root, 1)[1].rsplit("/", 1)[0].replace("/", "."))
            continue
        touched = lines.get(path, set())
        for d in files[path][2][1:]:
            if any(d.first <= n <= d.last for n in touched):
                changed_decls.add(id(d))

    picked = []
    for path in sorted(files):
        if not is_test(path):
            continue
        pkg, _, decls = files[path]
        cls = pkg + "." + os.path.basename(path).rsplit(".", 1)[0]
        if pkg in gone_pkgs or reaches(decls[1:], graph, changed_decls):
            picked.append(cls)
    return " ".join(picked) if picked else "NONE"


def reaches(start, graph, targets):
    seen, stack = set(), list(start)
    while stack:
        d = stack.pop()
        key = id(d)
        if key in seen:
            continue
        if key in targets:
            return True
        seen.add(key)
        stack.extend(graph.get(key, ()))
    return False


def main():
    os.chdir(git("rev-parse", "--show-toplevel").strip())
    if len(sys.argv) < 2 or not sys.argv[1]:
        print("ALL")
        return
    print(pick(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else "HEAD"))


if __name__ == "__main__":
    main()

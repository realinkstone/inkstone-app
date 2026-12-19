#!/bin/sh
# The lazy item gate of design section 12 (ADR 0008): every lazy list or grid item passes a stable key and a content type.
#
# Usage: scripts/check-lazy-items.sh [source-dir]
#   source-dir  defaults to androidApp/src/main/kotlin under the repository root.
#
# For every call of items(, itemsIndexed( or item( in a .kt file under the directory, the text up to the matching closing
# parenthesis must hold a named key argument and a named contentType argument, both at the top level of the call. A name
# preceded by a letter, a digit, an underscore or a dot is not the call (NavigationBarItem(, state.items(). An item or
# items followed by a brace and no parenthesis cannot pass a key, so it fails too. Lines whose first non space characters
# are //, /* or * are ignored, and so are strings and comments inside a call.
#
# Exit 0 and a one line summary when every call passes. Exit 1, printing file:line and the call, for each call that does
# not, and also when the directory is missing or holds no .kt file. There is no allow list and nothing is built.
#
# The gate proves the arguments are passed. That a key is unique is the duplicate id tests of the state holders, and that
# an item lambda allocates nothing stays a review item.

set -u

root=$(cd "$(dirname "$0")/.." && pwd)
dir=${1:-$root/androidApp/src/main/kotlin}

if [ ! -d "$dir" ]; then
  echo "check-lazy-items: $dir is not a directory" >&2
  exit 1
fi

list=$(mktemp "${TMPDIR:-/tmp}/lazy-items.XXXXXX") || exit 1
trap 'rm -f "$list"' EXIT HUP INT TERM

find "$dir" -type f -name '*.kt' | LC_ALL=C sort > "$list"
if [ ! -s "$list" ]; then
  echo "check-lazy-items: no .kt file under $dir" >&2
  exit 1
fi

awk -v list="$list" '
# The text of the call being read: nesting depth of ( { [, and what sits at the top level of its argument list.
function addtop(s) {
  if (depth == 1 && braces == 0 && brackets == 0) top = top s
}

function startcall(path, lineno, text) {
  collecting = 1
  depth = 1
  braces = 0
  brackets = 0
  top = ""
  callfile = path
  callline = lineno
  callhead = text
  checked++
}

function hasarg(name) {
  return (top " ") ~ ("(^|,)[ \t]*" name "[ \t]*=[^=]")
}

function fail(path, lineno, text, why) {
  if (length(text) > 160) text = substr(text, 1, 157) "..."
  printf "%s:%d: %s (%s)\n", path, lineno, text, why > "/dev/stderr"
  failed++
}

function endcall(    missing) {
  collecting = 0
  missing = ""
  if (!hasarg("key")) missing = "key"
  if (!hasarg("contentType")) missing = (missing == "" ? "contentType" : missing ", contentType")
  if (missing != "") fail(callfile, callline, callhead, "missing " missing)
}

function scanline(path, lineno, line,    i, n, c, d, k, j, cj, tok, prev, nxt, trimmed) {
  n = length(line)
  i = 1
  if (mode == "code") {
    trimmed = line
    sub(/^[ \t]+/, "", trimmed)
    if (substr(trimmed, 1, 2) == "//" || substr(trimmed, 1, 1) == "*") return
    if (substr(trimmed, 1, 2) == "/*") {
      if (index(trimmed, "*/") == 0) mode = "block"
      return
    }
    # A line that continues a call joins the text that is printed when the call fails.
    if (collecting) callhead = callhead " " trimmed
  } else if (mode == "block") {
    k = index(line, "*/")
    if (k == 0) return
    mode = "code"
    i = k + 2
  } else {
    k = index(line, "\"\"\"")
    if (k == 0) return
    mode = "code"
    i = k + 3
  }
  trimmed = line
  sub(/^[ \t]+/, "", trimmed)
  while (i <= n) {
    c = substr(line, i, 1)
    d = substr(line, i, 2)
    if (d == "//") break
    if (d == "/*") {
      k = index(substr(line, i + 2), "*/")
      if (k == 0) { mode = "block"; break }
      i += k + 3
      continue
    }
    if (substr(line, i, 3) == "\"\"\"") {
      if (collecting) addtop("_")
      k = index(substr(line, i + 3), "\"\"\"")
      if (k == 0) { mode = "raw"; break }
      i += k + 5
      continue
    }
    if (c == "\"") {
      j = i + 1
      while (j <= n) {
        cj = substr(line, j, 1)
        if (cj == "\\") { j += 2; continue }
        if (cj == "\"") break
        j++
      }
      if (collecting) addtop("_")
      i = j + 1
      continue
    }
    if (c == "\047") {
      j = i + 1
      if (substr(line, j, 1) == "\\") j += 2; else j += 1
      while (j <= n && substr(line, j, 1) != "\047") j++
      if (collecting) addtop("_")
      i = j + 1
      continue
    }
    if (index(IDENT, c) > 0) {
      j = i
      while (j <= n && index(IDENT, substr(line, j, 1)) > 0) j++
      tok = substr(line, i, j - i)
      prev = (i > 1) ? substr(line, i - 1, 1) : ""
      if (collecting) {
        addtop(tok)
      } else if (prev != "." && (tok == "item" || tok == "items" || tok == "itemsIndexed")) {
        k = j
        while (substr(line, k, 1) == " " || substr(line, k, 1) == "\t") k++
        nxt = substr(line, k, 1)
        if (nxt == "(") {
          startcall(path, lineno, trimmed)
          j = k + 1
        } else if (nxt == "{") {
          checked++
          fail(path, lineno, trimmed, "no parenthesis, so no key and no contentType")
          j = k + 1
        }
      }
      i = j
      continue
    }
    if (collecting) {
      if (c == "(") depth += 1
      else if (c == ")") {
        depth -= 1
        if (depth == 0) { endcall(); i++; continue }
      } else if (c == "{") braces += 1
      else if (c == "}") braces -= 1
      else if (c == "[") brackets += 1
      else if (c == "]") brackets -= 1
      else addtop(c)
    }
    i++
  }
  if (collecting) addtop(" ")
}

function scanfile(path,    lineno, line) {
  mode = "code"
  collecting = 0
  lineno = 0
  while ((getline line < path) > 0) {
    lineno++
    scanline(path, lineno, line)
  }
  close(path)
  if (collecting) {
    collecting = 0
    fail(callfile, callline, callhead, "the call is never closed")
  }
}

BEGIN {
  IDENT = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_"
  checked = 0
  failed = 0
  while ((getline path < list) > 0) scanfile(path)
  close(list)
  if (failed > 0) {
    printf "check-lazy-items: %d of %d lazy item calls miss a key or a contentType\n", failed, checked > "/dev/stderr"
    exit 1
  }
  printf "check-lazy-items: %d lazy item calls checked\n", checked
  exit 0
}
' /dev/null

#!/bin/sh
# Writes a library database for the deep page check of docs/performance/library.md (design section 20, item 4): 10,000 saved
# titles on ten sources, 1,000 of them read to the end (500 chapters each, 500,000 read marks), in the schema of the app.
#
# Usage: scripts/seed-library-db.sh [--out FILE] [--titles N] [--sources N] [--read-per-hundred N] [--chapters N]
#   --out FILE            the database to write, default library-seed.db in the current directory. It is replaced.
#   --titles N            how many titles, default 10000.
#   --sources N           the titles go to sources s0 to s<N-1> in turn, default 10.
#   --read-per-hundred N  how many titles of every hundred are read to the end, default 10 (1,000 of 10,000).
#   --chapters N          the chapters of a title read to the end, each a read mark, default 500.
#
# The schema is the three numbered migrations in core/database/src/commonMain/sqldelight/migrations applied in order, which is how
# the build derives the schema of a fresh install, with the user version set to the number of migrations plus one. The rows are
# written with set based SQL, so the whole database takes seconds. The statuses spread as Hiatus for one title in fifty (the rare
# status of the page check), Completed for one in seven and Ongoing for the rest, one title in ten is a novel, and the titles are
# spread over the title order by a prime stride. No title has a rating, a shelf, a history row or a new chapter.
#
# The maintained columns (read count, unread count, last read time and progress) are written already equal to what the code that
# keeps them would compute, and integration/.../SeededDatabaseTest recomputes them from the marks to prove it. The Kotlin seeder
# of the scale test, LibrarySeed, writes the same rows, and that test compares the two databases.
#
# Needs sqlite3 on the path. Exit 0 and a summary on success, 1 for a failure, 2 for a wrong option.

set -eu

root=$(cd "$(dirname "$0")/.." && pwd)
migrations=$root/core/database/src/commonMain/sqldelight/migrations
out=library-seed.db
titles=10000
sources=10
read_per_hundred=10
chapters=500

usage() {
  awk '/^# Usage:/ { on = 1 } on && /^#$/ { exit } on { sub(/^# ?/, ""); print }' "$0" >&2
  exit "${1:-2}"
}

number() {
  case $2 in
    '' | *[!0-9]*)
      echo "seed-library-db: $1 needs a whole number, got '$2'" >&2
      exit 2
      ;;
  esac
}

while [ $# -gt 0 ]; do
  case $1 in
    --out | --titles | --sources | --read-per-hundred | --chapters)
      [ $# -ge 2 ] || usage
      case $1 in
        --out) out=$2 ;;
        --titles) number "$1" "$2"; titles=$2 ;;
        --sources) number "$1" "$2"; sources=$2 ;;
        --read-per-hundred) number "$1" "$2"; read_per_hundred=$2 ;;
        --chapters) number "$1" "$2"; chapters=$2 ;;
      esac
      shift 2
      ;;
    -h | --help)
      usage 0
      ;;
    *)
      usage
      ;;
  esac
done

if ! command -v sqlite3 > /dev/null 2>&1; then
  echo "seed-library-db: sqlite3 is not on the path" >&2
  exit 1
fi
if [ "$titles" -lt 1 ] || [ "$sources" -lt 1 ] || [ "$chapters" -lt 1 ]; then
  echo "seed-library-db: titles, sources and chapters must be at least 1" >&2
  exit 2
fi

count=0
for file in "$migrations"/*.sqm; do
  [ -e "$file" ] || { echo "seed-library-db: no migration found in $migrations" >&2; exit 1; }
  count=$((count + 1))
done

rm -f "$out" "$out-wal" "$out-shm" "$out-journal"
number=1
while [ "$number" -le "$count" ]; do
  sqlite3 "$out" < "$migrations/$number.sqm"
  number=$((number + 1))
done

scatter="(i * 7919) % $titles"
is_read="(i % 100) < $read_per_hundred"

sqlite3 "$out" <<SQL
PRAGMA user_version = $((count + 1));
BEGIN;
WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < $((titles - 1)))
INSERT INTO libraryEntryEntity (
    sourceId, mangaId, sourceLabel, title, titleKey, coverUrl, genresJson, contentRating, status, medium,
    knownChapterCount, newChapterCount, pinned, trackerScore, latestChapterAtEpochMillis, addedAtEpochMillis,
    updatedAtEpochMillis, readCount, unreadCount, lastReadAtEpochMillis, progressPermille, lastCheckedAtEpochMillis)
SELECT
    's' || (i % $sources), printf('m%05d', i), 'Source ' || (i % $sources),
    printf('Title %05d', $scatter), lower(printf('Title %05d', $scatter)),
    'https://cdn.example/c/' || printf('m%05d', i) || '.jpg', '[]', NULL,
    CASE WHEN i % 50 = 0 THEN 'Hiatus' WHEN i % 7 = 0 THEN 'Completed' ELSE 'Ongoing' END,
    CASE WHEN i % 10 = 9 THEN 'novel' ELSE 'comics' END,
    CASE WHEN $is_read THEN $chapters ELSE 20 + (i % 180) END, 0, 0, -1, 1700000000000 + i * 1000,
    1600000000000 + i * 1000, 1600000000000 + i * 1000,
    CASE WHEN $is_read THEN $chapters ELSE 0 END,
    CASE WHEN $is_read THEN 0 ELSE 20 + (i % 180) END, 0, CASE WHEN $is_read THEN 1000 ELSE 0 END, 0
FROM n;
WITH RECURSIVE k(k) AS (SELECT 1 UNION ALL SELECT k + 1 FROM k WHERE k < $chapters)
INSERT INTO readChapterEntity (sourceId, mangaId, chapterId, readAtEpochMillis)
SELECT e.sourceId, e.mangaId, printf('c%03d', k.k), 1650000000000 + k.k
FROM libraryEntryEntity e, k
WHERE e.readCount = $chapters;
COMMIT;
SQL

saved=$(sqlite3 "$out" 'SELECT COUNT(*) FROM libraryEntryEntity')
marks=$(sqlite3 "$out" 'SELECT COUNT(*) FROM readChapterEntity')
read_titles=$(sqlite3 "$out" "SELECT COUNT(*) FROM libraryEntryEntity WHERE readCount = $chapters")
echo "seed-library-db: wrote $out with $saved titles on $sources sources, $read_titles read to the end, $marks read marks (user version $((count + 1)))"

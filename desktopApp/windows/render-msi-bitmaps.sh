#!/bin/sh
# Draws the MSI's dialog bitmaps from msi-dialog.svg and msi-banner.svg: 24-bit BMPs, 493 by 312 and 493 by 58, as WiX wants them.
# Needs resvg and ImageMagick. Run it after changing either SVG and commit the BMPs; the build only reads them.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
font="$here/../../ui/ink/src/commonMain/composeResources/font/instrument_serif.ttf"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
for name in msi-dialog msi-banner; do
  resvg --use-font-file "$font" "$here/$name.svg" "$tmp/$name.png"
  magick "$tmp/$name.png" -background '#fbf6ea' -alpha remove -alpha off -type TrueColor "BMP3:$here/$name.bmp"
done
ls -l "$here"/msi-*.bmp

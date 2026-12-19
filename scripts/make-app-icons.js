#!/usr/bin/env node
// Builds every launcher icon of the Reader (an open book) and the Player (a play triangle with speed lines) from one generator.
//
// usage: node scripts/make-app-icons.js reader|player ROOT [--sheet OUT.png]
//
// Needs the `sharp` package (SHARP_PATH, this repo's node_modules, or the site's). Each of the nine colour variants takes the three
// light stops of the matching accent's `brand` gradient in AccentPalettes.kt, on a near black plate (Mono: a light plate, dark glyph).
// It writes, under ROOT:
//   androidApp/src/main/res/drawable-nodpi/ic_launcher_art*.png     432 px plate and glyph (the launcher insets it 12 dp)
//   androidApp/src/main/res/drawable-nodpi/ic_launcher_glyph.png    432 px silhouette for themed icons
//   androidApp/src/main/res/mipmap-*/ic_launcher.png                legacy square icon, five densities
//   androidApp/src/main/res/mipmap-*/ic_launcher_ember_*.png        Player only: its default adaptive icon (plate, glyph, silhouette)
//   apple/iOS/Assets.xcassets/AppIcon*.appiconset, IconPreview*.imageset
const fs = require('fs');
const path = require('path');

function loadSharp() {
  for (const p of [process.env.SHARP_PATH, path.join(__dirname, '../node_modules/sharp')]) {
    if (!p) continue;
    try {
      return require(p);
    } catch {
      // try the next place
    }
  }
  throw new Error('sharp not found; set SHARP_PATH');
}
const sharp = loadSharp();
const S = 1024;

// stops: glyph gradient, light stops of the accent brand; glow: plate tint; light: light plate with a dark glyph
const VARIANTS = {
  boundless: { suffix: '', set: 'AppIcon', preview: 'IconPreviewBoundless', stops: ['#5a3cff', '#3580f4', '#10dada'], glow: '#3b3bd0' },
  nova: { suffix: '_nova', set: 'AppIcon-tintedNova', preview: 'IconPreviewNova', stops: ['#e8732a', '#f2954a', '#ffc66d'], glow: '#a8501a' },
  monochrome: { suffix: '_monochrome', set: 'AppIcon-tintedMonochrome', preview: 'IconPreviewMonochrome', stops: ['#101015', '#2a2a32', '#55555f'], glow: '#ffffff', light: true },
  reverse: { suffix: '_reverse', set: 'AppIcon-tintedReverse', preview: 'IconPreviewReverse', stops: ['#8f86f0', '#b4c6f0', '#f5f8fc'], glow: '#4b3aed' },
  blossom: { suffix: '_blossom', set: 'AppIcon-tintedBlossom', preview: 'IconPreviewBlossom', stops: ['#e0447b', '#f2789f', '#ffd6e8'], glow: '#a02b5a' },
  ember: { suffix: '_ember', set: 'AppIcon-tintedEmber', preview: 'IconPreviewEmber', stops: ['#d62828', '#ff6b1a', '#ffc93f'], glow: '#b3341a' },
  mint: { suffix: '_mint', set: 'AppIcon-tintedMint', preview: 'IconPreviewMint', stops: ['#12a37e', '#4ddbab', '#cff7e7'], glow: '#0c7a5e' },
  bone: { suffix: '_bone', set: 'AppIcon-tintedBone', preview: 'IconPreviewBone', stops: ['#4a4a54', '#74747f', '#a4a4b0'], glow: '#55556a' },
  royal: { suffix: '_royal', set: 'AppIcon-tintedRoyal', preview: 'IconPreviewRoyal', stops: ['#8a3fe8', '#c08af2', '#f0c674'], glow: '#5a2aa8' },
};
// glyph scale in the tile, and in an adaptive layer without the launcher inset
const SCALE = { reader: { tile: 1.0, layer: 0.9 }, player: { tile: 0.82, layer: 0.75 } };

function squircle(cx, cy, r, n = 5) {
  const pts = [];
  for (let i = 0; i < 360; i += 2) {
    const t = (i * Math.PI) / 180;
    const c = Math.cos(t);
    const s = Math.sin(t);
    pts.push([cx + r * Math.sign(c) * Math.abs(c) ** (2 / n), cy + r * Math.sign(s) * Math.abs(s) ** (2 / n)]);
  }
  return `M${pts.map((p) => p.map((v) => v.toFixed(1)).join(' ')).join('L')}Z`;
}
const rtri = (cx, cy, r, k) => {
  const pts = [[cx - r * 0.62, cy - r], [cx - r * 0.62, cy + r], [cx + r, cy]];
  return { d: `M${pts.map((q) => q.join(' ')).join('L')}Z`, w: r * k * 2 };
};

function defs(v) {
  const [a, b, c] = v.stops;
  const plateA = v.light ? '#fbfbfd' : '#15141c';
  const plateB = v.light ? '#f0f0f4' : '#08080c';
  const plateC = v.light ? '#dedee6' : '#040406';
  return `<defs>
<linearGradient id="plate" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${plateA}"/><stop offset="0.55" stop-color="${plateB}"/><stop offset="1" stop-color="${plateC}"/></linearGradient>
<radialGradient id="glow" cx="0.3" cy="0.2" r="0.7"><stop offset="0" stop-color="${v.glow}" stop-opacity="${v.light ? 0.0 : 0.5}"/><stop offset="1" stop-color="${v.glow}" stop-opacity="0"/></radialGradient>
<linearGradient id="g" gradientUnits="userSpaceOnUse" x1="200" y1="240" x2="840" y2="800"><stop offset="0" stop-color="${a}"/><stop offset="0.5" stop-color="${b}"/><stop offset="1" stop-color="${c}"/></linearGradient>
<filter id="bevel" filterUnits="userSpaceOnUse" x="0" y="0" width="1024" height="1024" color-interpolation-filters="sRGB">
  <feGaussianBlur in="SourceAlpha" stdDeviation="9" result="h"/>
  <feSpecularLighting in="h" surfaceScale="7" specularConstant="1.1" specularExponent="26" lighting-color="#ffffff" result="spec"><feDistantLight azimuth="235" elevation="46"/></feSpecularLighting>
  <feComposite in="spec" in2="SourceAlpha" operator="in" result="specIn"/>
  <feGaussianBlur in="SourceAlpha" stdDeviation="14" result="h2"/>
  <feOffset in="h2" dx="0" dy="-10" result="o"/>
  <feComposite in="SourceAlpha" in2="o" operator="out" result="edge"/>
  <feGaussianBlur in="edge" stdDeviation="3" result="edgeSoft"/>
  <feFlood flood-color="#ffffff" flood-opacity="${v.light ? 0.35 : 0.55}"/><feComposite in2="edgeSoft" operator="in" result="rim"/>
  <feMerge><feMergeNode in="SourceGraphic"/><feMergeNode in="specIn"/><feMergeNode in="rim"/></feMerge>
</filter>
<filter id="drop" filterUnits="userSpaceOnUse" x="0" y="0" width="1024" height="1024"><feGaussianBlur in="SourceAlpha" stdDeviation="22"/><feOffset dy="26"/><feComponentTransfer><feFuncA type="linear" slope="${v.light ? 0.35 : 0.6}"/></feComponentTransfer></filter>
<filter id="blur" filterUnits="userSpaceOnUse" x="0" y="0" width="1024" height="1024"><feGaussianBlur stdDeviation="30"/></filter>
</defs>`;
}
const glyphLayers = (d) => `<path d="${d}" fill="#000" filter="url(#drop)"/><path d="${d}" fill="url(#g)" opacity="0.35" filter="url(#blur)"/><path d="${d}" fill="url(#g)" filter="url(#bevel)"/>`;
const strokeLayers = (d, w) => {
  const a = `d="${d}" fill="none" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"`;
  return `<path ${a} stroke="#000" filter="url(#drop)"/><path ${a} stroke="url(#g)" opacity="0.35" filter="url(#blur)"/><path ${a} stroke="url(#g)" filter="url(#bevel)"/>`;
};

// The Reader: an open book, two pages and three lines on each. solid: a silhouette with the lines cut out (themed icons).
const BOOK_LEFT = 'M500 768C420 712 290 690 168 722C150 724 140 712 140 696V344C140 328 152 316 168 314C290 288 420 312 500 376C508 382 512 392 512 402V752C512 770 506 774 500 768Z';
const BOOK_RIGHT = 'M524 768C604 712 734 690 856 722C874 724 884 712 884 696V344C884 328 872 316 856 314C734 288 604 312 524 376C516 382 512 392 512 402V752C512 770 518 774 524 768Z';
const BOOK_LINES = ['M216 440C300 428 390 440 450 478', 'M216 520C300 508 390 520 450 558', 'M216 600C300 588 390 600 450 638', 'M808 440C724 428 634 440 574 478', 'M808 520C724 508 634 520 574 558', 'M808 600C724 588 634 600 574 638'];
function book(solid) {
  if (solid) {
    return `<mask id="bk" maskUnits="userSpaceOnUse" x="0" y="0" width="1024" height="1024"><rect width="1024" height="1024" fill="#000"/><path d="${BOOK_LEFT}" fill="#fff"/><path d="${BOOK_RIGHT}" fill="#fff"/>${BOOK_LINES.map((d) => `<path d="${d}" fill="none" stroke="#000" stroke-width="22" stroke-linecap="round"/>`).join('')}</mask><rect width="1024" height="1024" fill="#fff" mask="url(#bk)" transform="translate(0 -22)"/>`;
  }
  return `<g transform="translate(0 -22)">${glyphLayers(BOOK_LEFT)}${glyphLayers(BOOK_RIGHT)}<path d="M512 410V752" stroke="#0b0b17" stroke-opacity="0.5" stroke-width="8" stroke-linecap="round"/>${BOOK_LINES.map((d) => `<path d="${d}" fill="none" stroke="#fff" stroke-opacity="0.55" stroke-width="14" stroke-linecap="round"/>`).join('')}</g>`;
}
// The Player: a play triangle with three speed lines.
function speed(solid) {
  const t = rtri(600, 512, 200, 0.36);
  const lines = [400, 512, 624].map((y, i) => `<path d="M${180 + i * 30} ${y}H${360 - i * 10}" stroke="${solid ? '#fff' : 'url(#g)'}" stroke-width="36" stroke-linecap="round" ${solid ? '' : `opacity="${0.7 + i * 0.1}"`}/>`).join('');
  if (solid) return `${lines}<path d="${t.d}" fill="#fff" stroke="#fff" stroke-width="${t.w}" stroke-linejoin="round"/>`;
  return `${lines}<path d="${t.d}" fill="#000" stroke="#000" stroke-width="${t.w}" stroke-linejoin="round" filter="url(#drop)"/><path d="${t.d}" fill="url(#g)" stroke="url(#g)" stroke-width="${t.w}" stroke-linejoin="round" filter="url(#bevel)"/>`;
}
const glyphOf = (app, solid) => (app === 'reader' ? book(solid) : speed(solid));
const place = (inner, k) => `<g transform="translate(512 512) scale(${k}) translate(-512 -512)">${inner}</g>`;
const plate = () => `<rect width="${S}" height="${S}" fill="url(#plate)"/><rect width="${S}" height="${S}" fill="url(#glow)"/>`;

// modes: tile (square), mac (squircle, margin, shadow), bg (plate), fg (glyph on alpha, adaptive layer), glyph (silhouette, tile size), layer (silhouette, adaptive layer)
function svg(app, key, mode) {
  const v = VARIANTS[key];
  const k = SCALE[app];
  const wrap = (inner) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${S} ${S}" width="${S}" height="${S}">${defs(v)}${inner}</svg>`;
  switch (mode) {
    case 'tile':
      return wrap(plate() + place(glyphOf(app, false), k.tile));
    case 'bg':
      return wrap(plate());
    case 'fg':
      return wrap(place(glyphOf(app, false), k.layer));
    case 'glyph':
      return wrap(place(glyphOf(app, true), k.tile));
    case 'layer':
      return wrap(place(glyphOf(app, true), k.layer));
    case 'mac': {
      const body = squircle(512, 512, 412);
      return wrap(`<clipPath id="mt"><path d="${body}"/></clipPath>
<filter id="msh" filterUnits="userSpaceOnUse" x="0" y="0" width="1024" height="1024"><feGaussianBlur in="SourceAlpha" stdDeviation="16"/><feOffset dy="14"/><feComponentTransfer><feFuncA type="linear" slope="0.45"/></feComponentTransfer></filter>
<path d="${body}" fill="#000" filter="url(#msh)"/>
<g clip-path="url(#mt)"><g transform="translate(512 512) scale(0.82) translate(-512 -512)">${plate()}${place(glyphOf(app, false), k.tile)}</g></g>
<path d="${body}" fill="none" stroke="#fff" stroke-opacity="0.16" stroke-width="3"/>`);
    }
    default:
      throw new Error(mode);
  }
}

const write = async (file, pipeline) => {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  await pipeline.toFile(file);
};

async function main() {
  const [app, root, ...rest] = process.argv.slice(2);
  if (!['reader', 'player'].includes(app) || !root) {
    console.error('usage: make-app-icons.js reader|player ROOT [--sheet OUT.png]');
    process.exit(2);
  }
  const masters = new Map();
  const at = async (key, mode, size) => {
    const id = `${key}/${mode}`;
    if (!masters.has(id)) masters.set(id, await sharp(Buffer.from(svg(app, key, mode)), { density: 72 }).png().toBuffer());
    return sharp(masters.get(id)).resize(size, size, { kernel: 'lanczos3' }).png();
  };
  const sheetAt = rest.indexOf('--sheet') >= 0 ? rest[rest.indexOf('--sheet') + 1] : null;
  if (sheetAt) {
    const keys = Object.keys(VARIANTS);
    const cell = 300;
    const pad = 28;
    const comps = [];
    for (let i = 0; i < keys.length; i += 1) {
      comps.push({ input: await (await at(keys[i], 'mac', cell)).toBuffer(), left: pad + (i % 5) * (cell + pad), top: pad + Math.floor(i / 5) * (cell + pad) });
    }
    let x = pad;
    for (const px of [180, 120, 60, 40]) {
      comps.push({ input: await (await at('boundless', 'tile', px)).toBuffer(), left: x, top: pad + 2 * (cell + pad) });
      x += px + 24;
    }
    await sharp({ create: { width: pad + 5 * (cell + pad), height: pad + 2 * (cell + pad) + 200, channels: 3, background: '#3a3a44' } }).composite(comps).png().toFile(sheetAt);
    return;
  }

  const res = path.join(root, 'androidApp/src/main/res');
  for (const [key, v] of Object.entries(VARIANTS)) {
    await write(path.join(res, `drawable-nodpi/ic_launcher_art${v.suffix}.png`), (await at(key, 'tile', 432)).removeAlpha());
  }
  await write(path.join(res, 'drawable-nodpi/ic_launcher_glyph.png'), await at('boundless', 'glyph', 432));
  const legacy = { mdpi: 48, hdpi: 72, xhdpi: 96, xxhdpi: 144, xxxhdpi: 192 };
  for (const [d, px] of Object.entries(legacy)) {
    await write(path.join(res, `mipmap-${d}/ic_launcher.png`), (await at('boundless', 'tile', px)).removeAlpha());
  }
  if (app === 'player') {
    const layers = { mdpi: 108, hdpi: 162, xhdpi: 216, xxhdpi: 324, xxxhdpi: 432 };
    for (const [d, px] of Object.entries(layers)) {
      await write(path.join(res, `mipmap-${d}/ic_launcher_ember_background.png`), (await at('ember', 'bg', px)).removeAlpha());
      await write(path.join(res, `mipmap-${d}/ic_launcher_ember_foreground.png`), await at('ember', 'fg', px));
      await write(path.join(res, `mipmap-${d}/ic_launcher_ember_monochrome.png`), await at('ember', 'layer', px));
    }
  }
  const ios = path.join(root, 'apple/iOS/Assets.xcassets');
  for (const [key, v] of Object.entries(VARIANTS)) {
    const dir = path.join(ios, `${v.set}.appiconset`);
    if (fs.existsSync(path.join(dir, 'Contents.json'))) {
      const contents = JSON.parse(fs.readFileSync(path.join(dir, 'Contents.json'), 'utf8'));
      for (const img of contents.images) {
        if (!img.filename) continue;
        const px = Math.round(parseFloat(img.size) * parseInt(img.scale, 10));
        await write(path.join(dir, img.filename), (await at(key, 'tile', px)).removeAlpha());
      }
    }
    const prev = path.join(ios, `${v.preview}.imageset`);
    for (const [scale, px] of [['1x', 72], ['2x', 144], ['3x', 216]]) {
      const file = path.join(prev, `${v.preview}@${scale}.png`);
      if (fs.existsSync(file)) await write(file, (await at(key, 'tile', px)).removeAlpha());
    }
  }
  console.log(`${app}: icons written under ${root}`);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});

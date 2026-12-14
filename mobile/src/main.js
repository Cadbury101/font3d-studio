import * as THREE from 'three';
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js';
import opentype from 'opentype.js';
import Module from 'manifold-3d';
import manifoldWasm from 'manifold-3d/manifold.wasm?url';
import { Capacitor } from '@capacitor/core';
import { Filesystem, Directory } from '@capacitor/filesystem';
import { Share } from '@capacitor/share';

if ('serviceWorker' in navigator && !Capacitor.isNativePlatform()) {
  navigator.serviceWorker.register('./sw.js').catch(() => {});
}

const badge = document.getElementById('badge');
const viewport = document.getElementById('viewport');

// --- Three.js Scene ---
const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(45, viewport.clientWidth / viewport.clientHeight, 0.1, 2000);
camera.position.set(0, -110, 95);
camera.up.set(0, 0, 1);

const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
renderer.setSize(viewport.clientWidth, viewport.clientHeight);
viewport.appendChild(renderer.domElement);

const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;

scene.add(new THREE.AmbientLight(0xffffff, 0.55));
const dir1 = new THREE.DirectionalLight(0xffffff, 1.1);
dir1.position.set(80, -90, 140);
scene.add(dir1);
const dir2 = new THREE.DirectionalLight(0x93c5fd, 0.45);
dir2.position.set(-90, 80, 60);
scene.add(dir2);

const grid = new THREE.GridHelper(220, 22, 0x334155, 0x1e293b);
grid.rotation.x = Math.PI / 2;
scene.add(grid);

const modelGroup = new THREE.Group();
scene.add(modelGroup);

function resize() {
  camera.aspect = viewport.clientWidth / viewport.clientHeight;
  camera.updateProjectionMatrix();
  renderer.setSize(viewport.clientWidth, viewport.clientHeight);
}
window.addEventListener('resize', resize);

(function animate() {
  requestAnimationFrame(animate);
  controls.update();
  renderer.render(scene, camera);
})();

// --- Manifold WASM + Fonts ---
let Manifold, CrossSection;
const loadedFonts = new Map();
let activeFont = null;
let currentParts = []; // [{ name, color, manifold }]

async function init() {
  const wasm = await Module({ locateFile: () => manifoldWasm });
  wasm.setup();
  Manifold = wasm.Manifold;
  CrossSection = wasm.CrossSection;

  const fontSelect = document.getElementById('fontSelect');
  try {
    const res = await fetch('./fonts/fonts.json');
    const files = await res.json();
    for (const f of files) {
      const opt = document.createElement('option');
      opt.value = `./fonts/${f}`;
      opt.textContent = f.replace(/(_400Regular|_700Bold|\.ttf)/g, ' ').trim();
      fontSelect.appendChild(opt);
    }
    if (files.length > 0) {
      await loadFontUrl(fontSelect.value);
    }
  } catch (e) {
    badge.textContent = 'Upload a .TTF/.OTF font to start';
  }
  rebuild();
}

async function loadFontUrl(url) {
  if (loadedFonts.has(url)) {
    activeFont = loadedFonts.get(url);
    return;
  }
  const buf = await (await fetch(url)).arrayBuffer();
  const parsed = opentype.parse(buf);
  loadedFonts.set(url, parsed);
  activeFont = parsed;
}

function samplePathToContours(path) {
  const contours = [];
  let cur = [];
  let sx = 0, sy = 0;

  const pushPt = (x, y) => {
    const py = -y; // Flip screen Y-down to CAD Y-up
    if (cur.length === 0 || Math.hypot(cur[cur.length - 1][0] - x, cur[cur.length - 1][1] - py) > 0.05) {
      cur.push([x, py]);
    }
  };

  for (const cmd of path.commands) {
    if (cmd.type === 'M') {
      if (cur.length >= 3) contours.push(cur);
      cur = [];
      sx = cmd.x; sy = cmd.y;
      pushPt(sx, sy);
    } else if (cmd.type === 'L') {
      sx = cmd.x; sy = cmd.y;
      pushPt(sx, sy);
    } else if (cmd.type === 'Q') {
      const x0 = sx, y0 = sy;
      for (let i = 1; i <= 10; i++) {
        const t = i / 10, mt = 1 - t;
        pushPt(mt * mt * x0 + 2 * mt * t * cmd.x1 + t * t * cmd.x, mt * mt * y0 + 2 * mt * t * cmd.y1 + t * t * cmd.y);
      }
      sx = cmd.x; sy = cmd.y;
    } else if (cmd.type === 'C') {
      const x0 = sx, y0 = sy;
      for (let i = 1; i <= 12; i++) {
        const t = i / 12, mt = 1 - t;
        pushPt(
          mt * mt * mt * x0 + 3 * mt * mt * t * cmd.x1 + 3 * mt * t * t * cmd.x2 + t * t * t * cmd.x,
          mt * mt * mt * y0 + 3 * mt * mt * t * cmd.y1 + 3 * mt * t * t * cmd.y2 + t * t * t * cmd.y
        );
      }
      sx = cmd.x; sy = cmd.y;
    } else if (cmd.type === 'Z') {
      if (cur.length >= 3) contours.push(cur);
      cur = [];
    }
  }
  if (cur.length >= 3) contours.push(cur);
  return contours;
}

function makeCircleCS(cx, cy, radius, segments = 24) {
  const pts = [];
  for (let i = 0; i < segments; i++) {
    const a = (i / segments) * Math.PI * 2;
    pts.push([cx + Math.cos(a) * radius, cy + Math.sin(a) * radius]);
  }
  return new CrossSection([pts], 'Positive');
}

function buildTextCrossSection(text, font, targetHeightMm, spacingMm) {
  const fontSize = (targetHeightMm / 0.72);
  const scale = fontSize / font.unitsPerEm;
  const glyphs = font.stringToGlyphs(text);
  let cursorX = 0;
  const glyphSections = [];
  let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;

  for (let i = 0; i < glyphs.length; i++) {
    const g = glyphs[i];
    const path = g.getPath(cursorX, 0, fontSize);
    const contours = samplePathToContours(path);
    if (contours.length > 0) {
      for (const ring of contours) {
        for (const [x, y] of ring) {
          if (x < minX) minX = x;
          if (x > maxX) maxX = x;
          if (y < minY) minY = y;
          if (y > maxY) maxY = y;
        }
      }
      glyphSections.push(new CrossSection(contours, 'EvenOdd'));
    }
    const kern = i < glyphs.length - 1 ? font.getKerningValue(g, glyphs[i + 1]) * scale : 0;
    cursorX += (g.advanceWidth * scale) + kern + spacingMm;
  }

  if (glyphSections.length === 0) return null;
  const raw = CrossSection.union(glyphSections);
  glyphSections.forEach(s => s.delete());

  const cx = (minX + maxX) / 2;
  const cy = (minY + maxY) / 2;
  const centered = raw.translate([-cx, -cy]);
  raw.delete();
  return { cs: centered, bounds: { minX: minX - cx, maxX: maxX - cx, minY: minY - cy, maxY: maxY - cy } };
}

function disposeParts() {
  for (const p of currentParts) p.manifold.delete();
  currentParts = [];
  while (modelGroup.children.length) {
    const m = modelGroup.children.pop();
    m.geometry.dispose();
    m.material.dispose();
  }
}

function rebuild() {
  if (!CrossSection || !activeFont) return;
  disposeParts();

  const text = document.getElementById('textInput').value || '';
  const style = document.getElementById('styleSelect').value;
  const heightMm = parseFloat(document.getElementById('heightSlider').value);
  const depthMm = parseFloat(document.getElementById('depthSlider').value);
  const spacingMm = parseFloat(document.getElementById('spacingSlider').value);
  const tolMm = parseFloat(document.getElementById('tolSlider').value);
  const addRing = document.getElementById('keyringCheck').checked;

  document.getElementById('heightVal').textContent = `${heightMm} mm`;
  document.getElementById('depthVal').textContent = `${depthMm} mm`;
  document.getElementById('spacingVal').textContent = `${spacingMm} mm`;
  document.getElementById('tolVal').textContent = `${tolMm.toFixed(2)} mm`;

  if (!text.trim()) {
    badge.textContent = 'Type text to generate';
    return;
  }

  const built = buildTextCrossSection(text, activeFont, heightMm, spacingMm);
  if (!built) return;
  const { cs, bounds } = built;

  if (style === 'standard') {
    currentParts.push({ name: 'Text', color: '#3b82f6', manifold: cs.extrude(depthMm) });
  } else if (style === 'brick') {
    const pitch = 8.0;
    const studR = Math.max(1.0, (4.8 - tolMm) / 2);
    const studArea = Math.PI * studR * studR;
    const studH = 1.7;
    const body = cs.extrude(depthMm);
    const studs = [];

    const sx = Math.floor(bounds.minX / pitch) * pitch;
    const sy = Math.floor(bounds.minY / pitch) * pitch;
    for (let x = sx; x <= bounds.maxX; x += pitch) {
      for (let y = sy; y <= bounds.maxY; y += pitch) {
        const sc = makeCircleCS(x, y, studR, 24);
        const inter = cs.intersect(sc);
        if (inter.area() >= studArea * 0.97) {
          studs.push(Manifold.cylinder(studH, studR, studR, 24).translate([x, y, depthMm]));
        }
        inter.delete();
        sc.delete();
      }
    }
    const finalManifold = studs.length ? Manifold.union([body, ...studs]) : body;
    if (studs.length) {
      body.delete();
      studs.forEach(s => s.delete());
    }
    currentParts.push({ name: 'BrickText', color: '#e11d48', manifold: finalManifold });
  } else if (style === 'keychain') {
    const baseT = 3.0;
    let backing = cs.offset(3.5);
    if (addRing) {
      const rx = bounds.minX - 5.5;
      const ry = (bounds.minY + bounds.maxY) / 2;
      const tab = makeCircleCS(rx, ry, 5.0, 28);
      const hole = makeCircleCS(rx, ry, 2.25, 24);
      const withTab = backing.add(tab);
      const punched = withTab.subtract(hole);
      backing.delete(); tab.delete(); hole.delete(); withTab.delete();
      backing = punched;
    }
    const baseMan = backing.extrude(baseT);
    const textMan = cs.extrude(depthMm).translate([0, 0, baseT]);
    backing.delete();
    currentParts.push({ name: 'KeychainBase', color: '#334155', manifold: baseMan });
    currentParts.push({ name: 'KeychainText', color: '#facc15', manifold: textMan });
  } else if (style === 'neon') {
    const baseT = 2.0;
    const outer = cs.offset(4.0);
    const inner = cs.offset(1.5);
    const rim = outer.subtract(inner);
    const floorMan = outer.extrude(baseT);
    const wallsMan = rim.extrude(depthMm).translate([0, 0, baseT]);
    const combined = floorMan.add(wallsMan);
    outer.delete(); inner.delete(); rim.delete(); floorMan.delete(); wallsMan.delete();
    currentParts.push({ name: 'NeonChannel', color: '#ec4899', manifold: combined });
  }

  cs.delete();

  let totalTris = 0;
  for (const part of currentParts) {
    const mesh = part.manifold.getMesh();
    totalTris += mesh.triVerts.length / 3;
    const geo = new THREE.BufferGeometry();
    const pos = new Float32Array((mesh.vertProperties.length / mesh.numProp) * 3);
    for (let i = 0, j = 0; i < mesh.vertProperties.length; i += mesh.numProp, j += 3) {
      pos[j] = mesh.vertProperties[i];
      pos[j + 1] = mesh.vertProperties[i + 1];
      pos[j + 2] = mesh.vertProperties[i + 2];
    }
    geo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
    geo.setIndex(new THREE.BufferAttribute(new Uint32Array(mesh.triVerts), 1));
    geo.computeVertexNormals();
    const mat = new THREE.MeshStandardMaterial({ color: part.color, roughness: 0.35, metalness: 0.08 });
    modelGroup.add(new THREE.Mesh(geo, mat));
  }
  badge.textContent = `Watertight • ${totalTris.toLocaleString()} triangles`;
}

// --- Exporters (STL & Multi-Color 3MF) ---
function exportStlBytes() {
  let totalTris = 0;
  const meshes = currentParts.map(p => {
    const m = p.manifold.getMesh();
    totalTris += m.triVerts.length / 3;
    return m;
  });
  const buf = new ArrayBuffer(84 + totalTris * 50);
  const view = new DataView(buf);
  const title = 'Font3D Studio Binary STL';
  for (let i = 0; i < title.length; i++) view.setUint8(i, title.charCodeAt(i));
  view.setUint32(80, totalTris, true);

  let off = 84;
  for (const m of meshes) {
    const vp = m.vertProperties, np = m.numProp, tv = m.triVerts;
    for (let i = 0; i < tv.length; i += 3) {
      const i0 = tv[i] * np, i1 = tv[i + 1] * np, i2 = tv[i + 2] * np;
      const ax = vp[i0], ay = vp[i0 + 1], az = vp[i0 + 2];
      const bx = vp[i1], by = vp[i1 + 1], bz = vp[i1 + 2];
      const cx = vp[i2], cy = vp[i2 + 1], cz = vp[i2 + 2];
      const ux = bx - ax, uy = by - ay, uz = bz - az;
      const vx = cx - ax, vy = cy - ay, vz = cz - az;
      let nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
      const len = Math.hypot(nx, ny, nz) || 1;
      view.setFloat32(off, nx / len, true); view.setFloat32(off + 4, ny / len, true); view.setFloat32(off + 8, nz / len, true);
      view.setFloat32(off + 12, ax, true); view.setFloat32(off + 16, ay, true); view.setFloat32(off + 20, az, true);
      view.setFloat32(off + 24, bx, true); view.setFloat32(off + 28, by, true); view.setFloat32(off + 32, bz, true);
      view.setFloat32(off + 36, cx, true); view.setFloat32(off + 40, cy, true); view.setFloat32(off + 44, cz, true);
      view.setUint16(off + 48, 0, true);
      off += 50;
    }
  }
  return new Uint8Array(buf);
}

function makeZip(entries) {
  const crcTable = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    crcTable[n] = c >>> 0;
  }
  const crc32 = (bytes) => {
    let c = 0xffffffff;
    for (let i = 0; i < bytes.length; i++) c = crcTable[(c ^ bytes[i]) & 0xff] ^ (c >>> 8);
    return (c ^ 0xffffffff) >>> 0;
  };
  const enc = new TextEncoder();
  const localParts = [];
  const centralParts = [];
  let offset = 0;

  for (const { name, content } of entries) {
    const nameBytes = enc.encode(name);
    const data = enc.encode(content);
    const crc = crc32(data);

    const lh = new ArrayBuffer(30 + nameBytes.length);
    const lv = new DataView(lh);
    lv.setUint32(0, 0x04034b50, true); lv.setUint16(4, 20, true);
    lv.setUint32(14, crc, true); lv.setUint32(18, data.length, true); lv.setUint32(22, data.length, true);
    lv.setUint16(26, nameBytes.length, true);
    new Uint8Array(lh, 30).set(nameBytes);
    localParts.push(new Uint8Array(lh), data);

    const ch = new ArrayBuffer(46 + nameBytes.length);
    const cv = new DataView(ch);
    cv.setUint32(0, 0x02014b50, true); cv.setUint16(4, 20, true); cv.setUint16(6, 20, true);
    cv.setUint32(16, crc, true); cv.setUint32(20, data.length, true); cv.setUint32(24, data.length, true);
    cv.setUint16(28, nameBytes.length, true); cv.setUint32(42, offset, true);
    new Uint8Array(ch, 46).set(nameBytes);
    centralParts.push(new Uint8Array(ch));

    offset += 30 + nameBytes.length + data.length;
  }

  const centralSize = centralParts.reduce((a, b) => a + b.length, 0);
  const eocd = new ArrayBuffer(22);
  const ev = new DataView(eocd);
  ev.setUint32(0, 0x06054b50, true);
  ev.setUint16(8, entries.length, true); ev.setUint16(10, entries.length, true);
  ev.setUint32(12, centralSize, true); ev.setUint32(16, offset, true);

  const all = [...localParts, ...centralParts, new Uint8Array(eocd)];
  const total = all.reduce((a, b) => a + b.length, 0);
  const out = new Uint8Array(total);
  let pos = 0;
  for (const chunk of all) { out.set(chunk, pos); pos += chunk.length; }
  return out;
}

function export3mfBytes() {
  const mats = currentParts.map(p => `      <base name="${p.name}" displaycolor="${p.color.toUpperCase()}FF"/>`).join('\n');
  const objs = currentParts.map((p, idx) => {
    const m = p.manifold.getMesh();
    const verts = [];
    for (let i = 0; i < m.vertProperties.length; i += m.numProp) {
      verts.push(`          <vertex x="${m.vertProperties[i].toFixed(4)}" y="${m.vertProperties[i + 1].toFixed(4)}" z="${m.vertProperties[i + 2].toFixed(4)}"/>`);
    }
    const tris = [];
    for (let i = 0; i < m.triVerts.length; i += 3) {
      tris.push(`          <triangle v1="${m.triVerts[i]}" v2="${m.triVerts[i + 1]}" v3="${m.triVerts[i + 2]}"/>`);
    }
    return `    <object id="${idx + 2}" name="${p.name}" type="model" pid="1" pindex="${idx}">\n      <mesh>\n        <vertices>\n${verts.join('\n')}\n        </vertices>\n        <triangles>\n${tris.join('\n')}\n        </triangles>\n      </mesh>\n    </object>`;
  }).join('\n');
  const items = currentParts.map((_, idx) => `    <item objectid="${idx + 2}"/>`).join('\n');

  const modelXml = `<?xml version="1.0" encoding="UTF-8"?>\n<model unit="millimeter" xml:lang="en-US" xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">\n  <resources>\n    <basematerials id="1">\n${mats}\n    </basematerials>\n${objs}\n  </resources>\n  <build>\n${items}\n  </build>\n</model>\n`;

  return makeZip([
    { name: '[Content_Types].xml', content: `<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/></Types>` },
    { name: '_rels/.rels', content: `<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Target="/3D/3dmodel.model" Id="rel0" Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/></Relationships>` },
    { name: '3D/3dmodel.model', content: modelXml }
  ]);
}

async function saveDownload(bytes, filename, mime) {
  if (Capacitor.isNativePlatform()) {
    let bin = '';
    for (let i = 0; i < bytes.length; i += 8192) {
      bin += String.fromCharCode(...bytes.subarray(i, i + 8192));
    }
    const res = await Filesystem.writeFile({ path: filename, data: btoa(bin), directory: Directory.Cache });
    await Share.share({ title: filename, files: [res.uri] });
  } else {
    const url = URL.createObjectURL(new Blob([bytes], { type: mime }));
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
}

// --- Events ---
['textInput', 'styleSelect', 'heightSlider', 'depthSlider', 'spacingSlider', 'tolSlider', 'keyringCheck'].forEach(id => {
  document.getElementById(id).addEventListener('input', rebuild);
});

document.getElementById('fontSelect').addEventListener('change', async (e) => {
  await loadFontUrl(e.target.value);
  rebuild();
});

document.getElementById('uploadBtn').addEventListener('click', () => document.getElementById('fontFile').click());
document.getElementById('fontFile').addEventListener('change', async (e) => {
  const file = e.target.files?.[0];
  if (!file) return;
  const parsed = opentype.parse(await file.arrayBuffer());
  const key = `custom:${file.name}`;
  loadedFonts.set(key, parsed);
  const opt = document.createElement('option');
  opt.value = key; opt.textContent = file.name;
  const sel = document.getElementById('fontSelect');
  sel.appendChild(opt); sel.value = key;
  activeFont = parsed;
  rebuild();
});

document.getElementById('exportStl').addEventListener('click', () => {
  if (!currentParts.length) return;
  const base = (document.getElementById('textInput').value || 'model').replace(/\W+/g, '_');
  saveDownload(exportStlBytes(), `${base}.stl`, 'model/stl');
});

document.getElementById('export3mf').addEventListener('click', () => {
  if (!currentParts.length) return;
  const base = (document.getElementById('textInput').value || 'model').replace(/\W+/g, '_');
  saveDownload(export3mfBytes(), `${base}.3mf`, 'application/vnd.ms-package.3dmanufacturing-3dmodel+xml');
});

init();

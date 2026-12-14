import fs from 'node:fs';
import path from 'node:path';

const outDir = path.resolve('public/fonts');
fs.mkdirSync(outDir, { recursive: true });

const fontsRoot = path.resolve('node_modules/@expo-google-fonts');
const found = [];

function walk(dir) {
  if (!fs.existsSync(dir)) return;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full);
    else if (entry.name.endsWith('.ttf')) {
      fs.copyFileSync(full, path.join(outDir, entry.name));
      found.push(entry.name);
    }
  }
}

walk(fontsRoot);
found.sort();
fs.writeFileSync(path.join(outDir, 'fonts.json'), JSON.stringify(found, null, 2));
console.log('Bundled offline fonts:', found);

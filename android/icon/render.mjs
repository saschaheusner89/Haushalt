// Rendert icon.html in alle mipmap-Größen nach ../res/mipmap-*/
//   node android/icon/render.mjs
import pw from '/opt/node22/lib/node_modules/playwright/index.js'; const { chromium } = pw;
import { mkdirSync } from 'fs';
const dir = new URL('.', import.meta.url).pathname;
const DENS = { mdpi: 1, hdpi: 1.5, xhdpi: 2, xxhdpi: 3, xxxhdpi: 4 };
const browser = await chromium.launch();
for (const [d, f] of Object.entries(DENS)) {
  const out = dir + `../res/mipmap-${d}/`;
  mkdirSync(out, { recursive: true });
  // adaptiv: 108 dp, alt: 48 dp
  for (const [mode, name, dp] of [['fg', 'ic_launcher_foreground', 108], ['bg', 'ic_launcher_background', 108],
                                  ['mono', 'ic_launcher_monochrome', 108], ['legacy', 'ic_launcher', 48]]) {
    const page = await browser.newPage({ viewport: { width: 432, height: 432 }, deviceScaleFactor: dp * f / 432 });
    await page.goto('file://' + dir + 'icon.html#' + mode);
    await page.waitForTimeout(100);
    await page.locator('#c').screenshot({ path: out + name + '.png', omitBackground: true });
    await page.close();
  }
}
await browser.close();

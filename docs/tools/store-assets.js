// Draws the Play Store graphics into docs/store/:
//   icon-512.png, feature-graphic.png (1024x500) and six phone screenshots (1080x1920).
// The screenshots are the real app with its sample data. Run: node docs/tools/store-assets.js
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
const OUT = path.join(ROOT, 'docs/store');
const APP = 'file://' + path.join(ROOT, 'app/src/main/assets/index.html');
const FONT = 'data:font/woff2;base64,' + fs.readFileSync(path.join(ROOT, 'app/src/main/assets/fonts/bricolage-grotesque.woff2')).toString('base64');

const GREEN = '#0F7B3A', INK = '#1B2559', PAPER = '#EEF1F5';
const grid = `background-color:${PAPER};background-image:linear-gradient(rgba(27,37,89,.07) 1px,transparent 1px),linear-gradient(90deg,rgba(27,37,89,.07) 1px,transparent 1px);background-size:36px 36px;`;
const fontFace = `@font-face{font-family:B;src:url(${FONT}) format("woff2");font-weight:200 800;font-stretch:75% 100%}`;

// The launcher icon's foreground (res/drawable/ic_launcher_foreground.xml) on its green background.
const ICON_SVG = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"><rect width="108" height="108" fill="${GREEN}"/>
  <g transform="translate(54 54) scale(1.32) translate(-54 -54)">
  ${[[34, 34, .95], [63, 34, .95], [34, 59, .45], [63, 59, .95]].map(([x, y, a]) => `<rect x="${x - 2}" y="${y}" width="15" height="15" rx="2" fill="#fff" fill-opacity="${a}"/>`).join('')}
  ${[[36.5, 41.5], [65.5, 41.5], [65.5, 66.5]].map(([x, y]) => `<path d="M${x},${y}l3.5,3.5l6,-7.5" fill="none" stroke="${GREEN}" stroke-width="3.2" stroke-linecap="round" stroke-linejoin="round"/>`).join('')}
  </g></svg>`;

const SHOTS = [
  { id: 'today', cap: "Tick off today's habits in one tap", prep: async p => { await p.click('[data-act=tab][data-v=today]'); } },
  { id: 'month', cap: 'See the whole month on one sheet', prep: async p => { await p.click('[data-act=tab][data-v=month]'); await p.click('[data-act=month-view][data-v=grid]'); } },
  { id: 'insights', cap: 'Find your best days and longest streaks', prep: async p => { await p.click('[data-act=month-view][data-v=insights]'); } },
  { id: 'money', cap: "Know what you spent and what's left", prep: async p => { await p.click('[data-act=tab][data-v=money]'); await p.click('[data-act=msub][data-v=spends]'); } },
  { id: 'charts', cap: 'See where the money went each month', prep: async p => { await p.click('[data-act=msub][data-v=charts]'); } },
  { id: 'journal', cap: 'Keep a journal with its own PIN', prep: async p => { await p.click('[data-act=tab][data-v=journal]'); } },
];

async function appShots(browser) {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 760 }, deviceScaleFactor: 2.4, colorScheme: 'light' });
  const p = await ctx.newPage();
  await p.goto(APP);
  await p.click('[data-act=demo]');
  await p.waitForTimeout(2200);
  const out = {};
  for (const s of SHOTS) {
    await s.prep(p);
    await p.evaluate(() => window.scrollTo(0, 0));
    await p.waitForTimeout(350);
    out[s.id] = 'data:image/png;base64,' + (await p.screenshot()).toString('base64');
  }
  await ctx.close();
  return out;
}

async function render(browser, html, w, h, file) {
  const p = await browser.newPage({ viewport: { width: w, height: h }, deviceScaleFactor: 1 });
  await p.setContent(`<!doctype html><style>${fontFace}*{margin:0;box-sizing:border-box}body{width:${w}px;height:${h}px;overflow:hidden;font-family:B,sans-serif;color:${INK}}</style>${html}`);
  await p.evaluate(() => document.fonts.ready);
  await p.screenshot({ path: path.join(OUT, file) });
  await p.close();
  console.log(file, w + 'x' + h);
}

(async () => {
  fs.mkdirSync(OUT, { recursive: true });
  const browser = await chromium.launch();
  const shots = await appShots(browser);

  await render(browser, ICON_SVG.replace('<svg ', '<svg style="display:block;width:512px;height:512px" '), 512, 512, 'icon-512.png');

  // Feature graphic: name and promise on the left, two real screens on the right.
  await render(browser, `<div style="${grid}width:1024px;height:500px;position:relative;overflow:hidden">
    <div style="position:absolute;left:64px;top:92px;width:440px">
      <div style="width:92px;height:92px;border-radius:22px;overflow:hidden;margin-bottom:26px">${ICON_SVG.replace('<svg ', '<svg style="display:block;width:92px;height:92px" ')}</div>
      <div style="font-size:86px;font-weight:800;font-stretch:75%;line-height:.88;letter-spacing:-.02em">Habits<br>&amp; Money</div>
      <div style="font-size:25px;margin-top:20px;line-height:1.3;color:#4A5480">Daily habits, a private journal and your spending, kept on your phone.</div>
    </div>
    <img src="${shots.today}" style="position:absolute;left:560px;top:58px;width:220px;border-radius:26px;box-shadow:0 0 0 7px ${INK},0 24px 50px rgba(27,37,89,.3);transform:rotate(-4deg)">
    <img src="${shots.money}" style="position:absolute;left:770px;top:110px;width:220px;border-radius:26px;box-shadow:0 0 0 7px ${INK},0 24px 50px rgba(27,37,89,.3);transform:rotate(3deg)">
  </div>`, 1024, 500, 'feature-graphic.png');

  // Phone screenshots, 1080x1920 (9:16), each with a one-line caption.
  let n = 1;
  for (const s of SHOTS) {
    await render(browser, `<div style="${grid}width:1080px;height:1920px;position:relative;overflow:hidden">
      <div style="position:absolute;left:90px;right:90px;top:120px;font-size:82px;font-weight:800;font-stretch:78%;line-height:.98;letter-spacing:-.015em">${s.cap}</div>
      <img src="${shots[s.id]}" style="position:absolute;left:150px;top:440px;width:780px;border-radius:64px;box-shadow:0 0 0 18px ${INK},0 40px 90px rgba(27,37,89,.28)">
    </div>`, 1080, 1920, `screenshot-${n++}-${s.id}.png`);
  }
  await browser.close();
})();

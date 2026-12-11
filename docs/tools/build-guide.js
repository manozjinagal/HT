#!/usr/bin/env node
// Builds docs/index.html, the searchable offline guide to this project.
//   node docs/tools/build-guide.js
// Needs Node and Playwright (npm i -D playwright && npx playwright install chromium)
// for the phone screenshots. Re-run it after changing the app so line numbers stay right.

const fs = require("fs");
const path = require("path");
const { chromium } = require("playwright");

const ROOT = path.resolve(__dirname, "../..");
const entries = require("./guide-entries.js");
const APP_URL = "file://" + path.join(ROOT, "app/src/main/assets/index.html");

// ---- resolve every entry to a file, line and code snippet ----
const fileCache = {};
const readLines = f => (fileCache[f] ||= fs.readFileSync(path.join(ROOT, f), "utf8").split("\n"));
for (const e of entries) {
  const lines = readLines(e.file);
  const i = lines.findIndex(l => l.includes(e.find));
  if (i < 0) throw new Error(`Guide entry "${e.id}": can't find ${JSON.stringify(e.find)} in ${e.file}`);
  e.line = i + 1;
  e.code = lines.slice(i, i + (e.lines || 1)).map(l => l.length > 220 ? l.slice(0, 217) + "…" : l);
  e.colors = [...new Set(e.code.join("\n").match(/#[0-9a-fA-F]{6}\b/g) || [])].slice(0, 16);
}
const byId = Object.fromEntries(entries.map(e => [e.id, e]));

// ---- screens with numbered hotspots: [selector, entry id] ----
const SCREENS = [
  { id: "today", label: "Today", prep: async p => { await p.click('[data-act=tab][data-v=today]'); await markSome(p); },
    spots: [[".datehead .big", "today-date"], ["header [data-act=new-habit]", "habits-form"], [".day-switch", "today-switch"], [".tally", "today-tally"],
      [".habit-card .name", "today-row"], [".mark-btns", "today-marks"], [".week-dots", "today-dots"], [".invite", "journal-today"], ["nav.tabs", "nav-tabs"]] },
  { id: "sheet", label: "Month: Sheet", prep: async p => { await p.click('[data-act=tab][data-v=month]'); await p.click('[data-act=month-view][data-v=grid]'); },
    spots: [[".month-nav .label", "month-picker"], [".seg", "month-view"], [".sheet tbody .hname", "sheet-name"], [".sheet .cell.d", "sheet-cell"],
      [".sheet thead th.today", "sheet-today"], [".sheet tbody .pct", "data-stats"]] },
  { id: "calendar", label: "Month: Calendar", prep: async p => { await p.click('[data-act=month-view][data-v=calendar]'); },
    spots: [[".cal-pick select", "month-calendar"], [".cal .day.j", "month-calendar-size"], [".scale", "color-heat"], [".heat-sum", "month-year"], [".year-wrap", "month-year"]] },
  { id: "journal", label: "Journal", prep: async p => { await p.click('[data-act=tab][data-v=journal]'); },
    spots: [["header [data-act=write]", "journal-writer"], [".search", "journal-view"], [".jrow", "journal-view"]] },
  { id: "writer", label: "Writing page", prep: async p => { await p.click("header [data-act=write]"); await p.waitForTimeout(450); await p.evaluate(() => document.activeElement.blur()); },
    spots: [[".w-title", "journal-title"], [".prompts", "journal-prompts"], [".w-body", "journal-paper"]],
    after: async p => { await p.click('[data-w=done]'); await p.waitForTimeout(300); } },
  { id: "insights", label: "Month: Insights", prep: async p => { await p.click('[data-act=tab][data-v=month]'); await p.click('[data-act=month-view][data-v=insights]'); },
    spots: [[".kpis", "insights-kpi"], [".line-chart", "insights-line"], [".hbar", "color-habits"], [".streak-table", "data-stats"], [".year-wrap", "insights-year"]] },
  { id: "money", label: "Money", prep: async p => { await p.click('[data-act=tab][data-v=money]'); await p.click('[data-act=msub][data-v=spends]'); },
    spots: [[".spent .big", "money-big"], [".month-nav .label", "money-picker"], [".meter", "money-meter"], [".mstats", "money-stats"], [".erow .ico", "money-icons"], [".erow .t", "money-rows"],
      ["header [data-act=add-spend]", "money-sheet"], [".sync-chip", "money-sync-chip"], ["header [data-act=settings]", "settings-gear"]] },
  { id: "money-charts", label: "Money: Charts", prep: async p => { await p.click('[data-act=msub][data-v=charts]'); },
    spots: [[".kpis", "money-charts"], [".donut", "money-colors"], ["[data-act=msub][data-v=charts]", "money-view"]],
    after: async p => { await p.click('[data-act=msub][data-v=spends]'); } },
  { id: "money-months", label: "Money: pick a month", prep: async p => { await p.click('[data-act=money-pick]'); await p.waitForTimeout(450); },
    spots: [[".mp.now", "money-month-grid"], [".mp-grid", "money-picker"]],
    after: async p => { await p.evaluate(() => closeSheet(true)); await p.waitForTimeout(200); } },
  { id: "money-add", label: "Money: add a spend", prep: async p => { await p.click('header [data-act=add-spend]'); await p.waitForTimeout(450); await p.evaluate(() => document.activeElement.blur()); },
    spots: [[".amount-in", "money-amount-size"], [".catpick", "money-add"]],
    after: async p => { await p.evaluate(() => closeSheet(true)); await p.waitForTimeout(200); } },
  { id: "habits", label: "Settings", prep: async p => { await p.click('[data-act=tab][data-v=today]'); await p.click('[data-act=settings]'); await p.click('[data-act=fold][data-v=habits]'); },
    spots: [[".reorder", "habits-view"], [".emoji", "habits-emojis"], ['[data-act="theme"]', "habits-defaults"], ['[data-act="lock-on"]', "sec-pin"],
      ['[data-act="backup"]', "sec-backup"], ['[data-act="export-csv"]', "data-csv"], ['[data-act="wipe"]', "sec-protected"],
      ['[data-act="jlock-on"]', "journal-lock-setup"], ["#money-settings", "settings-money"], [".dens-pick", "money-density"], [".tile-pick", "today-tiles"]] },
  { id: "journal-locked", label: "Journal (locked)", prep: async p => {
      await p.evaluate(() => { db.journalSec = { hash: "x", salt: "x", iter: 1, len: 4 }; journalOpen = false; });
      await p.click('[data-act=tab][data-v=today]'); await p.click('[data-act=tab][data-v=journal]'); },
    spots: [[".jlock-ic", "journal-lock-screen"], [".jlock .btn", "sec-journal"]] },
  { id: "wifi", label: "Wi-Fi mode (phone)", prep: async p => {
      await p.evaluate(() => { Android.lanStatus = () => JSON.stringify({ running: true, port: 8080, code: "482913", urls: ["http://192.168.1.5:8080"], paired: 1, active: 1 });
        Android.batteryUnrestricted = () => false; ui.tab = "settings"; render(); });
      await p.evaluate(() => document.getElementById("lan-settings").scrollIntoView()); },
    spots: [["#lan-settings", "wifi-settings"], ["[data-act=lan-stop]", "wifi-start"], ["[data-act=lan-battery]", "wifi-battery"]],
    after: async p => { await p.evaluate(() => { delete Android.lanStatus; delete Android.batteryUnrestricted; ui.tab = "today"; render(); }); } },
  { id: "laptop-today", label: "Laptop: Today", wide: true, prep: async p => { await p.click('[data-act=tab][data-v=today]'); },
    spots: [["nav.tabs", "web-sidebar"], [".t-main", "web-today"], [".t-side", "web-today"], ["header.top", "web-sizes"]] },
  { id: "laptop-month", label: "Laptop: Month", wide: true, prep: async p => { await p.click('[data-act=tab][data-v=month]'); await p.click('[data-act=month-view][data-v=grid]'); },
    spots: [["nav.tabs .on", "web-sidebar"], [".sheet tbody .hname", "sheet-name"], [".seg", "month-view"]] },
  { id: "laptop-writer", label: "Laptop: journal writer", wide: true, prep: async p => { await p.evaluate(() => { delete db.journalSec; journalOpen = true; const e = db.journal[db.journal.length - 1]; ui.tab = "journal"; render(); openWriter(e ? e.id : null, todayKey()); }); await p.waitForTimeout(450); await p.evaluate(() => document.activeElement.blur()); },
    spots: [[".w-scroll", "web-writer"], [".w-title", "journal-title"]],
    after: async p => { await p.click('[data-w=done]'); await p.waitForTimeout(300); } },
  { id: "laptop-dialog", label: "Laptop: a dialog", wide: true, prep: async p => { await p.click('nav [data-act=new-habit]'); await p.waitForTimeout(450); await p.evaluate(() => document.activeElement.blur()); },
    spots: [[".sheet-modal", "web-dialogs"]],
    after: async p => { await p.evaluate(() => closeSheet(true)); await p.waitForTimeout(200); } },
  { id: "laptop-pair", label: "Laptop: pairing with the phone", wide: true, prep: async p => { await p.evaluate(() => showPair()); await p.waitForTimeout(200); },
    spots: [["#pairCode", "wifi-pair"], [".lock-brand", "wifi-pair-page"]],
    after: async p => { await p.evaluate(() => { signEl.remove(); signEl = null; locked = false; document.querySelector("nav.tabs").style.visibility = ""; render(); }); } },
];
async function markSome(p) {
  await p.locator('[data-act=mark][data-v="1"]').nth(0).click();
  await p.locator('[data-act=mark][data-v="1"]').nth(1).click();
  await p.locator('[data-act=mark][data-v="0"]').nth(2).click();
  await p.waitForTimeout(400);
}

async function shoot() {
  const browser = await chromium.launch();
  const out = {};
  for (const theme of ["light", "dark"]) {
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, colorScheme: theme });
    const p = await ctx.newPage();
    await p.addInitScript(() => { window.Android = {}; });   // run as the phone app, not the website
    await p.goto(APP_URL);
    await p.click("[data-act=demo]");
    await p.waitForTimeout(2000); // let the toast fade
    for (const s of SCREENS) {
      await p.setViewportSize(s.wide ? { width: 1440, height: 900 } : { width: 390, height: 844 });
      await p.evaluate(w => { document.documentElement.classList.toggle("web", w); renderTabs(); }, !!s.wide);
      await s.prep(p);
      await p.evaluate(() => window.scrollTo(0, 0));
      const h = await p.evaluate(() => Math.max(844, document.documentElement.scrollHeight));
      if (!s.wide) await p.setViewportSize({ width: 390, height: Math.min(h, 2400) });
      await p.waitForTimeout(250);
      const spots = [];
      for (const [sel, id] of s.spots) {
        if (!byId[id]) throw new Error(`Screen ${s.id}: unknown entry ${id}`);
        const box = await p.locator(sel).first().boundingBox().catch(() => null);
        if (box) spots.push({ id, x: box.x, y: box.y, w: box.width, h: box.height });
        else console.warn(`  (no element for ${sel} on ${s.id})`);
      }
      const img = (await p.screenshot({ type: "jpeg", quality: 78 })).toString("base64");
      const vh = await p.evaluate(() => window.innerHeight);
      out[s.id] ||= { label: s.label, spots, h: vh, w: s.wide ? 1440 : 390 };
      out[s.id][theme] = "data:image/jpeg;base64," + img;
      if (s.after) await s.after(p);
    }
    await ctx.close();
  }
  // widget gallery: the picker pictures on a wallpaper, one per widget
  const WP = path.join(ROOT, "app/src/main/res/drawable-nodpi");
  const gal = [["wp_list.png", "widget-list", 260], ["wp_wheel_4x2.png", "widget-wheel", 180], ["wp_money.png", "widget-money", 180],
    ["wp_spend.png", "widget-spend", 96], ["wp_day.png", "widget-day", 110], ["wp_journal.png", "widget-data", 140]];
  const gp = await (await browser.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 2 })).newPage();
  await gp.setContent(`<body style="margin:0;padding:18px 16px;background:linear-gradient(160deg,#6d84d8,#b98ab8 55%,#e7b27a);font:600 13px sans-serif;color:#fff">` +
    gal.map(([f, id, h], i) => `<img id="g${i}" style="display:block;width:340px;height:${h}px;object-fit:contain;margin:0 auto 16px" src="data:image/png;base64,${fs.readFileSync(path.join(WP, f)).toString("base64")}">`).join("") + `</body>`);
  const gh = await gp.evaluate(() => document.body.scrollHeight + 10);
  await gp.setViewportSize({ width: 390, height: gh });
  const gspots = [];
  for (let i = 0; i < gal.length; i++) { const b = await gp.locator("#g" + i).boundingBox(); gspots.push({ id: gal[i][1], x: b.x, y: b.y, w: b.width, h: b.height }); }
  const gimg = "data:image/jpeg;base64," + (await gp.screenshot({ type: "jpeg", quality: 80 })).toString("base64");
  out.widgets = { label: "Home screen widgets", spots: gspots, h: gh, light: gimg, dark: gimg };
  await browser.close();
  return out;
}

const esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));

(async () => {
  const shots = await shoot();
  const template = fs.readFileSync(path.join(__dirname, "guide-template.html"), "utf8");
  const data = { entries, screens: [...SCREENS, { id: "widgets", label: "Home screen widgets" }].map(s => ({ id: s.id, label: s.label, ...shots[s.id] })), built: new Date().toISOString().slice(0, 10) };
  const html = template.replace("/*__DATA__*/null", JSON.stringify(data).replace(/</g, "\\u003c"));
  fs.writeFileSync(path.join(ROOT, "docs/index.html"), html);
  console.log(`docs/index.html written: ${entries.length} topics, ${SCREENS.length + 1} screens, ${(html.length / 1024).toFixed(0)} KB`);
})().catch(e => { console.error(e.message); process.exit(1); });

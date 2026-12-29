/* A portal that stops answering (HTTP 502) while its catalog is read: js/stalker.js in a small world of its own.
   node tools/portal-check.js [app/js folder]. Time runs 2000 times faster. */
var fs = require("fs"), vm = require("vm"), path = require("path"), dir = process.argv[2] || path.join(__dirname, "..", "app", "js"), bad = 0;
var CATS = 3, PAGES = 40, PER = 14, ALL = CATS * PAGES * PER;
function world(down) {
    var w = { asked: 0, failed: 0, log: [], vt: 0 };
    var g = { console: console, JSON: JSON, Promise: Promise, Math: Math, Date: Date, encodeURIComponent: encodeURIComponent, decodeURIComponent: decodeURIComponent, Intl: Intl, clearTimeout: clearTimeout,
              setTimeout: function (f, ms) { return setTimeout(f, Math.ceil((ms || 0) / 2000)); }, Image: function () {} };
    g.window = g; g.global = g; g.self = g; g.T = function (s, o) { return String(s).replace(/\{(\w+)\}/g, function (a, k) { return o && o[k]; }); };
    var store = {};
    g.TV = { log: function (s) { w.log.push(s); }, t: g.T, load: function (k, d) { return k in store ? store[k] : d; }, save: function (k, v) { store[k] = v; }, pref: function () {}, redact: function (s) { return s; }, player: { current: function () { return null; } }, clock: { zone: function () { return "Europe/Paris"; } }, data: {},
        helper: { ready: function () { return Promise.resolve(); }, sget: function (url) {
            var q = {}; url.split("?")[1].split("&").forEach(function (p) { var a = p.split("="); q[a[0]] = decodeURIComponent(a[1] || ""); });
            return new Promise(function (ok, no) { setTimeout(function () {
                function js(o) { ok(JSON.stringify({ js: o })); }
                if (q.action === "handshake") return js({ token: "t" });
                if (q.action === "get_profile") return js({ id: 1, status: 0 });
                if (q.action === "get_categories") return js(q.type === "vod" ? [1, 2, 3].map(function (i) { return { id: String(i), title: "Movies " + i }; }) : []);
                if (q.action === "get_all_channels") return js({ data: [{ id: "1", name: "One", cmd: "x", number: "1", tv_genre_id: "1", logo: "http://h/1.png" }] });
                if (q.action === "get_genres") return js([{ id: "1", title: "News" }]);
                if (q.action !== "get_ordered_list" || q.type !== "vod") return js({});
                var c = +q.category, p = +q.p; w.asked++;
                if (down(w, c, p)) { w.failed++; var e = new Error("HTTP 502"); e.status = 502; return no(e); }
                var d = []; for (var i = 0; i < PER && p <= PAGES; i++) { var n = (p - 1) * PER + i; d.push({ id: c + "_" + n, name: "Film " + c + " " + n, cmd: "f" + n, added: new Date(1.79e12 - n * 36e5).toISOString().slice(0, 19).replace("T", " ") }); }
                js({ total_items: PAGES * PER, max_page_items: PER, data: d });
            }, 1); });
        } } };
    vm.createContext(g);
    ["smart.js", "stalker.js"].forEach(function (f) { vm.runInContext(fs.readFileSync(path.join(dir, f), "utf8"), g, { filename: f }); });
    w.TV = g.TV; return w;
}
function base() { return { live: { cats: [], chans: [] }, movies: { cats: [], items: [] }, series: { cats: [], items: [] }, failed: {} }; }
var src = { id: "s1", name: "P", type: "stalker", portal: "http://h/c/", mac: "00:1A:79:00:00:01" };
function load(w, prev) { var pr = function () {}; pr.share = function () {}; return w.TV.stalker.load(src, pr, base(), null, false, prev || null, prev || null); }
function uniq(l) { var s = {}; l.forEach(function (x) { s[x.id] = 1; }); return Object.keys(s).length; }
function join(prev, out) { return { live: out.live, movies: { cats: out.movies.cats, items: out.movies.items.concat(prev.movies.items) }, series: { cats: [], items: [] }, tail: out.tail }; }
function is(what, ok, more) { if (!ok) bad++; console.log((ok ? "ok   " : "BAD  ") + what + (more ? "  (" + more + ")" : "")); }
(async function () {
    var w, a, b, c, st;
    w = world(function () { return false; }); a = await load(w); is("a portal that works: every title", uniq(a.movies.items) === ALL, a.movies.items.length + " of " + ALL + ", " + w.asked + " requests");
    // down a while (60 ms here, two minutes for it), then back
    st = 0; w = world(function (o) { if (o.asked === 40) st = Date.now(); return !!st && Date.now() - st < 60; }); a = await load(w);
    is("down two minutes in the middle, then back: every title", uniq(a.movies.items) === ALL, a.movies.items.length + " of " + ALL + ", " + w.failed + " failed requests"); is("  and no title twice", uniq(a.movies.items) === a.movies.items.length);
    // down for good, then a refresh once it is back
    var dead = true; w = world(function (o) { return dead && o.asked > 40; }); a = await load(w);
    is("down for good: it stops asking", w.failed < 60, w.failed + " failed requests"); console.log("      log: " + w.log.filter(function (l) { return /page|portal/.test(l); }).slice(-4).join(" | ").slice(0, 420)); is("  the log is not filled", w.log.filter(function (l) { return /HTTP 502/.test(l); }).length < 12, w.log.filter(function (l) { return /HTTP 502/.test(l); }).length + " lines");
    dead = false; b = join(a, await load(w, a)); is("  the next refresh brings the rest", uniq(b.movies.items) === ALL, uniq(b.movies.items) + " of " + ALL);
    // down during that refresh, then a third one
    dead = true; w = world(function (o) { return dead && o.asked > 40; }); a = await load(w); w.asked = 0; b = join(a, await load(w, a)); var n2 = uniq(b.movies.items); dead = false;
    c = join(b, await load(w, b)); is("down again during the refresh: the one after still brings the rest", uniq(c.movies.items) === ALL, n2 + " then " + uniq(c.movies.items) + " of " + ALL);
    // a few pages that never come, the portal fine otherwise
    w = world(function (o, k, p) { return k === 2 && (p === 7 || p === 21); }); a = await load(w); is("two pages that never come: all the others", uniq(a.movies.items) === ALL - 2 * PER, uniq(a.movies.items) + ", " + w.failed + " failed requests"); is("  not asked for ever", w.failed <= 8);
    // one page that fails, then comes
    var once = 0; w = world(function (o, k, p) { return k === 1 && p === 9 && ++once <= 2; }); a = await load(w); is("a page that failed twice, then comes: every title", uniq(a.movies.items) === ALL, uniq(a.movies.items) + " of " + ALL);
    console.log(bad ? bad + " BAD" : "ALL GOOD"); process.exit(bad ? 1 : 0);
})().catch(function (e) { console.log("BAD  " + e.stack); process.exit(1); });

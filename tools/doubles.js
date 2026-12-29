/* Two functions of the same name in the same place: the second silently replaces the first (3.8.7: the player's bar opened by itself
   each minute on Android TVs). node --expose-internals tools/doubles.js <files>: prints them, and leaves with 1 */
"use strict";
var fs = require("fs"), acorn, bad = 0;
try { acorn = require("internal/deps/acorn/acorn/dist/acorn"); } catch (e) { console.log("skipped: this Node has no parser of its own"); process.exit(0); }
function parse(src) {
    var o = { ecmaVersion: "latest", locations: true, allowReturnOutsideFunction: true };
    try { return acorn.parse(src, o); } catch (e) { o.sourceType = "module"; return acorn.parse(src, o); }
}
process.argv.slice(2).forEach(function (file) {
    var src = fs.readFileSync(file, "utf8").replace(/^#!.*/, ""), tree = parse(src);
    function body(list) {
        var seen = {};
        list.forEach(function (n) {
            if (n.type !== "FunctionDeclaration" || !n.id) return;
            var k = "$" + n.id.name;
            if (seen[k]) { bad++; console.log(file.replace(/\\/g, "/") + ": " + n.id.name + " at lines " + seen[k] + " and " + n.loc.start.line); }
            seen[k] = n.loc.start.line;
        });
    }
    (function walk(n) {
        if (!n || typeof n !== "object") return;
        if (Array.isArray(n)) { n.forEach(walk); return; }
        if ((n.type === "Program" || n.type === "BlockStatement") && n.body) body(n.body);
        Object.keys(n).forEach(function (k) { if (k !== "loc" && n[k] && typeof n[k] === "object") walk(n[k]); });
    })(tree);
});
process.exit(bad ? 1 : 0);

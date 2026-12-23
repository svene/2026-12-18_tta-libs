import {readFileSync, writeFileSync} from "node:fs";
import {pathToFileURL} from "node:url";
// usage: tsx gen.ts <project dir of the TypeScript original> <out.json>
const [root, out] = process.argv.slice(2);
const infra = `${root}/inbound-http-json-vm/src/main/java/org/acme/shop/cross/htmlrender/infra/`;
const {createTranslator} = await import(pathToFileURL(infra + "translator.ts").href);
const catalogs = Object.fromEntries(["en", "de"].map((tag) => [tag, JSON.parse(readFileSync(`${root}/ui-hono/dist/i18n/${tag}.json`, "utf8"))]));
const integers = [0, 1, 2, 5, 21, 1000, 1234567, -1];
const times = ["2026-12-23T06:04:12.123456789Z", "2026-07-01T10:00:00Z", "2026-12-31T23:59:59.999Z", "2026-03-29T01:30:00Z"];
const durations = ["PT1H30M", "PT0S", "PT1S", "PT2S", "PT1M", "PT90M", "PT36H", "P1D", "P2D", "P1DT2H3M4S", "PT1.5S", "PT0.25S", "PT0.001S", "PT0.000000001S",
	"PT1H0.5S", "PT1234567S", "PT1H", "PT5M10S", "-PT1H30M", "-PT0.5S", "P400D", "PT1.0S", "PT1.123456789S", "PT60.000001S"];
const values: unknown[] = [0, 1, 5, 2000, -3, 1234567.891, 0.5, 1e21, 0.1 + 0.2, 123456789012, "0.01", "10", "a<b> & \"c\"", "", true, false, ["EUR", "USD"], [], [1, 2], "e\u0301", "{$x} |\\"];
const strings = ["Miller", "", "<b>&\"'", "Zoë 😀", "{$name}", "1234", "עברית"];
function valuesOf(message: string, name: string): unknown[] {
	const fn = new RegExp(`\\$${name} :(\\w+)`).exec(message)?.[1];
	if (fn === "integer") return [...integers, 1.5, 2.5, "7", "x", null, true];
	if (fn === "time") return [...times, "nonsense"];
	if (fn === "duration") return [...durations, "nonsense"];
	if (name === "inclusive") return [true, false, "true"];
	return ["guests", "name", "item"].includes(name) ? strings : values;
}
const cases: unknown[] = [];
const warn = console.warn;
for (const tag of ["en", "de"]) for (const formatTag of tag === "en" ? ["en", "en-US", "en-GB", "en-CH"] : ["de", "de-DE", "de-CH", "de-AT"]) {
	const translator = createTranslator(catalogs[tag], formatTag);
	const add = (code: string, params: Record<string, unknown>) => {
		let warnings = 0, text;
		console.warn = () => { warnings++; };
		try { text = translator.translate(code, params); } catch (e) { text = "THROWS " + (e as Error).message; }
		cases.push({tag, formatTag, code, params, text, warnings});
	};
	for (const [code, message] of Object.entries<string>(catalogs[tag])) {
		const names = [...new Set([...message.matchAll(/\{?\$(\w+)/g)].map((m) => m[1]))];
		if (names.length === 0) { add(code, {}); continue; }
		const sets = names.map((name) => valuesOf(message, name));
		// Each value of each parameter with two values of the others; every pair for selecting ones.
		names.forEach((name, i) => sets[i].forEach((value) => [0, 1].forEach((other) =>
			add(code, Object.fromEntries(names.map((n, j) => [n, j === i ? value : sets[j][other % sets[j].length]]))))));
		for (const left of names) add(code, Object.fromEntries(names.filter((n) => n !== left).map((n) => [n, sets[names.indexOf(n)][1]])));
		add(code, {});
	}
	for (const n of [0, 1, 5, 1234, 1234567.5, -1, 0.1234]) cases.push({formatTag, formatNumber: n, text: translator.formatNumber(n)});
	for (const iso of times) for (const options of [{timeStyle: "medium"}, {}, {timeStyle: "short"}, {dateStyle: "medium", timeStyle: "short"}])
		cases.push({formatTag, formatDate: iso, options, text: translator.formatDate(iso, options)});
}
for (const style of ["short", "long", "narrow", "digital"]) for (const [tag, formatTag] of [["en", "en"], ["de", "de"], ["de", "de-CH"]]) {
	const messages = {d: `{$d :duration style=${style}}`};
	for (const d of durations) { let text; try { text = createTranslator(messages, formatTag).translate("d", {d}); } catch (e) { text = "THROWS " + (e as Error).message; }
		cases.push({formatTag, message: messages.d, params: {d}, text}); }
}
console.warn = warn;
writeFileSync(out, JSON.stringify({node: process.version, icu: process.versions.icu, timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone, catalogs, cases}));
console.log(cases.length, "cases");

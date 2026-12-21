// Baut desktop/src/main/resources/zones.tsv: Land (ISO2) -> Zeitzonen.
// Quelle: ICU/CLDR aus Node (ab 18, mit vollem ICU), kein Netz.
// Aufruf aus dem Repo: node tools/zones/build_zones.mjs
import { readFileSync, writeFileSync } from "node:fs";

const places = readFileSync("net-diyanet/src/main/assets/official/locations-world.tsv", "utf8");
const countries = [...new Set(places.split("\n").map((l) => l.trim().split("\t")[3]).filter(Boolean))].sort();
// CLDR führt den Kosovo ohne eigene Zeitzone; seine Uhr geht wie die in Belgrad.
const extra = { XK: ["Europe/Belgrade"] };

const lines = [];
for (const cc of countries) {
  const loc = new Intl.Locale(`und-${cc}`);
  const zones = extra[cc] ?? (loc.getTimeZones ? loc.getTimeZones() : loc.timeZones) ?? [];
  if (zones.length === 0) console.warn(`ohne Zeitzone: ${cc}`);
  else lines.push(`${cc}\t${zones.join(",")}`);
}
writeFileSync("desktop/src/main/resources/zones.tsv", lines.join("\n") + "\n");
console.log(`${lines.length} Länder`);

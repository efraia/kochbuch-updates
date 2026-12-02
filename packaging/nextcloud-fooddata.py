#!/usr/bin/env python3
"""Erzeugt nextcloud-app/kochbuch/js/fooddata.mjs aus FoodDb.kt und FoodEmoji.kt (eine Quelle für beide)."""
import json, re, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
food = (root / "shared/src/jvmShared/kotlin/de/bison/kochbuch/food/FoodDb.kt").read_text()
emoji = (root / "shared/src/jvmShared/kotlin/de/bison/kochbuch/food/FoodEmoji.kt").read_text()

cats = re.findall(r'"([^"]+)"', re.search(r"val CATEGORIES = listOf\((.*?)\)", food, re.S).group(1))
raw = re.search(r"STAPLES_RAW = mapOf\((.*?)\n\)", food, re.S).group(1)
staples = [{"name": n.strip(), "category": c} for c, names in re.findall(r'"([^"]+)" to "([^"]+)"', raw) for n in names.split(",")]
rules_src = re.search(r"EMOJI_RULES: List<Pair<String, String>> = listOf\((.*?)\n\)", emoji, re.S).group(1)
rules = re.findall(r'"([^"]+)" to "([^"]+)"', rules_src)
cat_src = re.search(r"CATEGORY_EMOJI = mapOf\((.*?)\n\)", emoji, re.S).group(1)
cat_emoji = dict(re.findall(r'"([^"]+)" to "([^"]+)"', cat_src))

out = root / "nextcloud-app/kochbuch/js/fooddata.mjs"
out.write_text(
    "// Automatisch erzeugt aus FoodDb.kt/FoodEmoji.kt – nicht von Hand ändern (packaging/nextcloud-fooddata.py)\n"
    f"export const CATEGORIES = {json.dumps(cats, ensure_ascii=False)};\n"
    f"export const STAPLES = {json.dumps(staples, ensure_ascii=False)};\n"
    f"export const EMOJI_RULES = {json.dumps(rules, ensure_ascii=False)};\n"
    f"export const CATEGORY_EMOJI = {json.dumps(cat_emoji, ensure_ascii=False)};\n"
)
print(f"{len(cats)} Kategorien, {len(staples)} Lebensmittel, {len(rules)} Symbolregeln → {out}")

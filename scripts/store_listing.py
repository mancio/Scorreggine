#!/usr/bin/env python3
"""Preview, inspect and update the main Play listing without uploading an AAB."""
import argparse
import hashlib
import html
import json
import os
from pathlib import Path
import urllib.error
import urllib.parse
import urllib.request

from play_release import BASE, UPLOAD, discard, open_edit, request

ROOT = Path(__file__).resolve().parents[1]
LOCALES = ("it-IT", "en-US", "pl-PL", "de-DE", "fr-FR", "es-ES", "pt-PT", "sl")
FIELDS = {"title": 30, "shortDescription": 80, "fullDescription": 4000}
SHOTS = ("main", "languages", "exit")
# Emulator captures at 9:16, see .github/workflows/store-screenshots.yml.
SHOT_SIZE = (1080, 1920)


def listings(path=ROOT / "store/listings.json"):
    data = json.loads(path.read_text(encoding="utf-8"))
    if set(data) != set(LOCALES):
        raise ValueError("Missing or unexpected listing languages")
    for language, listing in data.items():
        if set(listing) != set(FIELDS):
            raise ValueError(f"{language}: unexpected or missing field")
        for field, limit in FIELDS.items():
            value = listing[field]
            if not isinstance(value, str) or not value.strip() or len(value) > limit:
                raise ValueError(f"{language}: {field} must have 1–{limit} characters")
    return data


def graphic_files(assets):
    return {
        "icon": [assets / "icon.png"],
        "featureGraphic": [assets / "feature-graphic.png"],
        "phoneScreenshots": [assets / f"{index:02d}-{name}.png"
                             for index, name in enumerate(SHOTS, 1)],
    }


def generate_assets(source, output):
    # Pillow is only required by the offline asset preparation job.
    from PIL import Image, ImageDraw, ImageFont
    output.mkdir(parents=True, exist_ok=True)
    for index, name in enumerate(SHOTS, 1):
        with Image.open(source / f"{name}.png") as original:
            if original.size != SHOT_SIZE:
                raise ValueError(f"Unexpected size of {name}; capture it again before publishing")
            original.convert("RGB").save(output / f"{index:02d}-{name}.png", optimize=True)

    with Image.open(ROOT / "app/src/main/res/drawable-nodpi/poop.png") as picture:
        mascot = picture.convert("RGBA")

    def paste(canvas, size, x, y):
        art = mascot.resize((size, size), Image.Resampling.LANCZOS)
        canvas.paste(art, (x, y), art)

    icon = Image.new("RGBA", (512, 512), "#FFF6E5")
    paste(icon, 448, 32, 32)
    icon.save(output / "icon.png", optimize=True)
    feature = Image.new("RGB", (1024, 500), "#FFF6E5")
    draw = ImageDraw.Draw(feature)
    draw.rounded_rectangle((24, 24, 999, 475), radius=42, outline="#3B2417", width=4)
    # Keep the mascot and the title in the central safe area.
    paste(feature, 320, 352, 40)
    font = ImageFont.truetype("DejaVuSans-Bold.ttf", 75)
    draw.text((512, 402), "Scorreggine", font=font, anchor="mm", fill="#3B2417")
    feature.save(output / "feature-graphic.png", optimize=True)


def preview(source, output):
    data = listings()
    generate_assets(source, output)
    paths = graphic_files(output)
    sections = []
    for language, listing in data.items():
        sections.append(f'<section><h2>{html.escape(language)} · {html.escape(listing["title"])}</h2>'
                        f'<p><strong>{html.escape(listing["shortDescription"])}</strong></p>'
                        f'<p class="description">{html.escape(listing["fullDescription"])}</p></section>')
    shots = "".join(f'<img src="{p.name}" alt="{p.stem}">' for p in paths["phoneScreenshots"])
    (output / "preview.html").write_text(
        '<!doctype html><html lang="it"><meta charset="utf-8"><meta name="viewport" content="width=device-width">'
        '<title>Scorreggine — Anteprima contenuti store</title><style>'
        'body{font:16px system-ui;max-width:980px;margin:32px auto;padding:0 16px;color:#3b2417}'
        'header{display:flex;align-items:center;gap:14px}header img{width:80px;height:80px}'
        '.feature{max-width:100%;height:auto}.shots{display:flex;gap:12px;overflow:auto}'
        '.shots img{width:190px;height:auto;align-self:start;border-radius:8px}'
        'section{border-top:1px solid #ccc;padding:12px 0}.description{white-space:pre-line}</style>'
        '<header><img src="icon.png" alt="Logo"><h1>Scorreggine — anteprima contenuti store</h1></header>'
        '<p>Anteprima locale, non una schermata di Google Play. Le immagini mostrano la versione italiana.</p>'
        '<img class="feature" src="feature-graphic.png" alt="Immagine promozionale"><h2>Screenshot</h2>'
        f'<div class="shots">{shots}</div><h2>Testi nelle otto lingue</h2>{"".join(sections)}</html>',
        encoding="utf-8",
    )
    (output / "listings.json").write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n",
                                          encoding="utf-8")
    print(f"Preview prepared: {len(data)} locales, {len(SHOTS)} phone screenshots, icon and feature graphic")


def summary(message):
    print(message)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as out:
            out.write(message + "\n")


def language_url(url, language):
    return url + "/listings/" + urllib.parse.quote(language, safe="")


def upload_image(edit, language, image_type, path):
    target = f"{UPLOAD}/{edit}/listings/{urllib.parse.quote(language, safe='')}/{image_type}?uploadType=media"
    req = urllib.request.Request(target, data=path.read_bytes(), method="POST", headers={
        "Authorization": "Bearer " + os.environ["PLAY_ACCESS_TOKEN"],
        "Content-Type": "image/png",
    })
    try:
        with urllib.request.urlopen(req, timeout=120) as response:
            result = json.load(response)
    except urllib.error.HTTPError as error:
        raise RuntimeError(f"Play image upload: HTTP {error.code}: {error.read().decode(errors='replace')[:1000]}") from None
    if not result.get("image", {}).get("id"):
        raise RuntimeError(f"Play did not return an image ID for {path.name}")


def image_hash(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def replace_graphics(url, edit, language, assets):
    changes = 0
    for image_type, paths in graphic_files(assets).items():
        endpoint = language_url(url, language) + "/" + image_type
        old = request("GET", endpoint).get("images", [])
        hashes = [image_hash(path) for path in paths]
        if [item.get("sha256", "").lower() for item in old] == hashes:
            continue
        if old:
            request("DELETE", endpoint)
        for path in paths:
            upload_image(edit, language, image_type, path)
        changes += 1
        print(f"{language}: staged {image_type} ({len(paths)} files)")
    return changes


def commit_listing(url, submit=False):
    # By default hold the edit in Publishing overview. When Play refuses that flag, committing
    # also submits every other pending change, so it needs the explicit publish-and-submit mode.
    commit_url = url + ":commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW"
    request("POST", commit_url if submit else commit_url + "&changesNotSentForReview=true")


def remote(mode, assets):
    data = listings()
    if mode != "inspect":
        # Fail before contacting Play if an asset is missing or empty.
        for paths in graphic_files(assets).values():
            for path in paths:
                if not path.is_file() or path.stat().st_size == 0:
                    raise ValueError(f"Missing preview asset: {path.name}")
    edit = open_edit()
    url = BASE + "/" + edit
    committed = False
    try:
        details = request("GET", url + "/details")
        default = details.get("defaultLanguage")
        current = {x["language"]: x for x in request("GET", url + "/listings").get("listings", [])}
        print("Current default language:", default)
        graphics_languages = sorted({"it-IT", default} - {None, ""})
        if mode == "inspect":
            summary("### Current Google Play listing (read only)")
            summary("Default language: " + html.escape(str(default)))
            for lang, item in sorted(current.items()):
                summary(f"- {html.escape(lang)}: {html.escape(item.get('title', ''))} — "
                        f"{html.escape(item.get('shortDescription', ''))}")
            # Include the full existing descriptions and preview URLs in a JSON artifact.
            audit = {"defaultLanguage": default, "listings": list(current.values()), "images": {}}
            for lang in graphics_languages:
                audit["images"][lang] = {}
                for image_type in graphic_files(assets):
                    images = request("GET", language_url(url, lang) + "/" + image_type).get("images", [])
                    audit["images"][lang][image_type] = images
                    summary(f"- {html.escape(lang)} / {image_type}: {len(images)} images")
            assets.mkdir(parents=True, exist_ok=True)
            (assets / "current-listing.json").write_text(json.dumps(audit, ensure_ascii=False, indent=2),
                                                         encoding="utf-8")
            return

        if default not in data:
            raise ValueError(f"Default language {default!r} is not in the managed listing set. "
                             "Add its copy before publishing; the default language is never changed.")
        changed = 0
        for language, listing in data.items():
            existing = current.get(language, {})
            if all(existing.get(key) == value for key, value in listing.items()):
                continue
            # Preserve any existing localized promo video; never delete other locales.
            body = {**listing, "language": language}
            if existing.get("video"):
                body["video"] = existing["video"]
            request("PUT", language_url(url, language), body)
            changed += 1
            print(f"{language}: staged localized text")
        for language in graphics_languages:
            changed += replace_graphics(url, edit, language, assets)
        if not changed:
            summary("Store listing already matches the prepared content. Nothing committed.")
            return
        request("POST", url + ":validate")
        commit_listing(url, submit=mode == "publish-and-submit")
        committed = True
        summary("Store listing changes committed. Check Publishing overview in Play Console "
                "and send for review if required. No AAB or release track was changed.")
    finally:
        if not committed:
            discard(url)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("preview", "inspect", "publish", "publish-and-submit"))
    parser.add_argument("--source", type=Path, default=ROOT / "store/source")
    parser.add_argument("--assets", type=Path, default=ROOT / "build/store-listing")
    args = parser.parse_args()
    if args.mode == "preview":
        preview(args.source, args.assets)
    else:
        remote(args.mode, args.assets)


if __name__ == "__main__":
    main()

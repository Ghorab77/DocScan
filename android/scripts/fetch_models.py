"""Downloads the OCR models and PDF fonts bundled into the APK.

Models: PaddleOCR PP-OCRv5 mobile (Apache-2.0), official ONNX exports on Hugging Face.
Page corners: DocQuadNet-256 from MakeACopy (Apache-2.0), ONNX Runtime format, pinned to the
        commit before MakeACopy moved to NCNN (same trained weights; see assets/docquad/NOTICE).
Fonts:  Noto Sans + Noto Sans Arabic for PDFs; Inter (English) and Cairo (Arabic) for the interface
        (all SIL Open Font License). Google Fonts ships the last two as variable files only, so
        the four weights the app uses are cut from them here.

Run from anywhere:  pip install pyyaml fonttools && python android/scripts/fetch_models.py
"""
import hashlib
import io
import json
import pathlib
import urllib.request

import yaml  # pip install pyyaml
from fontTools import subset  # pip install fonttools
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

ASSETS = pathlib.Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "assets"
HF = "https://huggingface.co/PaddlePaddle/{}/resolve/main/{}"
NOTO = "https://github.com/notofonts/notofonts.github.io/raw/main/fonts/{0}/hinted/ttf/{0}-Regular.ttf"

MODELS = {
    "det.onnx": (HF.format("PP-OCRv5_mobile_det_onnx", "inference.onnx"),
                 "a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d"),
    "rec.onnx": (HF.format("arabic_PP-OCRv5_mobile_rec_onnx", "inference.onnx"),
                 "799113ebf267fbe742deb99eb36e8d42c9ddc5291ceacf92add41b4d52a59110"),
}
# DocQuadNet-256 trained weights, ONNX Runtime format (assets/docquad/).
DOCQUAD = {
    "docquadnet256_trained_opset17.ort": (
        "https://raw.githubusercontent.com/egdels/makeacopy/a72a7cfd9edeec888f6d02efad4f74790fc80777/"
        "app/src/main/assets/docquad/docquadnet256_trained_opset17.ort",
        "f0f2f52d7d79ff02d346c8f9d0c9e903407366aeea1747cdcff160c401e3e72a"),
}
REC_CONFIG = HF.format("arabic_PP-OCRv5_mobile_rec_onnx", "inference.yml")
FONTS = ["NotoSans", "NotoSansArabic"]
# Interface fonts, variable files from a fixed google/fonts commit: url, sha256, axes to pin.
GOOGLE_FONTS = "https://raw.githubusercontent.com/google/fonts/99c71a05dd6b9e1224bd42d3ecef52ad91f72f65/ofl/"
UI_FONTS = {
    "cairo": (GOOGLE_FONTS + "cairo/Cairo%5Bslnt%2Cwght%5D.ttf",
              "667c987182391c91f4e57a2f455b1794fb5e3ee6ca4ef3383e86bb690fa9c964", {"slnt": 0}),
    "inter": (GOOGLE_FONTS + "inter/Inter%5Bopsz%2Cwght%5D.ttf",
              "29160a80ff49ddcab2c97711247e08b1fab27a484a329ce8b813d820dc559031", {"opsz": 14}),
}
UI_WEIGHTS = {"regular": 400, "medium": 500, "semibold": 600, "bold": 700}
# Inter also draws Greek and Cyrillic, which the app has no text in (Android falls back to its own
# font for those). Kept: Latin with every extension, marks, punctuation, currency, arrows, maths, shapes.
INTER_KEEP = [(0x20, 0x24F), (0x2B0, 0x36F), (0x1E00, 0x1EFF), (0x2000, 0x22FF), (0x2460, 0x27BF),
              (0x2C60, 0x2C7F), (0xA720, 0xA7FF), (0xFB00, 0xFB06), (0xFFFD, 0xFFFD)]
# Cairo asks for a 1.87 em line. Compose's lineHeight cannot shrink that for one-line text (it pads the
# first and last line back to the font's own height), so the file itself gets a 1.5 em line; Common.kt
# opens it to 1.6 em, centred. Split measured on the app's Arabic strings: the highest ink is 1.00 em
# above the baseline (bold) and the lowest 0.505 em below (bold two-stroke kasra, as in "jarin").
CAIRO_LINE = (1.04, 0.46)  # em above, em below the baseline
RES_FONT = ASSETS.parent / "res" / "font"


def get(url: str) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "docscan-build"})
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


def ui_fonts() -> None:
    """Writes res/font/{cairo,inter}_{regular,medium,semibold,bold}.ttf."""
    RES_FONT.mkdir(parents=True, exist_ok=True)
    for old in RES_FONT.glob("plex_*.ttf"):
        old.unlink()
    for family, (url, sha, axes) in UI_FONTS.items():
        data = get(url)
        digest = hashlib.sha256(data).hexdigest()
        if digest != sha:
            raise SystemExit(f"{family}: unexpected sha256 {digest}")
        for name, weight in UI_WEIGHTS.items():
            font = TTFont(io.BytesIO(data), recalcTimestamp=False)
            font = instancer.instantiateVariableFont(font, {**axes, "wght": weight}, updateFontNames=False)
            font["OS/2"].usWeightClass = weight
            if family == "cairo":
                bound_line(font, *CAIRO_LINE)
            else:
                cutter = subset.Subsetter()
                cutter.populate(unicodes=[c for a, b in INTER_KEEP for c in range(a, b + 1)])
                cutter.subset(font)
            target = RES_FONT / f"{family}_{name}.ttf"
            font.save(target)
            print("ui font", target.name, target.stat().st_size)


def bound_line(font: TTFont, above: float, below: float) -> None:
    """Sets the font's own line: [above] and [below] the baseline, in em."""
    em = font["head"].unitsPerEm
    hhea, os2 = font["hhea"], font["OS/2"]
    hhea.ascent = os2.sTypoAscender = round(above * em)
    hhea.descent = os2.sTypoDescender = -round(below * em)
    hhea.lineGap = os2.sTypoLineGap = 0


def main() -> None:
    ocr = ASSETS / "ocr"
    fonts = ASSETS / "fonts"
    ocr.mkdir(parents=True, exist_ok=True)
    fonts.mkdir(parents=True, exist_ok=True)

    docquad = ASSETS / "docquad"
    docquad.mkdir(parents=True, exist_ok=True)
    files = [(ocr / n, v) for n, v in MODELS.items()] + [(docquad / n, v) for n, v in DOCQUAD.items()]
    for target, (url, sha) in files:
        name = target.name
        if target.exists() and hashlib.sha256(target.read_bytes()).hexdigest() == sha:
            print("ok  ", name)
            continue
        data = get(url)
        digest = hashlib.sha256(data).hexdigest()
        if digest != sha:
            raise SystemExit(f"{name}: unexpected sha256 {digest}")
        target.write_bytes(data)
        print("got ", name, len(data))

    config = yaml.safe_load(get(REC_CONFIG))
    chars = config["PostProcess"]["character_dict"]
    (ocr / "dict.json").write_text(json.dumps(chars, ensure_ascii=False), encoding="utf-8")
    print("dict", len(chars), "characters")

    for font in FONTS:
        target = fonts / f"{font}-Regular.ttf"
        if not target.exists():
            target.write_bytes(get(NOTO.format(font)))
        print("font", target.name)

    ui_fonts()


if __name__ == "__main__":
    main()

"""Downloads the OCR models and PDF fonts bundled into the APK.

Models: PaddleOCR PP-OCRv5 mobile (Apache-2.0), official ONNX exports on Hugging Face.
Page corners: DocQuadNet-256 from MakeACopy (Apache-2.0), ONNX Runtime format, pinned to the
        commit before MakeACopy moved to NCNN (same trained weights; see assets/docquad/NOTICE).
Fonts:  Noto Sans + Noto Sans Arabic for PDFs, IBM Plex Sans Arabic for the interface (SIL Open Font License).

Run from anywhere:  python android/scripts/fetch_models.py
"""
import hashlib
import json
import pathlib
import urllib.request

import yaml  # pip install pyyaml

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
# Interface font (Arabic + Latin), SIL Open Font License. Android resource names must be lowercase.
PLEX = "https://github.com/google/fonts/raw/main/ofl/ibmplexsansarabic/IBMPlexSansArabic-{}.ttf"
UI_FONTS = {"Regular": "plex_regular", "Medium": "plex_medium", "SemiBold": "plex_semibold", "Bold": "plex_bold"}
RES_FONT = ASSETS.parent / "res" / "font"


def get(url: str) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "docscan-build"})
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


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

    RES_FONT.mkdir(parents=True, exist_ok=True)
    for weight, name in UI_FONTS.items():
        target = RES_FONT / f"{name}.ttf"
        if not target.exists():
            target.write_bytes(get(PLEX.format(weight)))
        print("ui font", target.name)


if __name__ == "__main__":
    main()

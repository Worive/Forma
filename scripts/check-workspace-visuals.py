"""Check saved Horizon-QA captures at 1920x1080, default scale and textures."""

import argparse
from pathlib import Path
from statistics import mean
from xml.etree import ElementTree

from PIL import Image, ImageChops, ImageStat


def capture(report, name):
    paths = list((report / "artifacts").glob(f"forma_*/{name}.png"))
    if len(paths) != 1:
        raise SystemExit(f"{report}: expected one {name}.png, found {len(paths)}")
    with Image.open(paths[0]) as image:
        if image.size != (1920, 1080):
            raise SystemExit(f"{paths[0]}: unexpected size {image.size}")
        rgb = image.convert("RGB")
        if ImageStat.Stat(rgb.convert("L")).stddev[0] < 5:
            raise SystemExit(f"{paths[0]}: nearly blank capture")
        return rgb


def row_contrast(image):
    # Horizontal mortar joints darken entire rows even as lighting changes.
    rows = image.convert("L").resize((1, image.height))
    return ImageStat.Stat(rows).stddev[0]


def check_isolated_glass(report):
    # A light blue glass block over gold should retain yellow and introduce a blue tint.
    cell = (803, 514, 850, 560)
    covered, gold, restored = [
        ImageStat.Stat(capture(report, name).crop(cell)).mean
        for name in ("glass-over-gold", "glass-removed", "glass-restored")
    ]
    if min(gold[:2]) < gold[2] + 60:
        raise SystemExit("Cutaway did not expose the gold floor.")
    for red, green, blue in (covered, restored):
        if min(red, green) < blue + 10 or blue < gold[2] + 25:
            raise SystemExit("Expected visible gold through tinted glass.")
    print("Passed isolated glass, cut and restore checks.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("report", type=Path)
    parser.add_argument("--pair-report", type=Path, help="focused workspaceImpact rerun")
    args = parser.parse_args()
    pair = args.pair_report or args.report
    for report in {args.report, pair}:
        suite = ElementTree.parse(report / "TEST-horizonqa.xml").getroot()
        if int(suite.attrib["tests"]) < 1 or any(
            int(suite.attrib[key]) for key in ("errors", "failures", "skipped")
        ):
            raise SystemExit(f"{report}: incomplete or failing suite")

    names = """partial-mask masked-replace edit-mask large-fill unloaded-fill local-fill
               gradient-pattern after-switch isolated filtered library picker-focus
               confirm-overwrite guide-review guide-complete""".split()
    for name in names:
        capture(args.report, name)

    current = not args.pair_report or (args.report / "artifacts" / "forma_WorkspaceTests.isolationScale").is_dir()
    if (args.report / "artifacts" / "forma_WorkspaceTests.isolatedGlass").is_dir():
        check_isolated_glass(args.report)
    if current:
        capture(args.report, "pattern-blocks")
        # From directly above the platform, the center changes from stone to gold.
        cell = (943, 578, 977, 602)
        stone_rgb, gold_rgb, sparse_rgb = [
            ImageStat.Stat(capture(args.report, name).crop(cell)).mean
            for name in ("million", "refreshed", "sparse")
        ]
        if max(stone_rgb) - min(stone_rgb) > 30 or min(stone_rgb) < 70:
            raise SystemExit("Expected the stone platform in the large selection.")
        for red, green, blue in (gold_rgb, sparse_rgb):
            if min(red, green) < blue + 60:
                raise SystemExit("Expected a visible gold block after the world update.")
        if max(ImageStat.Stat(capture(args.report, "sparse").crop((815, 530, 855, 560))).mean) > 65:
            raise SystemExit("Unselected terrain remains in the sparse view.")
        print("Passed large selection, live refresh and sparse isolation checks.")

    center = (810, 465, 1110, 735)
    preview = capture(pair, "ready-replace").crop(center)
    original = capture(pair, "original").crop(center)
    isolated = capture(args.report, "isolated").crop(center)
    # Older captures can show stone bricks before the Undo packet reaches the client.
    if min(ImageStat.Stat(isolated).mean) < 70 or row_contrast(isolated) < 1:
        raise SystemExit("Move hid the isolated platform.")
    if current and row_contrast(isolated) > 6:
        raise SystemExit("Expected visible stone when entering isolation from Move.")
    delta = mean(ImageStat.Stat(ImageChops.difference(preview, original)).mean)
    brick, stone = row_contrast(preview), row_contrast(original)
    red, green, blue = ImageStat.Stat(original).mean
    print(f"Mean RGB difference {delta:.1f}, row contrast {brick:.1f} -> {stone:.1f}")
    if green > max(red, blue) + 10:
        raise SystemExit("Original looks like grass. Check chunk restoration.")
    if delta < 10 or brick < 7 or stone > 6:
        raise SystemExit("Expected textured stone bricks followed by plain stone.")
    print(f"Passed {len(names)} workflow captures and the Replace pair.")


if __name__ == "__main__":
    main()

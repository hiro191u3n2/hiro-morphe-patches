"""Create temporary pixel-observation classes. Only the selected draw commands are masked."""
from pathlib import Path
import sys

out, previous_path, current_path = map(Path, sys.argv[1:])
package = "package app.hiro.yahooweather.card;"
inputs = [
    (previous_path, "qa.baseline", False),
    (previous_path, "qa.layers.old", True),
    (current_path, "qa.layers.latest", True),
]
for source, destination, masks in inputs:
    code = source.read_text()
    if code.count(package) != 1:
        raise RuntimeError("Unexpected renderer package")
    code = code.replace(package, f"package {destination};")
    if masks:
        edits = {
            "public final class WeatherCard {": "public final class WeatherCard {\n    public static int hidden;",
            "canvas.drawText(timeText,": "if ((hidden & 1) == 0) canvas.drawText(timeText,",
            "canvas.drawText(number, x, baseline,": "if ((hidden & (1 << (12+metric))) == 0) canvas.drawText(number, x, baseline,",
            "canvas.drawText(suffix, x + (numberW + gap) * fit,":
                    "if ((hidden & (1 << (12+metric))) == 0) canvas.drawText(suffix, x + (numberW + gap) * fit,",
            "drawIcon(metric,": "if ((hidden & (1 << metric)) == 0) drawIcon(metric,",
            "canvas.drawText(LABELS[metric],":
                    "if ((hidden & (1 << (6+metric))) == 0) canvas.drawText(LABELS[metric],",
        }
        for before, after in edits.items():
            if code.count(before) != 1:
                raise RuntimeError("Unexpected renderer shape at " + before)
            code = code.replace(before, after)
    file = out.joinpath(*destination.split("."), "WeatherCard.java")
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(code)

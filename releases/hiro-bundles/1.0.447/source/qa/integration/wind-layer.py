from pathlib import Path
import sys
src,dst=map(Path,sys.argv[1:])
s=src.read_text()
def edit(before,after):
    global s
    if s.count(before)!=1: raise ValueError(before)
    s=s.replace(before,after)
edit("package app.hiro.yahooweather.card;", "package qa.windlayer;")
edit("public final class WeatherCard {", "public final class WeatherCard {\n    public static int mode;")
sig="// Keep the icon on the label line so a five-character sunset has the full column."
edit(sig,"if (mode == 2 && metric != 2) return;\n            "+sig)
edit("canvas.drawText(LABELS[metric],","if (mode == 2) return;\n            canvas.drawText(LABELS[metric],")
sig="void drawIcon(int metric, float x, float y, float size, Integer wind, String reading) {"
edit(sig,sig+"\n            if (mode == 1 && metric == 2) return;")
edit("canvas.drawPath(p, paint);\n                    if (wind", "if (mode != 2) canvas.drawPath(p, paint);\n                    if (wind")
dst.parent.mkdir(parents=True,exist_ok=True)
dst.write_text(s)

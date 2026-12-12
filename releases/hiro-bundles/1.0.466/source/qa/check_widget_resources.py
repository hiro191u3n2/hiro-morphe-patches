"""Check the compiled, linked widget resources in the APK that Morphe produced."""
import argparse
import re
import subprocess
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("aapt2")
parser.add_argument("original")
parser.add_argument("patched")
args = parser.parse_args()


def dump(*options):
    return subprocess.check_output([args.aapt2, "dump", *options], text=True)


def resource_names(apk):
    return dict(re.findall(r"^    resource (0x[0-9a-f]+) ([^\s]+)", dump("resources", apk), re.M))


def xml(apk, path):
    rows = dump("xmltree", "--file", path, apk).splitlines()
    stack = []
    root = None
    for row in rows:
        element = re.fullmatch(r"( *)E: (\S+) \(line=\d+\)", row)
        if element:
            depth = len(element[1])
            node = ET.Element(element[2])
            while stack and stack[-1][0] >= depth:
                stack.pop()
            if stack:
                stack[-1][1].append(node)
            else:
                root = node
            stack.append((depth, node))
            continue
        attribute = re.fullmatch(r"\s*A: (?:http://schemas.android.com/apk/res/android:)?([^=(]+)(?:\(0x[0-9a-f]+\))?=(.*)", row)
        if attribute:
            stack[-1][1].set(attribute[1], attribute[2].split(' (Raw: ')[0].strip('"'))
    assert root is not None, path
    return root


def app_widgets(manifest):
    return {receiver.get("name"): receiver for receiver in manifest.findall("application/receiver")
            if receiver.find("meta-data[@name='android.appwidget.provider']") is not None}


def same_component(a, b):
    assert (a.tag, a.attrib) == (b.tag, b.attrib), (a.attrib, b.attrib)
    assert len(a) == len(b)
    for lhs, rhs in zip(a, b):
        same_component(lhs, rhs)


def lookup(path, name):
    assert path.startswith("@"), path
    assert table[path[1:]] == name, (path, name)


before = app_widgets(xml(args.original, "AndroidManifest.xml"))
after_manifest = xml(args.patched, "AndroidManifest.xml")
after = app_widgets(after_manifest)
name = "app.hiro.yradar.RadarWidgetProvider"
assert set(after) - set(before) == {name}
assert not (set(before) - set(after))
for existing in before:
    same_component(before[existing], after[existing])
widget = after[name]
assert widget.get("exported") == "false"
assert {a.get("name") for a in widget.findall("intent-filter/action")} == {
    "android.appwidget.action.APPWIDGET_UPDATE", "android.intent.action.MY_PACKAGE_REPLACED", "android.intent.action.BOOT_COMPLETED"}
provider = after_manifest.find("application/provider[@name='app.hiro.yradar.RadarStartupProvider']")
assert provider is not None and provider.get("exported") == "false"
assert provider.get("authorities") == after_manifest.get("package") + ".hiro.yradar.startup"

table = resource_names(args.patched)
lookup(widget.get("label"), "string/hiro_radar_label")
lookup(widget.find("meta-data").get("resource"), "xml/hiro_radar_provider")
info = xml(args.patched, "res/xml/hiro_radar_provider.xml")
assert (info.get("targetCellWidth"), info.get("targetCellHeight"), info.get("updatePeriodMillis")) == ("2", "1", "0")
lookup(info.get("initialLayout"), "layout/hiro_radar_widget")
lookup(info.get("previewLayout"), "layout/hiro_radar_preview")
layout = xml(args.patched, "res/layout/hiro_radar_widget.xml")
assert layout.tag == "FrameLayout" and layout.get("clipToOutline") == "true"
assert [node.tag for node in layout] == ["ImageView", "TextView", "TextView", "TextView"]
for node, view in zip(layout.iter(), ("root", "map", "time", "status", "credit"), strict=True):
    lookup(node.get("id"), "id/hiro_radar_" + view)
lookup(layout.get("background"), "drawable/hiro_radar_background")
assert all(int(node.get("layout_width")) == int(node.get("layout_height")) == -1 for node in [layout, layout[0]])
# Android Gravity.TOP | Gravity.RIGHT, compiled enum.
assert int(layout[1].get("layout_gravity"), 0) == 53 and layout[1].get("text") is None
assert layout[0].get("src") is None
background = xml(args.patched, "res/drawable/hiro_radar_background.xml")
assert set(n.tag for n in background) == {"solid", "corners"}
assert len(list(layout.iter())) == 5
credit = layout[3]
assert credit.get("text") == "©"
assert credit.get("background") is None
assert int(credit.get("layout_gravity"), 0) == 85  # Gravity.BOTTOM | Gravity.RIGHT
assert int(credit.get("visibility"), 0) == 2  # Android compiled enum value for gone
lookup(credit.get("contentDescription"), "string/hiro_radar_credit_description")
lookup(info.get("description"), "string/hiro_radar_description")
print(f"{len(before)} original widget registrations preserved. Compiled 2×1 radar, map, timestamp, conditional status, "
      "screen-only refresh registration and picker preview verified.")
picker = xml(args.patched, "res/layout/hiro_radar_preview.xml")
lookup(picker[0].get("src"), "drawable/hiro_radar_sample")
sample = xml(args.patched, "res/drawable/hiro_radar_sample.xml")
assert sample[-2].get("fillColor").lower() == "#ffffffff"
assert sample[-1].get("fillColor").lower() == "#ffe8233b"
assert sample[-2].get("pathData").startswith("M100,32a5,5 ")
assert sample[-1].get("pathData").startswith("M100,33.35a3.65,3.65 ")
print("Verified compiled picker marker paths and colors.")

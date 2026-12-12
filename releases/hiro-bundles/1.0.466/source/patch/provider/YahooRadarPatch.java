package app.hiro.yahooradar.patches;

import app.morphe.patcher.patch.ApkFileType;
import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.BytecodePatch;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.FormFactor;
import app.morphe.patcher.patch.PatchKt;
import app.morphe.patcher.patch.ResourcePatch;
import app.morphe.patcher.patch.ResourcePatchContext;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import kotlin.Unit;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

public final class YahooRadarPatch {
    public static final String NAME = "2×1の雨雲レーダーを追加";
    private static final String TARGET = "jp.co.yahoo.android.weather.type1";
    private static final String PREFIX = "app.hiro.yradar.";
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final List<String> FILES = List.of(
            "res/layout/hiro_radar_widget.xml", "res/layout/hiro_radar_preview.xml",
            "res/drawable/hiro_radar_background.xml", "res/drawable/hiro_radar_sample.xml",
            "res/xml/hiro_radar_provider.xml", "res/values/hiro_radar_strings.xml");

    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
            "地図・現在地・時刻を表示する2×1ウィジェットを追加します。画面点灯時と点灯中の5分ごとに更新します。",
            false, patch -> {
                patch.compatibleWith(new Compatibility(TARGET, "Yahoo!天気", null, ApkFileType.APKS,
                        "#2879ED", null, List.of(new AppTarget("11.39.0", 11390001, false, 32, null)), FormFactor.MOBILE));
                patch.dependsOn(resources());
                patch.extendWith(() -> open("/extensions/yahoo_radar_2x1.mpe"));
                return Unit.INSTANCE;
            });

    private static InputStream open(String path) {
        InputStream stream = YahooRadarPatch.class.getResourceAsStream(path);
        if (stream == null) throw new IllegalStateException("Missing radar patch resource " + path);
        return stream;
    }

    private static ResourcePatch resources() {
        return PatchKt.resourcePatch(null, null, true, patch -> {
            patch.execute(context -> {
                installFiles(context);
                try (var manifest = context.document("AndroidManifest.xml")) {
                    Element root = manifest.getDocumentElement();
                    if (!TARGET.equals(root.getAttribute("package"))) throw new IllegalStateException("Unexpected Yahoo!天気 package");
                    Element app = (Element) manifest.getElementsByTagName("application").item(0);
                    if (app == null || !"jp.co.yahoo.android.weather.app.ReleaseApplication".equals(app.getAttributeNS(ANDROID,"name")))
                        throw new IllegalStateException("Unexpected Yahoo!天気 application");
                    ensureAbsent(app, "receiver", PREFIX + "RadarWidgetProvider");
                    ensureAbsent(app, "provider", PREFIX + "RadarStartupProvider");
                    Element receiver = component(app, "receiver", "RadarWidgetProvider");
                    attr(receiver, "label", "@string/hiro_radar_label");
                    Element filter = child(receiver, "intent-filter");
                    for (String action : List.of("android.appwidget.action.APPWIDGET_UPDATE", "android.intent.action.BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED"))
                        attr(child(filter, "action"), "name", action);
                    Element metadata = child(receiver, "meta-data");
                    attr(metadata, "name", "android.appwidget.provider");
                    attr(metadata, "resource", "@xml/hiro_radar_provider");
                    Element startup = component(app, "provider", "RadarStartupProvider");
                    attr(startup, "authorities", TARGET + ".hiro.yradar.startup");
                }
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });
    }

    private static void installFiles(ResourcePatchContext context) {
        Set<String> pending = new HashSet<>(FILES);
        try (ZipInputStream zip = new ZipInputStream(open("/extensions/yahoo_radar_2x1_res.zip"))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                if (entry.isDirectory()) continue;
                String path = entry.getName();
                if (!pending.remove(path)) throw new IOException("Unexpected or duplicate radar resource " + path);
                if (path.equals("res/values/hiro_radar_strings.xml")) {
                    // Morphe allocates values IDs from the canonical decoded strings.xml.
                    ByteArrayOutputStream data = new ByteArrayOutputStream();
                    byte[] bytes = new byte[2048];
                    for (int n; (n = zip.read(bytes)) != -1;) data.write(bytes, 0, n);
                    try (var destination = context.document("res/values/strings.xml");
                         var source = context.document(new ByteArrayInputStream(data.toByteArray()))) {
                        NodeList values = source.getElementsByTagName("string");
                        for (int i = 0; i < values.getLength(); i++)
                            destination.getDocumentElement().appendChild(destination.importNode(values.item(i), true));
                    }
                    continue;
                }
                File target = context.get(path, true);
                File directory = target.getParentFile();
                if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create " + directory);
                if (target.exists()) throw new IOException("Existing resource " + path);
                try (FileOutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[8192];
                    for (int bytes; (bytes = zip.read(buffer)) != -1;) output.write(buffer, 0, bytes);
                }
            }
            if (!pending.isEmpty()) throw new IOException("Missing radar resources " + pending);
        } catch (IOException failure) {
            throw new IllegalStateException("Could not install Yahoo!天気 radar resources", failure);
        }
    }

    private static void ensureAbsent(Element app, String tag, String name) {
        NodeList components = app.getElementsByTagName(tag);
        for (int i = 0; i < components.getLength(); i++) {
            if (name.equals(((Element)components.item(i)).getAttributeNS(ANDROID,"name")))
                throw new IllegalStateException("Component already exists " + name);
        }
    }

    private static Element component(Element app, String tag, String suffix) {
        Element node = child(app, tag);
        attr(node, "name", PREFIX + suffix);
        attr(node, "exported", "false");
        return node;
    }

    private static Element child(Element parent, String tag) {
        Element node = parent.getOwnerDocument().createElement(tag);
        parent.appendChild(node);
        return node;
    }

    private static void attr(Element node, String name, String value) {
        node.setAttributeNS(ANDROID, "android:" + name, value);
    }
}

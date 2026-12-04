// Compile-only Yahoo!天気 11.39.0 ABI. The Glance session and DataStore classes stay native.
import java.util.LinkedHashMap;
import java.util.Map;

class xy { z75 e; }
abstract class z75 {}
class t66 extends z75 {}
class sh8 { sh8(String key) {} }
class db7 {
    db7(LinkedHashMap<?,?> values, boolean frozen) {}
    native Map<?,?> a();
}
abstract class l66 { static native ja7 d(db7 prefs); }

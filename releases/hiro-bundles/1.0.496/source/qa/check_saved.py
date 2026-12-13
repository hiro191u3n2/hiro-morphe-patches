from pathlib import Path
import sys
source=Path(sys.argv[1]).read_text()
a=source.index("    fun validatePatchSelection(")
b=source.index("\n    }",a)+6
Path("Saved.kt").write_text("""import java.io.File
typealias PatchSelection = Map<Int, Set<String>>
typealias PatchInfo = String
"""+source[a:b]+"""
fun main(args:Array<String>) {
    fun names(v:String) = File(args[0]+"/"+v+"/manager-android-catalog.tsv").readLines().map { it.split('\\t') }.filter { it[0]=="com.zhiliaoapp.musically" }.map { it[2] }.toSet()
    val cur=names("1.0.496")
    val old=names("1.0.495")-cur
    check(cur.size==13 && old.size==13 && cur.all{ it.endsWith("（TikTok 48.1.3）") })
    val extra=mapOf("Settings" to "Settings")
    val available = mapOf(1 to cur.associateWith{it}, 2 to extra)
    var checked=0
    fun test(s:Set<String>,e:Set<String>) {
        val result=validatePatchSelection(mapOf(1 to s,2 to extra.keys),available)
        check(result[1].orEmpty()==e && result[2]==extra.keys)
        checked++
    }
    val subsets = (0 until (1 shl 13))
    for(mask in subsets) {
        val a=old.filterIndexed{i,_ -> (mask and (1 shl i))!=0}.toSet()
        val b=cur.filterIndexed{i,_ -> (mask and (1 shl i))!=0}.toSet()
        test(a,emptySet())
        test(b,b)
        test(a+cur,cur)
        test(b+old,b)
    }
    for (x in old) for (y in cur) test(setOf(x,y),setOf(y))
    println("Manager saved selection checks passed: "+checked)
}
""")

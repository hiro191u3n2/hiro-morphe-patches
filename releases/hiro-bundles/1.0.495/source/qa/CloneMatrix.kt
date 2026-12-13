import app.morphe.manager.util.*
import java.io.File
object CloneMatrix {
 @JvmStatic fun main(args: Array<String>) {
   val rows=File(args[0]).readLines().map { it.split('\t') }
   val history=ChangelogParser.parse(File(args[1]).readText())
   val current=args[2]
   val previous=args[3]
   val list=ChangelogParser.entriesSince(history,previous)
   check(list.first().version.normalizeVersion()==current)
   var tests=0
   for ((pkg,target) in rows.groupBy{it[0]}) {
     val aliases=target.map{ it[1] }.filter{ it.isNotBlank() }.toSet()
     val others=rows.map{ it[1] }.toSet()-aliases
     for (ver in listOf(current,previous)) for(label in aliases+"unrelated") for (sel in target.map {setOf(it[2])}+listOf(emptySet<String>(),setOf("Settings"),setOf("戻る1回で終了・履歴削除"))) {
       for (id in listOf(pkg,pkg+".clone")) {
         val actual=isNewerVersion(ver,current) && ChangelogParser.hasChangesFor(list,ver,ChangelogSubject(setOf(label),sel,id,others))
         val expect=(pkg=="com.zhiliaoapp.musically" && ver==previous)
         check(expect==actual){"$label $sel $ver $id $actual"}
         tests++
       }
     }
   }
   println("Direct upgrade, alias, same-name and clone checks passed: $tests")
 }
}

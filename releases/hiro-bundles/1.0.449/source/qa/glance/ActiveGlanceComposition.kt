import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.function.BiConsumer
import java.util.function.BiFunction

private val LocalState = compositionLocalOf<Any> { error("Missing current weather preferences") }
private object Frames : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(System.nanoTime())
}
private class WidgetTree : AbstractApplier<Unit>(Unit) {
    override fun insertBottomUp(index: Int, instance: Unit) {}
    override fun insertTopDown(index: Int, instance: Unit) {}
    override fun remove(index: Int, count: Int) {}
    override fun move(from: Int, to: Int, count: Int) {}
    override fun onClear() {}
}

@Composable
private fun ForEachHostSize(size: Int, content: @Composable () -> Unit) {
    check(size == 110)
    content()
}

/** Replays active AppWidgetSession 1.2.0's NeverEqual state, structural LocalState,
 * stable per-size content, and SideEffect using the same Android Compose Runtime as the APK. */
object ActiveGlanceComposition {
    @JvmStatic fun run(source: Any, times: LongArray,
                       provide: BiFunction<Any, Long, Any>,
                       render: BiConsumer<Any, Long>): IntArray = runBlocking(Frames) {
        withTimeout(20_000) {
            val sessionState = mutableStateOf(source, neverEqualPolicy())
            val recomposer = Recomposer(coroutineContext)
            val runner = launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
            val composition = Composition(WidgetTree(), recomposer)
            var now = times.first()
            var count = 0
            val calls = IntArray(times.size)
            try {
                composition.setContent {
                    CompositionLocalProvider(LocalState provides provide.apply(sessionState.value, now)) {
                        val remembered: @Composable () -> Unit = remember {
                            { render.accept(LocalState.current, now); count++ }
                        }
                        ForEachHostSize(110, remembered)
                        SideEffect { sessionState.value }
                    }
                }
                recomposer.awaitIdle()
                calls[0] = count
                for (i in 1 until times.size) {
                    now = times[i]
                    Snapshot.withMutableSnapshot { sessionState.value = source }
                    Snapshot.sendApplyNotifications()
                    recomposer.awaitIdle()
                    calls[i] = count
                }
            } finally {
                composition.dispose()
                recomposer.close()
                runner.join()
            }
            calls
        }
    }
}

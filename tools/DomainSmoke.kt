import com.allniteco.nitelm.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun main() = runBlocking {
    val request = GenerationRequest("hello", Mode.Adaptive, emptyList())
    check(CandidateCatalog.models.map { it.id }.distinct().size == CandidateCatalog.models.size)
    check(CandidateCatalog.filter("qwen", "All").size == 4)
    check(CandidateCatalog.filter("", "Audio").single().id == "whisper")
    check(CandidateCatalog.filter("missing-model", "All").isEmpty())
    val root = Conversation().appendUser("Hello")
    check(root.title == "Hello" && root.messages.single().user)
    val child = root.branch()
    check(child.id != root.id && child.parentId == root.id && child.messages == root.messages)
    val events = PreviewEngine().generate(request).toList()
    check(events.first() == GenerationEvent.Started && events.last() == GenerationEvent.Completed)
    check(events.filterIsInstance<GenerationEvent.Delta>().joinToString("") { it.text }.contains("not AI inference"))
    val cancelled = PreviewEngine().generate(request).take(2).toList()
    check(cancelled.size == 2 && cancelled.last() is GenerationEvent.Delta)
    check(runCatching { UnavailableEngine().generate(request).toList() }.isFailure)
    check(!UnavailableEngine().isDemo && PreviewEngine().isDemo)
    println("PASS: 11 domain checks (catalog, conversation, branching, streaming, early termination, unavailable engine)")
}

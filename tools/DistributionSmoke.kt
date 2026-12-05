import com.allniteco.nitelm.distribution.*
import java.io.File

fun main(args: Array<String>) {
    val root = File(args[0]); val publicKey = args[1]
    val valid = File(root,"registry.json").readBytes(); val sig = File(root,"registry.sig").readBytes()
    val initial = SignedCatalog.verify(valid,sig,publicKey,"development")
    check(initial.sequence == 1L && initial.entries.size == 1)
    fun rejects(label: String, f: ()->Unit) { check(runCatching(f).isFailure) { "$label accepted" }; println("PASS $label") }
    rejects("tampered bytes") { SignedCatalog.verify(valid + byteArrayOf(32),sig,publicKey,"development") }
    rejects("wrong key ID") { SignedCatalog.verify(valid,sig,publicKey,"other") }
    rejects("duplicate JSON keys") { SignedCatalog.verify(File(root,"duplicate.json").readBytes(),File(root,"duplicate.sig").readBytes(),publicKey,"development") }
    val client = DistributionClient(File(root,"cache"),publicKey,"development")
    val downloadedCatalog = client.refresh(); check(downloadedCatalog == initial); check(client.cached() == initial); println("PASS signed retrieval and cache")
    val entry = initial.entries.single()
    rejects("interrupted download") { var bytes = 0L; client.download(entry,{ if(bytes > 0) error("pause") },{ bytes=it }) }
    check(client.partialBytes(entry) in 1 until entry.size); val before = client.partialBytes(entry); var first = 0L
    val file = client.download(entry,{}, { if(first==0L) first=it }); check(first > before && file.length()==entry.size); println("PASS real range resume and checksum")
    val revoked = SignedCatalog.verify(File(root,"revoked.json").readBytes(),File(root,"revoked.sig").readBytes(),publicKey,"development",initial)
    check(revoked.entries.single().revoked); println("PASS signed revocation")
    rejects("rollback") { SignedCatalog.verify(valid,sig,publicKey,"development",revoked) }
    rejects("missing tombstone") { SignedCatalog.verify(File(root,"removed.json").readBytes(),File(root,"removed.sig").readBytes(),publicKey,"development",revoked) }
    rejects("same sequence conflict") { SignedCatalog.verify(File(root,"conflict.json").readBytes(),File(root,"conflict.sig").readBytes(),publicKey,"development",initial) }
    println("PASS all host distribution smoke checks")
}

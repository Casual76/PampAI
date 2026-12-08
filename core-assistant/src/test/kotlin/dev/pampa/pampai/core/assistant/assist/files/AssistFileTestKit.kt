package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatFile
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatRecord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileModels
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileStorage
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistIncoming
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.ai.provider.AiFileReading
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.ExecutorKit
import dev.pampa.pampai.core.assistant.assist.FakeModel
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import io.mockk.mockk
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.robolectric.Robolectric

/** Pampa Archive: nella tabella di serie dell'engine con `answer` e `file`. */
internal const val ARCHIVE = "dev.pampa.archive"
internal const val ARCHIVE_LABEL = "Pampa Archive"
internal const val ARCHIVE_ATTACH = "dev.pampa.archive.ai.attach"

/** Pampa Mail: l'altra app con l'ambito `file`, per le revoche. */
internal const val MAIL = "dev.pampa.mail"

/** L'inizio dell'orologio finto delle prove (millisecondi dell'epoca). */
internal const val T0 = 1_800_000_000_000L
internal const val DAY = 86_400_000L

/** Cosa legge il modello di prova di Gemini: PDF fino a 100 pagine, le foto, 14 MB. */
internal val GEMINI_READING = AiFileReading(setOf(AiFileReading.Pdf) + AiFileReading.Photos, 100, AiFileReading.GeminiInlineBytes, routed = false)
internal val GEMINI_CAPS = AiAssistFileCapabilities.forModel(GEMINI_READING, textChars = 60_000, cost = AiAssistFileCapabilities.CostFree)

/** Chi apre gli indirizzi di Archive, finto: il proprietario del provider e i byte dei file inventati. */
internal class FakeArchiveReader : AiAssistFileReader {
  val files = ConcurrentHashMap<String, ByteArray>()
  val opened = AtomicInteger()

  fun put(name: String, bytes: ByteArray): String {
    val uri = "content://$ARCHIVE_ATTACH/f/$name"
    files[uri] = bytes
    return uri
  }

  override fun providerOwner(authority: String): String? = when (authority) {
    ARCHIVE_ATTACH -> ARCHIVE
    "$MAIL.ai.attach" -> MAIL
    // F12.pampai.4d: la build di sviluppo di Pampa Mail (solo con una PampAI di sviluppo).
    "$MAIL.debug.ai.attach" -> "$MAIL.debug"
    else -> null
  }

  override fun open(uri: String): AiAssistIncoming {
    opened.incrementAndGet()
    val bytes = files[uri] ?: throw FileNotFoundException("indirizzo finto sconosciuto")
    val input = ByteArrayInputStream(bytes)
    return object : AiAssistIncoming {
      override val stream: InputStream = input
      override fun checkError() = Unit
      override fun close() = input.close()
    }
  }
}

/** Il provider dell'ospite col cancello comandato dalla prova: chi chiama e' [caller]. */
class FileGate : AiAssistHostProvider() {
  override fun host(): AiAssistHost = current!!
  override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
  override fun packagesForUid(uid: Int): Array<String> = arrayOf(caller)
  override fun toolsAuthorityOf(packageName: String): String? = null
  override fun labelOf(packageName: String): String = if (packageName == ARCHIVE) ARCHIVE_LABEL else "Pampa Mail"

  companion object {
    @Volatile var current: AiAssistHost? = null
    @Volatile var caller: String = ARCHIVE
  }
}

/**
 * Tutto quello che serve a una chat dei file nelle prove: il registro sopra Room, l'archivio delle copie, il taglio di
 * PdfBox, il lettore finto di Archive, le capacita' del modello (cambiabili), l'esecutore vero col fornitore finto,
 * l'ospite dell'engine montato come lo monta PampAI, il repository, il servizio di «Continua in PampAI».
 */
internal class FileChatKit(
  val context: Context,
  val db: PampaiDatabase,
  scope: CoroutineScope,
  val model: FakeModel = FakeModel(ProviderId.GEMINI),
  providers: (suspend () -> List<ReadyProvider>)? = null,
  budgets: RuntimeBudgetCoordinator? = null,
  val root: File = File(Files.createTempDirectory("assist-files").toFile(), PampaiAssistFileStorage.ROOT),
  remover: ((File) -> Unit)? = null,
  val now: AtomicLong = AtomicLong(T0),
  val execClock: AtomicLong = AtomicLong(T0),
) {
  val pdf = PdfBoxAssistPdfPages(context)
  /** Il registro, che toglie da se' la copia di una chat rifiutata (L2), scaduta (L9) o PDF non tagliato (L3/R2). */
  val store: AssistChatStore = AssistChatStore({ db }, copies = { storage }, pdfPages = { pdf })
  val storage: PampaiAssistFileStorage = if (remover == null) PampaiAssistFileStorage(root, store, clock = { now.get() })
  else PampaiAssistFileStorage(root, store, clock = { now.get() }, remover = remover)
  val reader = FakeArchiveReader()

  /** Le capacita' del modello dei file di adesso: null = nessun modello pronto. */
  @Volatile var caps: AiAssistFileCapabilities? = GEMINI_CAPS

  /**
   * L5: se c'e', la decisione di PampAI (servizio ed esecutore) al posto di [caps]; l'ospite dell'engine resta su [caps].
   * Gira dopo che [choices] e' cresciuto: `choices.get() == 1` e' la prima decisione.
   */
  @Volatile var choose: (() -> AiAssistFileCapabilities?)? = null
  val choices = AtomicInteger()
  val models = AiAssistFileModels { _, _ -> caps }
  private val fileProviders: suspend () -> List<ReadyProvider> = providers ?: { listOf(model.ready) }
  val turns = AssistFileTurns(
    store,
    { _ ->
      choices.incrementAndGet()
      val decided = choose?.let { it() } ?: caps
      decided?.let { PampaiAssistFileModels.Choice(ProviderId.GEMINI, "gemini-finto", GEMINI_READING, it) }
    },
    { _ -> fileProviders() },
    pdfPages = { f -> pdf.count(f) },
  )
  val exec = ExecutorKit(context, db, scope, model = model, providers = providers, budgets = budgets, files = turns, clock = { execClock.get() })
  val history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})

  /** L2/R2: se c'e', gira dentro `keep` della copia (prima di spostarla fra le tenute). */
  @Volatile var beforeKeep: (() -> Unit)? = null
  @Volatile var beforeKeepFile: ((File) -> Unit)? = null
  private val keeping = object : AiAssistFileStorage by storage {
    override fun keep(temp: File): File {
      beforeKeep?.invoke()
      beforeKeepFile?.invoke(temp)
      return storage.keep(temp)
    }
  }
  val fileHost = AiAssistFileHost(store, keeping, pdf, reader, models, openActivity = true)
  val host: AiAssistHost = PampaiAssistHosting.build(context, exec.executor, history, { ReadyState(true) }, devBuild = true, files = fileHost, wallClock = { now.get() })
  val repository = AssistChatRepository(store, storage, { host.chatQueue })

  /** L'esecutore che il servizio usa: di serie quello vero, le prove lo possono avvolgere. */
  @Volatile var serviceExecutor: AiAssistExecutor = exec.executor
  val service = AssistFileChatService(
    host = { host },
    store = store,
    executor = { serviceExecutor },
    choose = { chatId -> turns.model(chatId) },
    callerOf = { pkg -> AiAssistCaller(pkg, if (pkg == ARCHIVE) ARCHIVE_LABEL else "Pampa Mail", null) },
    clock = { now.get() },
  )
  val cleanup = AssistFileCleanup({ host }, store, storage)

  /** Le revoche come le cabla PampAI: la cronologia, le chat dei file con la guardia del registro (L2). */
  val revocations = AssistRevocationCoordinator(
    host = { host },
    historyStore = history,
    memoryRepository = mockk<MemoryRepository>(relaxed = true),
    revokeGrant = {},
    onForgetChats = { pkg -> repository.deleteAppChats(pkg) },
    onBeginForgetChats = { pkg -> store.beginOwnerRevoke(pkg) },
    onEndForgetChats = { pkg, allowed -> store.endOwnerRevoke(pkg, allowed) },
  )
  private lateinit var provider: FileGate

  fun mount(caller: String = ARCHIVE) {
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
    listOf(ARCHIVE, MAIL).forEach {
      host.setAppConsent(it, AiAssistConsentState.Allowed)
      host.setFileConsent(it, AiAssistConsentState.Allowed)
    }
    FileGate.current = host
    FileGate.caller = caller
    val info = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.file-${UUID.randomUUID()}"
      name = FileGate::class.java.name
      packageName = context.packageName
      exported = true
    }
    provider = Robolectric.buildContentProvider(FileGate::class.java).create(info).get()
  }

  fun close() {
    host.cancelAll()
    FileGate.current = null
    FileGate.caller = ARCHIVE
    root.parentFile?.deleteRecursively()
  }

  fun call(method: String, json: String): JsonObject {
    val out = provider.call(method, null, Bundle().apply { putString("json", json) })
    return Json.parseToJsonElement(out.getString("json")!!).jsonObject
  }

  /** Una domanda del protocollo 4 come la manda Archive: una chat nuova col file, o una domanda dopo nella chat. */
  fun ask(
    text: String,
    chatId: String? = null,
    file: String? = null,
    untrusted: Boolean = false,
    sendId: String = "send" + UUID.randomUUID().toString().replace("-", "").take(20),
  ): JsonObject {
    val chat = if (chatId == null) """{"new":true}""" else """{"id":"$chatId"}"""
    val files = file?.let { ""","files":[$it]""" } ?: ""
    val mark = if (untrusted) ""","untrusted":true""" else ""
    return call(
      "assist_ask",
      """{"protocol":4,"sendId":"$sendId","task":{"kind":"answer","text":"$text"},"chat":$chat$files,"tools":"caller","lang":"it","timeoutMillis":20000$mark}""",
    )
  }

  fun pdfFile(name: String, uri: String, size: Long, from: Int? = null, to: Int? = null): String {
    val pages = if (from != null && to != null) ""","pages":{"from":$from,"to":$to}""" else ""
    return """{"name":"$name","type":"application/pdf"$pages,"forms":[{"as":"original","uri":"$uri","mime":"application/pdf","size":$size}]}"""
  }

  fun textFile(name: String, uri: String, size: Long, type: String = "application/pdf"): String =
    """{"name":"$name","type":"$type","forms":[{"as":"text","uri":"$uri","mime":"text/plain; charset=utf-8","size":$size}]}"""

  /** Gli eventi fino alla fine della domanda, come li legge l'app. */
  fun events(requestId: String): List<JsonObject> {
    val seen = ArrayList<JsonObject>()
    val deadline = System.currentTimeMillis() + 20_000
    var after = 0L
    while (System.currentTimeMillis() < deadline) {
      val poll = call("assist_poll", """{"requestId":"$requestId","after":$after}""")
      val batch = (poll["events"] as JsonArray).map { it.jsonObject }
      seen += batch
      batch.lastOrNull()?.get("seq")?.jsonPrimitive?.content?.toLong()?.let { after = it }
      if (poll["finished"]?.jsonPrimitive?.content == "true") return seen
      Thread.sleep(20)
    }
    error("la domanda non e' finita: ${seen.map { it["type"] }}")
  }

  /** La domanda finita: l'ultimo evento. */
  fun askAndWait(text: String, chatId: String? = null, file: String? = null, untrusted: Boolean = false): Pair<JsonObject, JsonObject> {
    val accepted = ask(text, chatId, file, untrusted)
    val requestId = accepted["requestId"]?.jsonPrimitive?.content ?: error("domanda rifiutata: $accepted")
    return accepted to events(requestId).last()
  }

  /**
   * Una chat pronta scritta direttamente nel registro (senza passare dall'app): la copia nello spazio delle copie e la
   * voce, con la scadenza a [untilMillis].
   */
  fun readyChat(
    owner: String = ARCHIVE,
    chatId: String = "chat" + UUID.randomUUID().toString().replace("-", "").take(20),
    form: String = AiAssistFileForm.Original,
    mime: String = "application/pdf",
    type: String = mime,
    bytes: ByteArray = "%PDF-1.4 inventato".toByteArray(),
    pages: AiAssistPageRange? = AiAssistPageRange(1, 4, 4),
    chars: Int? = null,
    untilMillis: Long = now.get() + 30 * DAY,
    untrusted: Boolean = false,
    name: String = "documento-finto.pdf",
    bypassStoreValidation: Boolean = false,
  ): String {
    val temp = storage.newTemp()
    temp.writeBytes(bytes)
    val kept = storage.keep(temp)
    val file = AiAssistChatFile(kept.path, name, type, form, mime, bytes.size.toLong(), "aa", pages, chars, untilMillis)
    val record = AiAssistChatRecord(chatId, owner, ready = true, createdAtMillis = now.get(), file = file, fileName = name, fileType = type, untrusted = untrusted)
    if (bypassStoreValidation) {
      kotlinx.coroutines.runBlocking(Dispatchers.IO) {
        db.assistChats().upsert(
          dev.pampa.pampai.core.assistant.db.AssistChatEntity(
            chatId = chatId,
            owner = owner,
            ready = true,
            createdAtMillis = now.get(),
            untrusted = untrusted,
            filePath = kept.path,
            fileName = name,
            fileType = type,
            fileForm = form,
            fileMime = mime,
            fileBytes = bytes.size.toLong(),
            fileSha256 = "aa",
            filePageFrom = pages?.from,
            filePageTo = pages?.to,
            filePageOf = pages?.of,
            fileChars = chars,
            fileUntilMillis = untilMillis,
          ),
        )
      }
    } else {
      store.put(record)
    }
    return chatId
  }
}

package com.bankscope.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bankscope.data.BankBalanceDatabase
import com.bankscope.data.DataExporter
import com.bankscope.data.SecureKeyProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Weekly encrypted backup into a folder the user picked (any folder the Android file picker can
 * grant, e.g. Downloads, an SD card, or a cloud app that offers folder access). Keeps the newest
 * [KEEP] files and deletes older ones, so the folder doesn't grow forever.
 */
object AutoBackup {
    const val KEEP = 4
    private const val PREFIX = "bankbalance-auto-"
    private const val SUFFIX = ".bbk"
    private const val WORK = "weekly-backup"

    data class Status(val enabled: Boolean, val folderName: String?, val lastAt: Long?, val lastError: String?)

    fun fileName(at: Long): String =
        PREFIX + SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date(at)) + SUFFIX

    /** Names of old automatic backups to delete, keeping the newest [keep]. Other files are never touched. */
    fun toDelete(names: List<String>, keep: Int = KEEP): List<String> =
        names.filter { it.startsWith(PREFIX) && it.endsWith(SUFFIX) }.sortedDescending().drop(keep)

    /** Readable name from a folder link when the provider doesn't report one: "primary:Documents/Bank" -> "Bank". */
    fun folderLabel(treeUri: String): String {
        val id = java.net.URLDecoder.decode(treeUri.substringAfterLast("/tree/").substringBefore("/document/"), "UTF-8")
        val path = id.substringAfter(':')
        val last = path.substringAfterLast('/').ifBlank { id.substringBefore(':') }
        return when {
            last.equals("downloads", true) || last.equals("download", true) -> "Downloads"
            last.equals("primary", true) || last.isBlank() -> "Phone storage"
            else -> last
        }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)

    fun status(context: Context): Status {
        val p = prefs(context)
        val uri = p.getString("folder", null)
        return Status(
            enabled = uri != null && SecureKeyProvider(context).autoBackupPassword != null,
            folderName = uri?.let { u ->
                runCatching { DocumentFile.fromTreeUri(context, Uri.parse(u))?.name }.getOrNull() ?: folderLabel(u)
            },
            lastAt = p.getLong("last_at", 0L).takeIf { it > 0 },
            lastError = p.getString("last_error", null)
        )
    }

    fun enable(context: Context, folder: Uri, password: CharArray) {
        context.contentResolver.takePersistableUriPermission(
            folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        SecureKeyProvider(context).autoBackupPassword = String(password)
        password.fill(' ')
        prefs(context).edit().putString("folder", folder.toString()).remove("last_error").apply()
        val request = PeriodicWorkRequestBuilder<Worker>(7, TimeUnit.DAYS).build()
        // A new periodic job runs once straight away, so the user sees the first backup appear.
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun disable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        prefs(context).getString("folder", null)?.let { uri ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        SecureKeyProvider(context).autoBackupPassword = null
        prefs(context).edit().clear().apply()
    }

    /** "Back up now": always writes a new file, even if one was made a few minutes ago. */
    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<Worker>()
            .setInputData(androidx.work.workDataOf("force" to true))
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    /** Writes one backup now. Returns an error message, or null on success. */
    suspend fun backUp(context: Context, force: Boolean = false): String? {
        val app = context.applicationContext
        val p = prefs(app)
        val folderUri = p.getString("folder", null) ?: return "No backup folder chosen."
        val password = SecureKeyProvider(app).autoBackupPassword ?: return "No backup password set."
        val recent = p.getLong("last_at", 0L)
        if (!force && System.currentTimeMillis() - recent < 10 * 60_000L) return null
        val error = runCatching {
            val folder = DocumentFile.fromTreeUri(app, Uri.parse(folderUri))
                ?.takeIf { it.canWrite() } ?: error("The backup folder can't be reached. Choose it again.")
            val dao = BankBalanceDatabase.getInstance(app).bankAccountDao()
            val json = DataExporter.toJson(dao.getAllAccountsOnce(), dao.getAllObservationsOnce(), dao.getAllTransactionsOnce(), dao.getAllBudgetsOnce())
            val bytes = BackupCrypto.encrypt(json.toByteArray(), password.toCharArray())
            val now = System.currentTimeMillis()
            val file = folder.createFile("application/octet-stream", fileName(now)) ?: error("Couldn't create the backup file.")
            runCatching { app.contentResolver.openOutputStream(file.uri)!!.use { it.write(bytes) } }
                .onFailure { runCatching { file.delete() }; throw it } // don't leave a half-written backup
            val old = toDelete(folder.listFiles().mapNotNull { it.name })
            folder.listFiles().filter { it.name in old }.forEach { it.delete() }
            p.edit().putLong("last_at", now).remove("last_error").apply()
        }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        if (error != null) p.edit().putString("last_error", error).apply()
        return error
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result = if (backUp(applicationContext, inputData.getBoolean("force", false)) == null) Result.success() else Result.retry()
    }
}

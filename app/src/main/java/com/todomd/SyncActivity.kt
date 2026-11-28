package com.todomd

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.todomd.crypto.CryptoManager
import com.todomd.sync.GoogleDriveClient
import com.todomd.sync.SyncPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

class SyncActivity : Activity() {
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private lateinit var store: Store
    private lateinit var driveClient: GoogleDriveClient

    private lateinit var accountLabel: TextView
    private lateinit var signInBtn: TextView
    private lateinit var statusText: TextView

    private val RC_SIGN_IN = 9001
    private val PREFS = "sync_prefs"
    private val KEY_PASSWORD = "sync_password"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        driveClient = GoogleDriveClient(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            fitsSystemWindows = true
        }
        root.addView(header("Синхронизация и защита", Pal.TEXT, true, null))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(20))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(col)
        }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, MATCH))

        col.addView(label("Google Drive", 17f, Pal.TEXT, true).apply { setPadding(0, 0, 0, dp(8)) })
        accountLabel = label("Аккаунт не подключён", 14f, Pal.TEXT)
        col.addView(accountLabel)

        signInBtn = label("ПОДКЛЮЧИТЬ АККАУНТ", 13f, Pal.BG, true).apply {
            background = roundBg(Pal.ACCENT_COLOR, 8)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            gravity = Gravity.CENTER
            setOnClickListener { handleAuthAction() }
        }
        col.addView(signInBtn, LinearLayout.LayoutParams(WRAP, WRAP).apply {
            setMargins(0, dp(10), 0, dp(20))
        })

        col.addView(divider())

        col.addView(label("Шифрование данных (AES-256)", 17f, Pal.TEXT, true).apply { setPadding(0, dp(20), 0, dp(8)) })
        col.addView(label("Защищает задачи перед отправкой в облако сквозным шифрованием.", 14f, Pal.DIM))

        val passBtn = label("Задать пароль шифрования", 13f, Pal.TEXT, true).apply {
            background = roundStrokeBg(Pal.CARD, Pal.DIVIDER, 1f, 8)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { promptPassword() }
        }
        col.addView(passBtn, LinearLayout.LayoutParams(WRAP, WRAP).apply {
            setMargins(0, dp(10), 0, dp(20))
        })

        col.addView(divider())

        col.addView(label("Облачные действия", 17f, Pal.TEXT, true).apply { setPadding(0, dp(20), 0, dp(8)) })

        val uploadBtn = actionButton("Выгрузить в Google Drive (зашифровано)") { uploadToDrive() }
        val downloadBtn = actionButton("Восстановить из Google Drive") { downloadFromDrive() }
        col.addView(uploadBtn)
        col.addView(downloadBtn)

        col.addView(divider().apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(1)).apply {
                setMargins(0, dp(16), 0, dp(16))
            }
        })

        col.addView(label("Резервная копия на устройстве", 17f, Pal.TEXT, true).apply { setPadding(0, dp(10), 0, dp(8)) })
        val exportBtn = actionButton("Экспорт в зашифрованный файл (.enc)") { exportLocalFile() }
        val importBtn = actionButton("Импорт из зашифрованного файла (.enc)") { importLocalFile() }
        col.addView(exportBtn)
        col.addView(importBtn)

        statusText = label("", 14f, Pal.SYNC).apply {
            setPadding(0, dp(20), 0, dp(10))
        }
        col.addView(statusText)

        setContentView(root)
        updateAccountUi()
    }

    private fun actionButton(text: String, onClick: () -> Unit): TextView =
        label(text, 14f, Pal.TEXT, false).apply {
            background = roundStrokeBg(Pal.CARD, Pal.DIVIDER, 1f, 8)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
                setMargins(0, dp(4), 0, dp(4))
            }
        }

    private fun getSavedPassword(): String? =
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PASSWORD, null)

    private fun savePassword(pass: String) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PASSWORD, pass).apply()
        paperToast("Пароль шифрования сохранён")
    }

    private fun promptPassword(onReady: ((String) -> Unit)? = null) {
        PaperModal.input(
            ctx = this,
            title = "Пароль шифрования",
            message = "Используется для сквозного шифрования (AES-256-GCM) при выгрузке и восстановлении.",
            hint = "Пароль или кодовая фраза",
            initialValue = getSavedPassword() ?: "",
            isPassword = true
        ) { p ->
            if (p.isNotBlank()) {
                savePassword(p)
                onReady?.invoke(p)
            }
        }
    }

    private fun requirePassword(action: (String) -> Unit) {
        val p = getSavedPassword()
        if (!p.isNullOrBlank()) {
            action(p)
        } else {
            promptPassword { action(it) }
        }
    }

    private fun updateAccountUi() {
        val account = GoogleSignIn.getLastSignedInAccount(this)
        if (account != null) {
            accountLabel.text = "Подключен: ${account.email}"
            signInBtn.text = "ОТКЛЮЧИТЬ АККАУНТ"
            signInBtn.background = roundBg(Pal.CHIP, 8)
            signInBtn.setTextColor(Pal.TEXT)
        } else {
            accountLabel.text = "Аккаунт не подключён"
            signInBtn.text = "ПОДКЛЮЧИТЬ АККАУНТ"
            signInBtn.background = roundBg(Pal.BLUE, 8)
            signInBtn.setTextColor(Pal.BG)
        }
    }

    private fun handleAuthAction() {
        val account = GoogleSignIn.getLastSignedInAccount(this)
        if (account != null) {
            val client = GoogleSignIn.getClient(this, GoogleSignInOptions.DEFAULT_SIGN_IN)
            client.signOut().addOnCompleteListener {
                updateAccountUi()
                paperToast("Аккаунт отключён")
            }
        } else {
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail()
                .requestScopes(Scope("https://www.googleapis.com/auth/drive.appdata"))
                .build()
            val client = GoogleSignIn.getClient(this, gso)
            startActivityForResult(client.signInIntent, RC_SIGN_IN)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == RC_SIGN_IN) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            runCatching {
                task.result
                updateAccountUi()
                paperToast("Google Аккаунт успешно подключён")
            }.onFailure {
                paperToast("Не удалось войти: ${it.localizedMessage}", isLong = true)
            }
        }
    }

    private fun uploadToDrive() {
        val account = GoogleSignIn.getLastSignedInAccount(this)
        if (account == null) {
            paperToast("Сначала подключите Google Аккаунт")
            return
        }
        requirePassword { pass ->
            scope.launch {
                statusText.text = "Шифрование и выгрузка в облако..."
                runCatching {
                    val json = SyncPayload.serialize(store)
                    val encrypted = CryptoManager.encrypt(json.toByteArray(Charsets.UTF_8), pass)
                    val accountObj = account.account ?: android.accounts.Account(account.email ?: "", "com.google")
                    val token = driveClient.getAccessToken(accountObj)
                    driveClient.uploadBackup(token, encrypted)
                }.onSuccess {
                    statusText.text = "Успешно выгружено в Google Drive"
                    paperToast("Бэкап сохранён в защищённое облако")
                }.onFailure {
                    statusText.text = "Ошибка: ${it.localizedMessage}"
                    paperToast("Ошибка: ${it.localizedMessage}", isLong = true)
                }
            }
        }
    }

    private fun downloadFromDrive() {
        val account = GoogleSignIn.getLastSignedInAccount(this)
        if (account == null) {
            paperToast("Сначала подключите Google Аккаунт")
            return
        }
        requirePassword { pass ->
            scope.launch {
                statusText.text = "Загрузка бэкапа из Google Drive..."
                runCatching {
                    val accountObj = account.account ?: android.accounts.Account(account.email ?: "", "com.google")
                    val token = driveClient.getAccessToken(accountObj)
                    val fileId = driveClient.findBackupFileId(token)
                        ?: throw IllegalStateException("Бэкап в Google Drive не найден")
                    val encrypted = driveClient.downloadBackup(token, fileId)
                    val decrypted = CryptoManager.decrypt(encrypted, pass)
                    val json = String(decrypted, Charsets.UTF_8)
                    SyncPayload.deserializeAndApply(store, json)
                }.onSuccess { count ->
                    statusText.text = "Успешно восстановлено задач: $count"
                    paperToast("Восстановлено $count задач")
                }.onFailure {
                    statusText.text = "Ошибка: ${it.localizedMessage}"
                    paperToast("Ошибка дешифровки или загрузки: ${it.localizedMessage}", isLong = true)
                }
            }
        }
    }

    private fun exportLocalFile() {
        requirePassword { pass ->
            runCatching {
                val json = SyncPayload.serialize(store)
                val encrypted = CryptoManager.encrypt(json.toByteArray(Charsets.UTF_8), pass)
                val dir = getExternalFilesDir(null) ?: filesDir
                val file = File(dir, "todomd_backup_${System.currentTimeMillis()}.enc")
                file.writeBytes(encrypted)
                statusText.text = "Экспортировано: ${file.name}"
                paperToast("Файл сохранён:\n${file.absolutePath}", isLong = true)
            }.onFailure {
                paperToast("Ошибка экспорта: ${it.localizedMessage}", isLong = true)
            }
        }
    }

    private fun importLocalFile() {
        val dir = getExternalFilesDir(null) ?: filesDir
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".enc") } ?: emptyArray()
        if (files.isEmpty()) {
            paperToast("Файлы *.enc не найдены в ${dir.name}", isLong = true)
            return
        }

        PaperModal.actions(
            ctx = this,
            title = "Выберите файл бэкапа",
            items = files.map { it.name }
        ) { which ->
            val selectedFile = files[which]
            requirePassword { pass ->
                runCatching {
                    val encrypted = selectedFile.readBytes()
                    val decrypted = CryptoManager.decrypt(encrypted, pass)
                    val json = String(decrypted, Charsets.UTF_8)
                    val count = SyncPayload.deserializeAndApply(store, json)
                    statusText.text = "Импортировано $count задач из ${selectedFile.name}"
                    paperToast("Восстановлено $count задач")
                }.onFailure {
                    paperToast("Не удалось расшифровать: неверный пароль или повреждённый файл", isLong = true)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.coroutineContext[Job]?.cancel()
    }
}

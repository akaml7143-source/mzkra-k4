package com.hesabati.app

import android.os.Bundle
import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.widget.Toast
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.os.PersistableBundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.withTransaction
import net.sqlcipher.database.SupportFactory
import net.sqlcipher.database.SQLiteDatabase
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.content.Context
import android.content.ClipDescription
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

private val Ink = androidx.compose.ui.graphics.Color(0xFF000000)
private val Paper = androidx.compose.ui.graphics.Color(0xFFFFFFFF)
private val Line = androidx.compose.ui.graphics.Color(0xFFE6E6E6)

@Entity(tableName = "account_apps")
data class AppEntry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val locked: Boolean = false, val custom: Boolean = false, val pinSalt: String? = null, val pinHash: String? = null)
@Entity(
    tableName = "accounts",
    indices = [Index("appId")],
    foreignKeys = [ForeignKey(
        entity = AppEntry::class,
        parentColumns = ["id"],
        childColumns = ["appId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class AccountEntry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val appId: Long, val name: String = "", val email: String = "", val password: String = "", val phone: String = "", val note: String = "")

@Entity(tableName = "notebook_notes", indices = [Index("updatedAt"), Index("category"), Index("isPinned")])
data class NotebookNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "",
    val body: String = "",
    val imageData: ByteArray? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val isPinned: Boolean = false,
    @ColumnInfo(defaultValue = "'عام'") val category: String = "عام"
)

@Dao interface VaultDao {
    @Query("SELECT * FROM account_apps ORDER BY id") fun apps(): kotlinx.coroutines.flow.Flow<List<AppEntry>>
    @Query("SELECT * FROM accounts WHERE appId=:appId ORDER BY id") fun accounts(appId: Long): kotlinx.coroutines.flow.Flow<List<AccountEntry>>
    @Query("SELECT * FROM accounts WHERE name LIKE '%' || :q || '%' OR email LIKE '%' || :q || '%' OR phone LIKE '%' || :q || '%'") suspend fun search(q: String): List<AccountEntry>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addApp(a: AppEntry): Long
    @Update suspend fun updateApp(a: AppEntry)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(a: AccountEntry): Long
    @Delete suspend fun deleteApp(a: AppEntry)
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM account_apps") suspend fun clearApps()
    @Query("SELECT * FROM account_apps ORDER BY id") suspend fun allApps(): List<AppEntry>
    @Query("SELECT * FROM accounts ORDER BY id") suspend fun allAccounts(): List<AccountEntry>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreApps(items: List<AppEntry>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreAccounts(items: List<AccountEntry>)
    @Query("SELECT * FROM notebook_notes ORDER BY isPinned DESC, updatedAt DESC, id DESC") fun notes(): kotlinx.coroutines.flow.Flow<List<NotebookNote>>
    @Query("SELECT * FROM notebook_notes ORDER BY updatedAt DESC, id DESC") suspend fun allNotes(): List<NotebookNote>
    @Insert suspend fun addNote(note: NotebookNote): Long
    @Update suspend fun updateNote(note: NotebookNote)
    @Delete suspend fun deleteNote(note: NotebookNote)
    @Query("DELETE FROM notebook_notes") suspend fun clearNotes()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreNotes(items: List<NotebookNote>)
}
private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE account_apps ADD COLUMN pinSalt TEXT")
        db.execSQL("ALTER TABLE account_apps ADD COLUMN pinHash TEXT")
    }
}
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS accounts_new (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                appId INTEGER NOT NULL,
                name TEXT NOT NULL,
                email TEXT NOT NULL,
                password TEXT NOT NULL,
                phone TEXT NOT NULL,
                note TEXT NOT NULL,
                FOREIGN KEY(appId) REFERENCES account_apps(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            INSERT INTO accounts_new (id, appId, name, email, password, phone, note)
            SELECT id, appId, name, email, password, phone, note FROM accounts
        """.trimIndent())
        db.execSQL("DROP TABLE accounts")
        db.execSQL("ALTER TABLE accounts_new RENAME TO accounts")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_accounts_appId ON accounts(appId)")
    }
}
private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS notebook_notes (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                imageData BLOB,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notebook_notes_updatedAt ON notebook_notes(updatedAt)")
    }
}
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notebook_notes ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE notebook_notes ADD COLUMN category TEXT NOT NULL DEFAULT 'عام'")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notebook_notes_category ON notebook_notes(category)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notebook_notes_isPinned ON notebook_notes(isPinned)")
    }
}
@Database(entities = [AppEntry::class, AccountEntry::class, NotebookNote::class], version = 5, exportSchema = false)
abstract class VaultDb : RoomDatabase() { abstract fun dao(): VaultDao }

private object VaultSecurity {
    private const val PREF = "vault_settings"
    private const val KEY_ALIAS = "hesabati_db_key_v1"
    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun hasPin(c: Context) = prefs(c).contains("pin_hash")
    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, 180_000, 256)
        chars.fill('\u0000')
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
    private fun deriveBackupKey(pin: String, salt: ByteArray): SecretKey {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, 250_000, 256)
        chars.fill('\u0000')
        return try {
            SecretKeySpec(
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded,
                "AES"
            )
        } finally {
            spec.clearPassword()
        }
    }
    fun createPinVerifier(pin: String): Pair<String, String> {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return b64(salt) to b64(hash(pin, salt))
    }
    fun verifyPin(pin: String, saltText: String?, hashText: String?): Boolean = try {
        if (saltText == null || hashText == null) false else
            java.security.MessageDigest.isEqual(hash(pin, un64(saltText)), un64(hashText))
    } catch (_: Exception) { false }
    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(c).edit().putString("pin_salt", b64(salt)).putString("pin_hash", b64(hash(pin, salt))).apply()
    }
    fun verify(c: Context, pin: String): Boolean = try {
        val p = prefs(c); val salt = un64(p.getString("pin_salt", "")!!)
        java.security.MessageDigest.isEqual(hash(pin, salt), un64(p.getString("pin_hash", "")!!))
    } catch (_: Exception) { false }
    fun biometric(c: Context) = prefs(c).getBoolean("biometric", false)
    fun setBiometric(c: Context, v: Boolean) { prefs(c).edit().putBoolean("biometric", v).apply() }
    fun secureScreen(c: Context) = prefs(c).getBoolean("secure", true)
    fun setSecureScreen(c: Context, v: Boolean) { prefs(c).edit().putBoolean("secure", v).apply() }
    private fun masterKey(): SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = javax.crypto.KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }
    private fun dbPassphrase(c: Context): ByteArray {
        val p = prefs(c); val encoded = p.getString("db_pass_enc", null)
        if (encoded == null) {
            val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, masterKey())
            p.edit().putString("db_iv", b64(cipher.iv)).putString("db_pass_enc", b64(cipher.doFinal(raw))).apply()
            return raw
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, un64(p.getString("db_iv", "")!!)))
        return cipher.doFinal(un64(encoded))
    }
    fun database(c: Context): VaultDb {
        SQLiteDatabase.loadLibs(c)
        val factory = SupportFactory(SQLiteDatabase.getBytes(b64(dbPassphrase(c)).toCharArray()))
        return Room.databaseBuilder(c, VaultDb::class.java, "hesabati_vault.db").openHelperFactory(factory).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()
    }
    fun encryptBackup(pin: String, plain: ByteArray): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = deriveBackupKey(pin, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key)
        return "HESABATI1".toByteArray() + salt + cipher.iv + cipher.doFinal(plain)
    }
    fun decryptBackup(pin: String, bytes: ByteArray): ByteArray {
        require(bytes.size > 37 && String(bytes.copyOfRange(0,9)) == "HESABATI1") { "ملف النسخة غير صالح" }
        val salt = bytes.copyOfRange(9,25); val iv = bytes.copyOfRange(25,37)
        val key = deriveBackupKey(pin, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(bytes.copyOfRange(37, bytes.size))
    }
    fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    fun un64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}

private object AppLockSignal {
    val requested = mutableStateOf(false)
    var skipNextStop: Boolean = false
}

private data class ScreenRoute(val locked: Boolean = false, val notebook: Boolean = false, val app: AppEntry? = null)

class MainActivity : FragmentActivity() {
    override fun onStop() {
        super.onStop()
        if (VaultSecurity.hasPin(this)) {
            if (AppLockSignal.skipNextStop) AppLockSignal.skipNextStop = false
            else AppLockSignal.requested.value = true
        }
    }
    override fun onResume() {
        super.onResume()
        // Prevent a stale exemption when an external activity did not pause this activity.
        AppLockSignal.skipNextStop = false
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("vault_settings", MODE_PRIVATE)
        window.setFlags(if (prefs.getBoolean("secure", true)) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)
        setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MaterialTheme(colorScheme = lightColorScheme(primary = Ink, onPrimary = Paper, background = Paper, surface = Paper, onSurface = Ink)) { VaultApp() } } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun VaultApp() {
    val context = LocalContext.current
    val db = remember { VaultSecurity.database(context) }
    val dao = remember { db.dao() }
    val scope = rememberCoroutineScope()

    var unlocked by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(!VaultSecurity.hasPin(context)) }
    var selected by remember { mutableStateOf<AppEntry?>(null) }
    var pin by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showNotebook by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var appPinTarget by remember { mutableStateOf<AppEntry?>(null) }
    var appDeleteTarget by remember { mutableStateOf<AppEntry?>(null) }
    var appPinText by remember { mutableStateOf("") }
    var appPinMessage by remember { mutableStateOf("") }
    var showAppPin by remember { mutableStateOf(false) }

    LaunchedEffect(AppLockSignal.requested.value) {
        if (AppLockSignal.requested.value && VaultSecurity.hasPin(context)) {
            unlocked = false
            selected = null
            showNotebook = false
            AppLockSignal.requested.value = false
        }
    }

    val apps by dao.apps().collectAsState(initial = emptyList())
    LaunchedEffect(Unit) {
        if (withContext(Dispatchers.IO) { dao.allApps().isEmpty() }) {
            listOf("واتساب", "تيليجرام", "إنستغرام", "فيسبوك", "سناب شات", "تيك توك", "إكس", "جيميل", "يوتيوب", "لينكدإن")
                .forEach { dao.addApp(AppEntry(title = it)) }
        }
    }

    BackHandler(selected != null || showNotebook) {
        if (showNotebook) showNotebook = false else selected = null
    }

    val screenRoute = when {
        !unlocked -> ScreenRoute(locked = true)
        showNotebook -> ScreenRoute(notebook = true)
        selected != null -> ScreenRoute(app = selected)
        else -> ScreenRoute()
    }

    AnimatedContent(
        targetState = screenRoute,
        transitionSpec = {
            (fadeIn(animationSpec = tween(220)) + scaleIn(initialScale = 0.97f, animationSpec = tween(220))) togetherWith
                fadeOut(animationSpec = tween(150))
        },
        label = "vault-screen-transition"
    ) { page ->
        when {
            page.locked -> {
        PinScreen(
            setup, pin, { pin = it }, message,
            submit = {
                if (setup) {
                    if (pin.length >= 6) {
                        VaultSecurity.setPin(context, pin)
                        setup = false
                        unlocked = true
                        pin = ""
                        message = ""
                    } else message = "اجعل الرمز 6 أحرف أو أرقام عربية على الأقل"
                } else if (VaultSecurity.verify(context, pin)) {
                    unlocked = true
                    pin = ""
                    message = ""
                } else {
                    pin = ""
                    message = "الرمز غير صحيح"
                }
            },
            showBiometric = VaultSecurity.biometric(context),
            biometric = {
                val manager = BiometricManager.from(context)
                if (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS) {
                    AppLockSignal.skipNextStop = true
                    val executor = ContextCompat.getMainExecutor(context)
                    BiometricPrompt(context as FragmentActivity, executor, object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            unlocked = true
                            message = ""
                        }
                    }).authenticate(
                        BiometricPrompt.PromptInfo.Builder()
                            .setTitle("فتح حساباتي")
                            .setSubtitle("التحقق من الهوية")
                            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                            .build()
                    )
                } else message = "البصمة غير متاحة على هذا الجهاز"
            }
        )
            }
            page.notebook -> {
                NotebookScreen(dao = dao, scope = scope, back = { showNotebook = false })
            }
            page.app != null -> {
                AccountTable(page.app, dao) { selected = null }
            }
            else -> {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("حساباتي", color = Ink) },
                    actions = {
                        IconButton(onClick = { showNotebook = true }) {
                            Icon(Icons.Default.MenuBook, contentDescription = "دفتر الملاحظات", tint = Ink)
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "الإعدادات", tint = Ink)
                        }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(onClick = { newName = ""; showAdd = true }, containerColor = Ink, contentColor = Paper) {
                    Icon(Icons.Default.Add, null)
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(),
                    label = { Text("بحث شامل بالاسم أو الإيميل أو الهاتف") },
                    leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true
                )
                Spacer(Modifier.height(14.dp))
                if (query.isNotBlank()) {
                    var results by remember { mutableStateOf(emptyList<AccountEntry>()) }
                    LaunchedEffect(query, apps) {
                        val allMatches = withContext(Dispatchers.IO) { dao.search(query.trim()) }
                        results = allMatches.filter { account ->
                            apps.firstOrNull { it.id == account.appId }?.locked != true
                        }
                    }
                    LazyColumn {
                        items(results, key = { it.id }) { account ->
                            val owner = apps.firstOrNull { it.id == account.appId }
                            Card(
                                onClick = { if (owner != null) { if (owner.locked) { appPinTarget = owner; appPinText = ""; appPinMessage = "" } else selected = owner } },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                colors = CardDefaults.cardColors(containerColor = Paper),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Line)
                            ) {
                                ListItem(
                                    headlineContent = { Text(account.name.ifBlank { account.phone }, color = Ink) },
                                    supportingContent = { Text(listOfNotNull(owner?.title, account.email).joinToString(" • "), color = Ink) },
                                    trailingContent = { Icon(Icons.Default.ChevronLeft, null, tint = Ink) }
                                )
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        GridCells.Adaptive(92.dp), modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(3.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(apps, key = { it.id }) { app ->
                            Card(
                                onClick = {
                                    if (app.locked) {
                                        appPinTarget = app
                                        appPinText = ""
                                        appPinMessage = ""
                                    } else selected = app
                                },
                                colors = CardDefaults.cardColors(containerColor = Paper),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Line),
                                modifier = Modifier.padding(4.dp).animateContentSize(animationSpec = tween(180)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        IconButton(
                                            onClick = {
                                                appPinTarget = app
                                                appPinText = ""
                                                appPinMessage = ""
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                if (app.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                                contentDescription = "إعداد قفل القسم",
                                                tint = Ink,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { appDeleteTarget = app },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "حذف القسم", tint = Ink, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    Icon(
                                        appIcon(app.title, app.locked),
                                        contentDescription = null,
                                        modifier = Modifier.size(28.dp),
                                        tint = Ink
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(app.title, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                }
                            }
                        }
                    }
                }
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, color = Ink)
                }
            }
        }

        if (showAdd) {
            AlertDialog(
                onDismissRequest = { showAdd = false },
                title = { Text("إضافة قسم") },
                text = { OutlinedTextField(newName, { newName = it }, label = { Text("اسم التطبيق أو القسم") }, singleLine = true) },
                confirmButton = {
                    TextButton(onClick = {
                        if (newName.isNotBlank()) scope.launch { dao.addApp(AppEntry(title = newName.trim(), custom = true)) }
                        showAdd = false
                    }) { Text("حفظ") }
                },
                dismissButton = { TextButton(onClick = { showAdd = false }) { Text("إلغاء") } }
            )
        }

        if (showSettings) {
            SettingsDialog(context, db, dao, { showSettings = false }, { message = it })
        }

        val target = appPinTarget
        if (target != null) {
            AlertDialog(
                onDismissRequest = { appPinTarget = null },
                title = { Text(if (target.locked) "فتح قسم ${target.title}" else "قفل قسم ${target.title}") },
                text = {
                    Column {
                        Text(if (target.locked) "أدخل رمز هذا القسم." else "أنشئ رمزاً خاصاً لهذا القسم (6 أحرف أو أرقام عربية على الأقل).")
                        OutlinedTextField(
                            value = toArabicDigits(appPinText),
                            onValueChange = { value ->
                                val normalized = normalizeArabicDigits(value)
                                if (normalized.length <= 12 && isValidPinCharacters(normalized)) {
                                    appPinText = normalized
                                    appPinMessage = ""
                                }
                            },
                            label = { Text("رمز القسم") },
                            visualTransformation = if (showAppPin) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showAppPin = !showAppPin }) {
                                    Icon(
                                        if (showAppPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showAppPin) "إخفاء الرمز" else "إظهار الرمز"
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            singleLine = true
                        )
                        if (appPinMessage.isNotBlank()) Text(appPinMessage, color = Ink)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (target.locked) {
                            if (VaultSecurity.verifyPin(appPinText, target.pinSalt, target.pinHash)) {
                                selected = target
                                appPinTarget = null
                            } else appPinMessage = "الرمز غير صحيح"
                        } else if (appPinText.length >= 6) {
                            val verifier = VaultSecurity.createPinVerifier(appPinText)
                            scope.launch(Dispatchers.IO) {
                                dao.updateApp(target.copy(locked = true, pinSalt = verifier.first, pinHash = verifier.second))
                            }
                            appPinTarget = null
                            message = "تم قفل قسم ${target.title}"
                        } else appPinMessage = "الرمز يجب أن يتكون من 6 أحرف أو أرقام عربية على الأقل"
                    }) { Text(if (target.locked) "فتح القسم" else "تفعيل القفل") }
                },
                dismissButton = {
                    Row {
                        if (target.locked) {
                            if (VaultSecurity.biometric(context)) {
                                TextButton(onClick = {
                                    val manager = BiometricManager.from(context)
                                    if (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS) {
                                        AppLockSignal.skipNextStop = true
                                        BiometricPrompt(context as FragmentActivity, ContextCompat.getMainExecutor(context), object : BiometricPrompt.AuthenticationCallback() {
                                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                                selected = target
                                                appPinTarget = null
                                            }
                                        }).authenticate(
                                            BiometricPrompt.PromptInfo.Builder()
                                                .setTitle("فتح قسم ${target.title}")
                                                .setSubtitle("التحقق بالبصمة")
                                                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                                                .build()
                                        )
                                    } else appPinMessage = "البصمة غير متاحة؛ استخدم رمز القسم"
                                }) { Icon(Icons.Default.Fingerprint, null); Text("بصمة") }
                            }
                            TextButton(onClick = {
                                if (VaultSecurity.verifyPin(appPinText, target.pinSalt, target.pinHash)) {
                                    val unlockedApp = target.copy(locked = false, pinSalt = null, pinHash = null)
                                    scope.launch(Dispatchers.IO) { dao.updateApp(unlockedApp) }
                                    selected = unlockedApp
                                    appPinTarget = null
                                } else appPinMessage = "الرمز غير صحيح"
                            }) { Text("إزالة القفل") }
                        }
                        TextButton(onClick = { appPinTarget = null }) { Text("إلغاء") }
                    }
                }
            )
        }

        val deleteTarget = appDeleteTarget
        if (deleteTarget != null) {
            AlertDialog(
                onDismissRequest = { appDeleteTarget = null },
                title = { Text("حذف القسم") },
                text = { Text("سيتم حذف قسم «${deleteTarget.title}» وجميع الحسابات والملاحظات المحفوظة بداخله. لا يمكن التراجع عن هذه العملية.") },
                confirmButton = {
                    TextButton(onClick = {
                        scope.launch(Dispatchers.IO) {
                            dao.deleteApp(deleteTarget)
                        }
                        appDeleteTarget = null
                        message = "تم حذف القسم"
                    }) { Text("حذف") }
                },
                dismissButton = { TextButton(onClick = { appDeleteTarget = null }) { Text("إلغاء") } }
            )
        }
            }
        }
    }
}

private fun compressNotebookImage(context: Context, uri: Uri): ByteArray {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        ?: error("تعذرت قراءة الصورة")
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "ملف الصورة غير صالح" }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1500) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: error("تعذر تحميل الصورة")
    val longest = maxOf(decoded.width, decoded.height)
    val scale = minOf(1f, 1500f / longest.toFloat())
    val scaled = if (scale < 1f) {
        Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
    } else decoded
    val whiteBackground = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
    Canvas(whiteBackground).apply {
        drawColor(Color.WHITE)
        drawBitmap(scaled, 0f, 0f, null)
    }
    return try {
        ByteArrayOutputStream().use { output ->
            whiteBackground.compress(Bitmap.CompressFormat.JPEG, 82, output)
            output.toByteArray()
        }
    } finally {
        whiteBackground.recycle()
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
    }
}

private fun noteDate(timestamp: Long): String =
    SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale("ar")).format(Date(timestamp))

private val NotebookCategories = listOf("عام", "العمل", "الحسابات", "المعلومات الشخصية")

private fun notebookText(note: NotebookNote): String = buildString {
    append(note.title.ifBlank { "ملاحظة بدون عنوان" })
    append("\n")
    append("التصنيف: ")
    append(note.category)
    append("\n")
    append("تاريخ التحديث: ")
    append(noteDate(note.updatedAt))
    append("\n\n")
    append(note.body)
}

private fun safeDocumentName(title: String, extension: String): String {
    val base = title.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .take(45).ifBlank { "ملاحظة" }
    return base + extension
}

private fun createNotebookPdf(note: NotebookNote): ByteArray {
    val document = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val margin = 42f
    val contentWidth = pageWidth - (margin * 2).toInt()
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 23f
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.DKGRAY
        textSize = 12f
    }
    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 16f
    }
    val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GRAY
        textSize = 10f
        textAlign = Paint.Align.CENTER
    }
    var pageNumber = 1
    var currentPage = document.startPage(
        PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
    )
    var canvas = currentPage.canvas
    var y = margin

    fun finishCurrentPage() {
        canvas.drawText(pageNumber.toString(), pageWidth / 2f, pageHeight - 20f, footerPaint)
        document.finishPage(currentPage)
        pageNumber++
    }
    fun startNextPage() {
        finishCurrentPage()
        currentPage = document.startPage(
            PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        )
        canvas = currentPage.canvas
        y = margin
    }
    fun makeLayout(text: String, paint: TextPaint): StaticLayout =
        StaticLayout.Builder.obtain(text.ifBlank { " " }, 0, text.ifBlank { " " }.length, paint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(5f, 1f)
            .build()

    fun drawLayoutAcrossPages(layout: StaticLayout) {
        var line = 0
        while (line < layout.lineCount) {
            val lineHeight = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
            if (y + lineHeight > pageHeight - margin) startNextPage()
            val top = layout.getLineTop(line)
            val bottom = layout.getLineBottom(line)
            canvas.save()
            canvas.translate(margin, y - top)
            canvas.clipRect(0f, top.toFloat(), contentWidth.toFloat(), bottom.toFloat())
            layout.draw(canvas)
            canvas.restore()
            y += lineHeight + 2f
            line++
        }
    }

    return try {
        canvas.drawText("دفتر الملاحظات", pageWidth - margin, y, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 11f
            textAlign = Paint.Align.RIGHT
        })
        y += 24f
        drawLayoutAcrossPages(makeLayout(note.title.ifBlank { "ملاحظة بدون عنوان" }, titlePaint))
        y += 8f
        drawLayoutAcrossPages(makeLayout("التصنيف: " + note.category + "    |    " + noteDate(note.updatedAt), metaPaint))
        y += 14f

        val imageBytes = note.imageData
        if (imageBytes != null) {
            val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            if (bitmap != null) {
                val ratio = minOf(1f, contentWidth.toFloat() / bitmap.width.toFloat(), 260f / bitmap.height.toFloat())
                val drawWidth = bitmap.width * ratio
                val drawHeight = bitmap.height * ratio
                if (y + drawHeight > pageHeight - margin) startNextPage()
                canvas.drawBitmap(
                    bitmap,
                    null,
                    RectF(margin, y, margin + drawWidth, y + drawHeight),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                )
                y += drawHeight + 16f
                bitmap.recycle()
            }
        }

        if (note.body.isNotBlank()) {
            drawLayoutAcrossPages(makeLayout(note.body, bodyPaint))
        }
        finishCurrentPage()
        ByteArrayOutputStream().use { output ->
            document.writeTo(output)
            output.toByteArray()
        }
    } finally {
        document.close()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun NotebookScreen(dao: VaultDao, scope: kotlinx.coroutines.CoroutineScope, back: () -> Unit) {
    val notes by dao.notes().collectAsState(initial = emptyList())
    var editingNote by remember { mutableStateOf<NotebookNote?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("الكل") }
    val categories = listOf("الكل") + NotebookCategories
    val filteredNotes = remember(notes, searchQuery, selectedCategory) {
        val query = searchQuery.trim().lowercase(Locale.ROOT)
        notes.filter { note ->
            val matchesSearch = query.isBlank() ||
                note.title.lowercase(Locale.ROOT).contains(query) ||
                note.body.lowercase(Locale.ROOT).contains(query)
            val matchesCategory = selectedCategory == "الكل" || note.category == selectedCategory
            matchesSearch && matchesCategory
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("دفتر الملاحظات", color = Ink) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, contentDescription = "رجوع", tint = Ink) } }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editingNote = null; showEditor = true },
                containerColor = Ink,
                contentColor = Paper
            ) { Icon(Icons.Default.Add, contentDescription = "إضافة ملاحظة") }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                label = { Text("ابحث في العنوان أو نص الملاحظة") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "مسح البحث")
                    }
                },
                singleLine = true
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category) }
                    )
                }
            }

            if (filteredNotes.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().weight(1f).padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        if (searchQuery.isNotBlank() || selectedCategory != "الكل") Icons.Default.SearchOff else Icons.Default.MenuBook,
                        contentDescription = null,
                        tint = Ink,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (notes.isEmpty()) "دفترك الخاص" else "لا توجد ملاحظات مطابقة",
                        style = MaterialTheme.typography.titleLarge,
                        color = Ink
                    )
                    Text(
                        if (notes.isEmpty()) "أضف ملاحظتك الأولى، ويمكنك إرفاق صورة بها." else "جرّب كلمة بحث أو تصنيفاً آخر.",
                        color = Ink,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(12.dp, 10.dp, 12.dp, 88.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    items(filteredNotes, key = { it.id }) { note ->
                        Card(
                            onClick = { editingNote = note; showEditor = true },
                            modifier = Modifier.fillMaxWidth().animateContentSize(tween(180)),
                            colors = CardDefaults.cardColors(containerColor = Paper),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Line),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        note.title.ifBlank { "ملاحظة بدون عنوان" },
                                        modifier = Modifier.weight(1f),
                                        color = Ink,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1
                                    )
                                    IconButton(
                                        onClick = {
                                            scope.launch(Dispatchers.IO) {
                                                dao.updateNote(note.copy(isPinned = !note.isPinned, updatedAt = System.currentTimeMillis()))
                                            }
                                        }
                                    ) {
                                        Icon(
                                            if (note.isPinned) Icons.Default.PushPin else Icons.Default.PushPin,
                                            contentDescription = if (note.isPinned) "إلغاء التثبيت" else "تثبيت الملاحظة",
                                            tint = if (note.isPinned) Ink else Ink.copy(alpha = 0.45f)
                                        )
                                    }
                                    if (note.imageData != null) Icon(Icons.Default.Image, contentDescription = "تحتوي على صورة", tint = Ink)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        color = Ink.copy(alpha = 0.07f),
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Text(note.category, Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = Ink, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(noteDate(note.updatedAt), color = Ink.copy(alpha = 0.62f), style = MaterialTheme.typography.labelSmall)
                                }
                                if (note.body.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(note.body, color = Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        NotebookEditorDialog(
            initialNote = editingNote,
            onDismiss = { showEditor = false },
            onSave = { note ->
                showEditor = false
                scope.launch(Dispatchers.IO) {
                    if (note.id == 0L) dao.addNote(note) else dao.updateNote(note)
                }
            },
            onDelete = { note ->
                showEditor = false
                scope.launch(Dispatchers.IO) { dao.deleteNote(note) }
            }
        )
    }
}

@Composable private fun NotebookEditorDialog(
    initialNote: NotebookNote?,
    onDismiss: () -> Unit,
    onSave: (NotebookNote) -> Unit,
    onDelete: (NotebookNote) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(initialNote?.id) { mutableStateOf(initialNote?.title ?: "") }
    var body by remember(initialNote?.id) { mutableStateOf(initialNote?.body ?: "") }
    var imageData by remember(initialNote?.id) { mutableStateOf(initialNote?.imageData) }
    var category by remember(initialNote?.id) { mutableStateOf(initialNote?.category ?: "عام") }
    var isPinned by remember(initialNote?.id) { mutableStateOf(initialNote?.isPinned ?: false) }
    var imageError by remember { mutableStateOf("") }
    var exportError by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    fun currentNote(): NotebookNote {
        val now = System.currentTimeMillis()
        return NotebookNote(
            id = initialNote?.id ?: 0L,
            title = title.trim(),
            body = body.trim(),
            imageData = imageData,
            createdAt = initialNote?.createdAt ?: now,
            updatedAt = now,
            isPinned = isPinned,
            category = category
        )
    }

    val canSave = title.isNotBlank() || body.isNotBlank() || imageData != null
    val textExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            val note = currentNote()
            scope.launch {
                try {
                    val bytes = notebookText(note).toByteArray(Charsets.UTF_8)
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri) ?: error("تعذر إنشاء الملف")
                        output.use { it.write(bytes); it.flush() }
                    }
                    Toast.makeText(context, "تم تصدير الملاحظة كنص", Toast.LENGTH_SHORT).show()
                } catch (error: Exception) {
                    exportError = "تعذر تصدير النص: " + (error.message ?: "خطأ غير معروف")
                }
            }
        }
    }
    val pdfExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val note = currentNote()
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.Default) { createNotebookPdf(note) }
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri) ?: error("تعذر إنشاء ملف PDF")
                        output.use { it.write(bytes); it.flush() }
                    }
                    Toast.makeText(context, "تم تصدير الملاحظة PDF مع الصورة", Toast.LENGTH_SHORT).show()
                } catch (error: Exception) {
                    exportError = "تعذر تصدير PDF: " + (error.message ?: "خطأ غير معروف")
                }
            }
        }
    }
    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    imageData = withContext(Dispatchers.IO) { compressNotebookImage(context, uri) }
                    imageError = ""
                } catch (error: Exception) {
                    imageError = "تعذر إضافة الصورة: " + (error.message ?: "خطأ غير معروف")
                }
            }
        }
    }
    val previewBitmap = remember(imageData) {
        imageData?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = androidx.compose.ui.graphics.Color(0xFFFFFEF8),
            shape = androidx.compose.ui.graphics.RectangleShape
        ) {
            Box(Modifier.fillMaxSize()) {
                androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                    val ruleGap = 34.dp.toPx()
                    var lineY = 72.dp.toPx()
                    while (lineY < size.height) {
                        drawLine(
                            color = androidx.compose.ui.graphics.Color(0xFFDCE7F1),
                            start = androidx.compose.ui.geometry.Offset(0f, lineY),
                            end = androidx.compose.ui.geometry.Offset(size.width, lineY),
                            strokeWidth = 1.dp.toPx()
                        )
                        lineY += ruleGap
                    }
                    val marginX = size.width - 43.dp.toPx()
                    drawLine(
                        color = androidx.compose.ui.graphics.Color(0xFFE6A6A6),
                        start = androidx.compose.ui.geometry.Offset(marginX, 0f),
                        end = androidx.compose.ui.geometry.Offset(marginX, size.height),
                        strokeWidth = 1.2.dp.toPx()
                    )
                }
                Column(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "العودة إلى الدفتر", tint = Ink)
                        }
                        Text(
                            if (initialNote == null) "ملاحظة جديدة" else "تعديل الملاحظة",
                            modifier = Modifier.weight(1f),
                            color = Ink,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1
                        )
                        if (initialNote != null) {
                            IconButton(onClick = { confirmDelete = true }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "حذف الملاحظة", tint = Ink)
                            }
                        }
                        IconButton(
                            onClick = { if (canSave) textExportLauncher.launch(safeDocumentName(title, ".txt")) },
                            enabled = canSave
                        ) {
                            Icon(Icons.Default.TextSnippet, contentDescription = "تصدير الملاحظة كنص", tint = Ink)
                        }
                        IconButton(
                            onClick = { if (canSave) pdfExportLauncher.launch(safeDocumentName(title, ".pdf")) },
                            enabled = canSave
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = "تصدير PDF", tint = Ink)
                        }
                        IconButton(onClick = { if (canSave) onSave(currentNote()) }, enabled = canSave) {
                            Icon(Icons.Default.Save, contentDescription = "حفظ الملاحظة", tint = Ink)
                        }
                    }
                    Divider(color = Line)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 58.dp, end = 14.dp, top = 18.dp, bottom = 26.dp)
                    ) {
                        Text("دفتر الملاحظات", color = Ink.copy(alpha = 0.65f), style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("عنوان الملاحظة") },
                            singleLine = true
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("التصنيف", color = Ink, style = MaterialTheme.typography.labelLarge)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            NotebookCategories.forEach { value ->
                                FilterChip(
                                    selected = category == value,
                                    onClick = { category = value },
                                    label = { Text(value) }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("تثبيت الملاحظة في أعلى الدفتر", Modifier.weight(1f), color = Ink, style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = isPinned, onCheckedChange = { isPinned = it })
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = body,
                            onValueChange = { body = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("اكتب ملاحظتك هنا") },
                            minLines = 14,
                            maxLines = 32
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { imagePicker.launch("image/*") }) {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                                Spacer(Modifier.width(5.dp))
                                Text(if (imageData == null) "إضافة صورة" else "تغيير الصورة")
                            }
                            if (imageData != null) {
                                TextButton(onClick = { imageData = null }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null)
                                    Text("إزالة الصورة")
                                }
                            }
                        }
                        if (previewBitmap != null) {
                            Spacer(Modifier.height(10.dp))
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = "الصورة المرفقة بالملاحظة",
                                modifier = Modifier.fillMaxWidth().heightIn(max = 230.dp),
                                contentScale = ContentScale.Fit
                            )
                        }
                        if (imageError.isNotBlank()) {
                            Spacer(Modifier.height(5.dp))
                            Text(imageError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (exportError.isNotBlank()) {
                            Spacer(Modifier.height(5.dp))
                            Text(exportError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (initialNote != null) {
                            Spacer(Modifier.height(10.dp))
                            Text("آخر تحديث: " + noteDate(initialNote.updatedAt), color = Ink.copy(alpha = 0.65f), style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { if (canSave) onSave(currentNote()) },
                            enabled = canSave,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Paper)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null)
                            Spacer(Modifier.width(7.dp))
                            Text("حفظ الملاحظة")
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete && initialNote != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف الملاحظة؟") },
            text = { Text("سيتم حذف هذه الملاحظة والصورة المرفقة بها نهائياً.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(initialNote) }) { Text("حذف الملاحظة") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } }
        )
    }
}

@Composable private fun appIcon(title: String, locked: Boolean): androidx.compose.ui.graphics.vector.ImageVector {
    if (locked) return Icons.Default.Lock
    return when (title.lowercase()) {
        "واتساب" -> Icons.Default.Chat
        "تيليجرام" -> Icons.Default.Send
        "إنستغرام" -> Icons.Default.CameraAlt
        "فيسبوك" -> Icons.Default.People
        "سناب شات" -> Icons.Default.Camera
        "تيك توك" -> Icons.Default.MusicNote
        "إكس", "تويتر" -> Icons.Default.Tag
        "جيميل" -> Icons.Default.Mail
        "يوتيوب" -> Icons.Default.PlayCircle
        "لينكدإن" -> Icons.Default.Work
        else -> Icons.Default.Apps
    }
}

private fun normalizeArabicDigits(value: String): String = value.map { ch ->
    when (ch) {
        '٠' -> '0'; '١' -> '1'; '٢' -> '2'; '٣' -> '3'; '٤' -> '4'
        '٥' -> '5'; '٦' -> '6'; '٧' -> '7'; '٨' -> '8'; '٩' -> '9'
        '۰' -> '0'; '۱' -> '1'; '۲' -> '2'; '۳' -> '3'; '۴' -> '4'
        '۵' -> '5'; '۶' -> '6'; '۷' -> '7'; '۸' -> '8'; '۹' -> '9'
        else -> ch
    }
}.joinToString("")

private fun toArabicDigits(value: String): String = value.map { ch ->
    if (ch in '0'..'9') ('٠'.code + (ch - '0')).toChar() else ch
}.joinToString("")

private fun isValidPinCharacters(value: String): Boolean = value.all { ch ->
    ch in '0'..'9' || (
        Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.ARABIC && Character.isLetter(ch)
    )
}

@Composable private fun PinScreen(setup: Boolean, pin: String, onPin: (String)->Unit, message: String, submit: ()->Unit, showBiometric: Boolean, biometric: ()->Unit) {
    var showPin by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher),
            contentDescription = "أيقونة تطبيق حساباتي",
            modifier = Modifier.size(156.dp),
            contentScale = ContentScale.Fit
        )
        Spacer(Modifier.height(22.dp))
        Text("حساباتي", style = MaterialTheme.typography.headlineMedium, color = Ink)
        Spacer(Modifier.height(10.dp))
        Text(
            if (setup) "أنشئ رمز الدخول لحماية بياناتك" else "أدخل رمز الدخول لفتح التطبيق",
            style = MaterialTheme.typography.bodyMedium,
            color = Ink.copy(alpha = 0.72f)
        )
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = toArabicDigits(pin),
            onValueChange = {
                val normalized = normalizeArabicDigits(it)
                if (normalized.length <= 12 && isValidPinCharacters(normalized)) onPin(normalized)
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("رمز الدخول (حروف أو أرقام عربية)") },
            trailingIcon = {
                IconButton(onClick = { showPin = !showPin }) {
                    Icon(
                        if (showPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (showPin) "إخفاء الرمز" else "إظهار الرمز"
                    )
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true
        )
        if (message.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(message, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = submit,
            colors = ButtonDefaults.buttonColors(containerColor = Ink),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) { Text(if (setup) "حفظ الرمز" else "فتح التطبيق") }
        if (!setup && showBiometric) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = biometric) {
                Icon(Icons.Default.Fingerprint, null)
                Text(" فتح بالبصمة")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun AccountTable(app: AppEntry, dao: VaultDao, back: ()->Unit) {
    val rows by dao.accounts(app.id).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var shareText by remember { mutableStateOf("") }
    Scaffold(topBar = { TopAppBar(title = { Text(app.title, color = Ink) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, null, tint = Ink) } }, actions = { IconButton(onClick = { shareText = rows.joinToString("\n") { "الاسم: ${it.name}\nالإيميل: ${it.email}\nكلمة السر: ${it.password}\nالهاتف: ${it.phone}\nملاحظة: ${it.note}" } }) { Icon(Icons.Default.Share, null, tint = Ink) } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Text("الاسم / الهاتف", color = Ink, modifier = Modifier.width(180.dp))
                Text("الإيميل", color = Ink, modifier = Modifier.width(180.dp))
                Text("كلمة السر", color = Ink, modifier = Modifier.width(180.dp))
            }
            Divider(color = Line)
            LazyColumn {
                items(rows, key = { it.id }) { row -> AccountRow(row) { updated -> scope.launch(Dispatchers.IO) { dao.save(updated) } } }
                item { AccountRow(AccountEntry(appId = app.id), isLast = true) { updated -> if (updated.name.isNotBlank() || updated.email.isNotBlank() || updated.password.isNotBlank() || updated.phone.isNotBlank() || updated.note.isNotBlank()) scope.launch(Dispatchers.IO) { dao.save(updated) } } }
            }
        }
    }
    if (shareText.isNotBlank()) {
        val ctx = LocalContext.current
        LaunchedEffect(shareText) { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText), "مشاركة الحسابات")); shareText = "" }
    }
}

@Composable private fun AccountRow(row: AccountEntry, isLast: Boolean = false, onSave: (AccountEntry)->Unit) {
    var name by remember(row.id) { mutableStateOf(row.name) }
    var email by remember(row.id) { mutableStateOf(row.email) }
    var password by remember(row.id) { mutableStateOf(row.password) }
    var phone by remember(row.id) { mutableStateOf(row.phone) }
    var note by remember(row.id) { mutableStateOf(row.note) }
    var visible by remember { mutableStateOf(false) }
    var dirty by remember(row.id) { mutableStateOf(false) }
    var nameFocused by remember(row.id) { mutableStateOf(false) }
    var emailFocused by remember(row.id) { mutableStateOf(false) }
    var passwordFocused by remember(row.id) { mutableStateOf(false) }
    var phoneFocused by remember(row.id) { mutableStateOf(false) }
    var noteFocused by remember(row.id) { mutableStateOf(false) }
    val nameWidth by animateDpAsState(if (nameFocused) 190.dp else 128.dp, tween(180), label = "name-field-width")
    val emailWidth by animateDpAsState(if (emailFocused) 200.dp else 132.dp, tween(180), label = "email-field-width")
    val passwordWidth by animateDpAsState(if (passwordFocused) 190.dp else 128.dp, tween(180), label = "password-field-width")
    val phoneWidth by animateDpAsState(if (phoneFocused) 180.dp else 124.dp, tween(180), label = "phone-field-width")
    val noteWidth by animateDpAsState(if (noteFocused) 190.dp else 128.dp, tween(180), label = "note-field-width")
    val stableId = remember(row.id, isLast) { if (row.id == 0L) System.nanoTime().coerceAtLeast(1L) else row.id }
    val ctx = LocalContext.current
    val copyValue: (String, String) -> Unit = { label, value ->
        if (value.isNotBlank()) {
            val clip = android.content.ClipData.newPlainText(label, value)
            if (label == "كلمة السر" && Build.VERSION.SDK_INT >= 33) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip)
        }
    }
    val shareRow = {
        val content = "الاسم: " + name + "\nالإيميل: " + email + "\nكلمة السر: " + password + "\nالهاتف: " + phone + "\nملاحظة: " + note
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, content)
        ctx.startActivity(Intent.createChooser(send, "مشاركة الحساب"))
    }
    LaunchedEffect(name, email, password, phone, note, dirty) {
        if (dirty) {
            delay(350)
            val hasContent = name.isNotBlank() || email.isNotBlank() || password.isNotBlank() ||
                phone.isNotBlank() || note.isNotBlank()
            if (!isLast || hasContent) {
                onSave(row.copy(id = stableId, name = name, email = email, password = password, phone = phone, note = note))
            }
            dirty = false
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).animateContentSize(tween(160))) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(name, { name = it; dirty = true }, Modifier.width(nameWidth).onFocusChanged { nameFocused = it.isFocused }.padding(end = 3.dp), label = { Text("الاسم") }, singleLine = true, textStyle = MaterialTheme.typography.bodySmall, trailingIcon = { IconButton(onClick = { copyValue("الاسم", name) }) { Icon(Icons.Default.ContentCopy, null) } })
            OutlinedTextField(email, { email = it; dirty = true }, Modifier.width(emailWidth).onFocusChanged { emailFocused = it.isFocused }.padding(horizontal = 3.dp), label = { Text("الإيميل") }, singleLine = true, textStyle = MaterialTheme.typography.bodySmall, trailingIcon = { IconButton(onClick = { copyValue("الإيميل", email) }) { Icon(Icons.Default.ContentCopy, null) } })
            OutlinedTextField(password, { password = it; dirty = true }, Modifier.width(passwordWidth).onFocusChanged { passwordFocused = it.isFocused }.padding(start = 3.dp), label = { Text("كلمة السر") }, singleLine = true, textStyle = MaterialTheme.typography.bodySmall, visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { Row { IconButton(onClick = { visible = !visible }) { Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility, null) }; IconButton(onClick = { copyValue("كلمة السر", password) }) { Icon(Icons.Default.ContentCopy, null) } } })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(phone, { phone = it; dirty = true }, Modifier.width(phoneWidth).onFocusChanged { phoneFocused = it.isFocused }, label = { Text("رقم الهاتف") }, singleLine = true, textStyle = MaterialTheme.typography.bodySmall, trailingIcon = { IconButton(onClick = { copyValue("رقم الهاتف", phone) }) { Icon(Icons.Default.ContentCopy, null) } })
            OutlinedTextField(note, { note = it; dirty = true }, Modifier.width(noteWidth).onFocusChanged { noteFocused = it.isFocused }.padding(start = 4.dp), label = { Text("ملاحظة") }, singleLine = true, textStyle = MaterialTheme.typography.bodySmall, trailingIcon = { IconButton(onClick = { copyValue("ملاحظة", note) }) { Icon(Icons.Default.ContentCopy, null) } })
            IconButton(onClick = shareRow) { Icon(Icons.Default.Share, contentDescription = "مشاركة الحساب", tint = Ink) }
        }
        Divider(color = Line, thickness = 1.dp)
    }
}

@Composable private fun SettingsDialog(context: Context, db: VaultDb, dao: VaultDao, close: ()->Unit, report: (String)->Unit) {
    var bio by remember { mutableStateOf(VaultSecurity.biometric(context)) }
    var secure by remember { mutableStateOf(VaultSecurity.secureScreen(context)) }
    var backupPin by remember { mutableStateOf("") }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var showCurrentPin by remember { mutableStateOf(false) }
    var showNewPin by remember { mutableStateOf(false) }
    var showBackupPin by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Triple<List<AppEntry>, List<AccountEntry>, List<NotebookNote>>?>(null) }
    val scope = rememberCoroutineScope()

    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) scope.launch {
            try {
                val allApps = withContext(Dispatchers.IO) { dao.allApps() }
                val allAccounts = withContext(Dispatchers.IO) { dao.allAccounts() }
                val allNotes = withContext(Dispatchers.IO) { dao.allNotes() }
                val encrypted = withContext(Dispatchers.Default) {
                val obj = JSONObject()
                obj.put("format", "hesabati-backup-v1")
                obj.put("apps", JSONArray().apply {
                    allApps.forEach { app ->
                        put(JSONObject()
                            .put("id", app.id).put("title", app.title)
                            .put("locked", app.locked).put("custom", app.custom)
                            .put("pinSalt", app.pinSalt ?: JSONObject.NULL)
                            .put("pinHash", app.pinHash ?: JSONObject.NULL))
                    }
                })
                obj.put("accounts", JSONArray().apply {
                    allAccounts.forEach { account ->
                        put(JSONObject()
                            .put("id", account.id).put("appId", account.appId)
                            .put("name", account.name).put("email", account.email)
                            .put("password", account.password).put("phone", account.phone)
                            .put("note", account.note))
                    }
                })
                obj.put("notes", JSONArray().apply {
                    allNotes.forEach { note ->
                        put(JSONObject()
                            .put("id", note.id)
                            .put("title", note.title)
                            .put("body", note.body)
                            .put("imageData", note.imageData?.let { VaultSecurity.b64(it) } ?: JSONObject.NULL)
                            .put("createdAt", note.createdAt)
                            .put("updatedAt", note.updatedAt)
                            .put("isPinned", note.isPinned)
                            .put("category", note.category))
                    }
                })
                    VaultSecurity.encryptBackup(backupPin, obj.toString().toByteArray(Charsets.UTF_8))
                }
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri) ?: error("تعذر فتح ملف الحفظ")
                    output.use { it.write(encrypted); it.flush() }
                }
                report("تم حفظ النسخة المشفرة. جارٍ فتح خيارات المشاركة.")
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                AppLockSignal.skipNextStop = true
                context.startActivity(Intent.createChooser(send, "مشاركة النسخة الاحتياطية"))
            } catch (e: Exception) {
                report("تعذر إنشاء النسخة: ${e.message ?: "خطأ غير معروف"}")
            }
        }
    }

    val restoreLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("تعذر قراءة ملف النسخة")
                }
                val restoredData = withContext(Dispatchers.Default) {
                val plain = VaultSecurity.decryptBackup(backupPin, bytes)
                val obj = JSONObject(String(plain, Charsets.UTF_8))
                require(obj.optString("format") == "hesabati-backup-v1") { "صيغة النسخة غير مدعومة" }

                val appArray = obj.getJSONArray("apps")
                val restoredApps = (0 until appArray.length()).map { index ->
                    val item = appArray.getJSONObject(index)
                    AppEntry(
                        id = item.getLong("id"),
                        title = item.getString("title"),
                        locked = item.optBoolean("locked"),
                        custom = item.optBoolean("custom"),
                        pinSalt = if (item.isNull("pinSalt")) null else item.getString("pinSalt"),
                        pinHash = if (item.isNull("pinHash")) null else item.getString("pinHash")
                    )
                }
                val accountArray = obj.getJSONArray("accounts")
                val restoredAccounts = (0 until accountArray.length()).map { index ->
                    val item = accountArray.getJSONObject(index)
                    AccountEntry(
                        id = item.getLong("id"),
                        appId = item.getLong("appId"),
                        name = item.optString("name"),
                        email = item.optString("email"),
                        password = item.optString("password"),
                        phone = item.optString("phone"),
                        note = item.optString("note")
                    )
                }
                require(restoredAccounts.all { account -> restoredApps.any { it.id == account.appId } }) {
                    "النسخة تحتوي على حسابات مرتبطة بأقسام غير موجودة"
                }
                val noteArray = obj.optJSONArray("notes")
                val restoredNotes = if (noteArray == null) emptyList() else (0 until noteArray.length()).map { index ->
                    val item = noteArray.getJSONObject(index)
                    NotebookNote(
                        id = item.getLong("id"),
                        title = item.optString("title"),
                        body = item.optString("body"),
                        imageData = if (item.isNull("imageData")) null else VaultSecurity.un64(item.getString("imageData")),
                        createdAt = item.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = item.optLong("updatedAt", System.currentTimeMillis()),
                        isPinned = item.optBoolean("isPinned", false),
                        category = item.optString("category", "عام")
                    )
                }
                Triple(restoredApps, restoredAccounts, restoredNotes)

                }
                pendingRestore = restoredData
                report("تم التحقق من النسخة. راجع رسالة التأكيد قبل استبدال بياناتك الحالية.")
            } catch (e: Exception) {
                report("فشلت الاستعادة: ${e.message ?: "تحقق من رمز النسخة وسلامة الملف"}")
            }
        }
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("الإعدادات") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("السماح بفتح التطبيق بالبصمة", Modifier.weight(1f), color = Ink)
                    Switch(
                        checked = bio,
                        onCheckedChange = { value ->
                            val available = BiometricManager.from(context).canAuthenticate(
                                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                            ) == BiometricManager.BIOMETRIC_SUCCESS
                            if (value && !available) report("البصمة أو قفل الجهاز غير متاح")
                            else { bio = value; VaultSecurity.setBiometric(context, value) }
                        }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("منع تصوير الشاشة", Modifier.weight(1f), color = Ink)
                    Switch(
                        checked = secure,
                        onCheckedChange = { value ->
                            secure = value
                            VaultSecurity.setSecureScreen(context, value)
                            (context as? ComponentActivity)?.window?.let { window ->
                                if (value) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                            }
                        }
                    )
                }
                Divider(color = Line)
                Text("تغيير رمز التطبيق", style = MaterialTheme.typography.titleMedium, color = Ink)
                OutlinedTextField(
                    value = toArabicDigits(currentPin),
                    onValueChange = { value ->
                        val normalized = normalizeArabicDigits(value)
                        if (normalized.length <= 12 && isValidPinCharacters(normalized)) currentPin = normalized
                    },
                    label = { Text("الرمز الحالي (حروف أو أرقام عربية)") },
                    visualTransformation = if (showCurrentPin) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showCurrentPin = !showCurrentPin }) {
                            Icon(if (showCurrentPin) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "إظهار أو إخفاء الرمز الحالي")
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    singleLine = true
                )
                OutlinedTextField(
                    value = toArabicDigits(newPin),
                    onValueChange = { value ->
                        val normalized = normalizeArabicDigits(value)
                        if (normalized.length <= 12 && isValidPinCharacters(normalized)) newPin = normalized
                    },
                    label = { Text("الرمز الجديد (٦ أحرف أو أرقام عربية على الأقل)") },
                    visualTransformation = if (showNewPin) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showNewPin = !showNewPin }) {
                            Icon(if (showNewPin) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "إظهار أو إخفاء الرمز الجديد")
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    singleLine = true
                )
                Button(onClick = {
                    if (!VaultSecurity.verify(context, currentPin)) report("الرمز الحالي غير صحيح")
                    else if (newPin.length < 6) report("الرمز الجديد يجب أن يتكون من 6 أحرف أو أرقام عربية على الأقل")
                    else {
                        VaultSecurity.setPin(context, newPin)
                        currentPin = ""; newPin = ""
                        report("تم تغيير رمز التطبيق")
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Ink)) { Text("تحديث رمز التطبيق") }

                Divider(color = Line)
                Text("النسخ الاحتياطي والاستعادة", style = MaterialTheme.typography.titleMedium, color = Ink)
                OutlinedTextField(
                    value = toArabicDigits(backupPin),
                    onValueChange = { value ->
                        val normalized = normalizeArabicDigits(value)
                        if (normalized.length <= 12 && isValidPinCharacters(normalized)) backupPin = normalized
                    },
                    label = { Text("رمز حماية النسخة (حروف أو أرقام عربية)") },
                    visualTransformation = if (showBackupPin) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showBackupPin = !showBackupPin }) {
                            Icon(if (showBackupPin) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "إظهار أو إخفاء رمز النسخة")
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    singleLine = true
                )
                Button(
                    onClick = {
                        if (backupPin.length >= 6 && VaultSecurity.verify(context, backupPin)) {
                            AppLockSignal.skipNextStop = true
                            exportLauncher.launch("hesabati-backup.hsb")
                        } else report("أدخل رمز التطبيق الحالي الصحيح لتصدير النسخة")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Ink)
                ) { Text("إنشاء نسخة مشفرة ومشاركتها") }
                OutlinedButton(
                    onClick = {
                        if (backupPin.length >= 6) {
                            AppLockSignal.skipNextStop = true
                            restoreLauncher.launch(arrayOf("*/*"))
                        } else report("أدخل رمز النسخة الاحتياطية أولاً")
                    }
                ) { Text("استعادة نسخة احتياطية") }
                Text("ملف النسخة مشفر. يلزم إدخال الرمز نفسه الذي استُخدم عند إنشائه.", color = Ink, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("إغلاق") } }
    )

    val restoreCandidate = pendingRestore
    if (restoreCandidate != null) {
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("تأكيد استعادة النسخة") },
            text = {
                Text("سيتم استبدال جميع الأقسام والحسابات والملاحظات الموجودة حالياً بمحتويات النسخة الاحتياطية. هل تريد المتابعة؟")
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                db.withTransaction {
                                    dao.clearAccounts()
                                    dao.clearApps()
                                    dao.clearNotes()
                                    dao.restoreApps(restoreCandidate.first)
                                    dao.restoreAccounts(restoreCandidate.second)
                                    dao.restoreNotes(restoreCandidate.third)
                                }
                            }
                            pendingRestore = null
                            report("تمت استعادة الأقسام والحسابات ودفتر الملاحظات بنجاح.")
                        } catch (e: Exception) {
                            pendingRestore = null
                            report("تعذرت الاستعادة: ${e.message ?: "خطأ أثناء حفظ البيانات"}")
                        }
                    }
                }) { Text("استبدال البيانات واستعادة النسخة") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("إلغاء") } }
        )
    }
}

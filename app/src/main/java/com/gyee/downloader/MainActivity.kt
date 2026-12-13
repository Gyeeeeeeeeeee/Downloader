package com.gyee.downloader

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sin
import kotlin.random.Random

val Paper = Color(0xFFFBF9F1)
val Ink = Color(0xFF3B2F2F)
val Red = Color(0xFFE4473B)
val Orange = Color(0xFFF28C28)
val Yellow = Color(0xFFF5C518)
val Green = Color(0xFF58A94B)
val Blue = Color(0xFF3B82C4)
val Purple = Color(0xFF8E5BB5)
val CrayonBox = listOf(Red, Orange, Yellow, Green, Blue, Purple)

class MainActivity : ComponentActivity() {
    private val shared = mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        take(intent)
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            runCatching { File(filesDir, "crash.txt").writeText(android.util.Log.getStackTraceString(e).take(4000)) }
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        setContent { App(shared) }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }
    private fun take(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val t = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
        Regex("https?://\\S+").find(t)?.let { shared.value = it.value }
    }
}

// ---------- gaya krayon ----------
fun Modifier.crayon(fill: Color, line: Color, seed: Int = 1, width: Float = 5f) = drawBehind {
    val r = Random(seed)
    fun wob(m: Float) = (r.nextFloat() - .5f) * m
    val w = size.width
    val h = size.height
    val p = Path().apply {
        moveTo(7f + wob(6f), 7f + wob(6f))
        lineTo(w / 2 + wob(8f), 5f + wob(6f)); lineTo(w - 7f + wob(6f), 7f + wob(6f))
        lineTo(w - 5f + wob(6f), h / 2 + wob(8f)); lineTo(w - 7f + wob(6f), h - 7f + wob(6f))
        lineTo(w / 2 + wob(8f), h - 5f + wob(6f)); lineTo(7f + wob(6f), h - 7f + wob(6f))
        lineTo(5f + wob(6f), h / 2 + wob(8f)); close()
    }
    drawPath(p, fill)
    clipPath(p) {
        var x = -h
        while (x < w) { drawLine(line.copy(alpha = .18f), Offset(x, h), Offset(x + h, 0f), 3f); x += 20f }
    }
    repeat(2) { i ->
        translate(i * 2f, i * -2f) {
            drawPath(p, line.copy(alpha = if (i == 0) 1f else .5f),
                style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun T(s: String, size: Int = 16, color: Color = Ink, bold: Boolean = false, hand: Boolean = false, modifier: Modifier = Modifier) =
    BasicText(s, modifier, style = TextStyle(
        color = color, fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontFamily = if (hand) FontFamily.Cursive else FontFamily.Default))

@Composable
fun CButton(text: String, color: Color, seed: Int, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Box(modifier.alpha(if (enabled) 1f else .45f).crayon(color.copy(alpha = .3f), color, seed)
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 15.dp),
        contentAlignment = Alignment.Center) { T(text, 20, Ink, true, true) }

@Composable
fun Chip(text: String, on: Boolean, color: Color, seed: Int, onClick: () -> Unit) =
    Box(Modifier.crayon(color.copy(alpha = if (on) .75f else .12f), color, seed)
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        T(text, 18, Ink, on, true)
    }

@Composable
fun Squiggle(color: Color) = Box(Modifier.fillMaxWidth().height(14.dp).drawBehind {
    val p = Path(); p.moveTo(0f, size.height / 2)
    var x = 0f
    while (x < size.width) { x += 8f; p.lineTo(x, size.height / 2 + sin(x / 14f) * 8f) }
    drawPath(p, color, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
})

// ---------- data ----------
data class Info(val title: String, val by: String, val thumb: String?, val sec: Int)

fun dur(s: Int) = if (s <= 0) "" else "%d:%02d".format(s / 60, s % 60)
fun loadHistory(c: Context) = c.getSharedPreferences("h", 0).getString("l", "")!!.split("\n").filter { it.isNotBlank() }
fun saveHistory(c: Context, l: List<String>) = c.getSharedPreferences("h", 0).edit().putString("l", l.joinToString("\n")).apply()

fun saveToDownloads(c: Context, f: File) {
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension) ?: "application/octet-stream"
    val v = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, f.name)
        put(MediaStore.Downloads.MIME_TYPE, mime)
        put(MediaStore.Downloads.RELATIVE_PATH, "Download/GyeeDownloader")
    }
    val u = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: error("MediaStore gagal")
    c.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
    f.delete()
}

const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"

fun httpGet(u: String, ua: String = UA): String {
    val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
    c.setRequestProperty("User-Agent", ua)
    c.connectTimeout = 15000; c.readTimeout = 20000
    return c.inputStream.bufferedReader().use { it.readText() }
}

const val DESK = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

// cadangan buat post FOTO TikTok: balikin daftar link gambar dipisah baris baru
fun tiktokPhotos(u: String): String? {
    runCatching {
        val h = httpGet(u, DESK).replace("\\u002F", "/").replace("\\u0026", "&")
        val l = Regex("\"imageURL\":\\{\"urlList\":\\[\"([^\"]+)\"").findAll(h).map { it.groupValues[1] }.distinct().toList()
        if (l.isNotEmpty()) return l.joinToString("\n")
    }
    runCatching {
        val j = org.json.JSONObject(httpGet("https://www.tikwm.com/api/?url=" + java.net.URLEncoder.encode(u, "UTF-8")))
        val a = j.getJSONObject("data").optJSONArray("images")
        if (a != null && a.length() > 0) return (0 until a.length()).joinToString("\n") { a.getString(it) }
    }
    return null
}

// cadangan buat Pinterest: ambil link GIF/MP4/gambar asli dari halaman pin
fun pinMedia(u: String): String? {
    val h = httpGet(u).replace("\\u002F", "/").replace("\\/", "/")
    for (ext in listOf("gif", "mp4")) {
        Regex("https://[a-z0-9.]*pinimg\\.com/[^\"'\\\\ <>]+\\.$ext").find(h)?.let { return it.value }
    }
    return Regex("property=\"og:image\" content=\"([^\"]+)\"").find(h)?.groupValues?.get(1)
}

fun fetchFile(u: String, out: File, onProgress: (Float) -> Unit) {
    val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
    c.setRequestProperty("User-Agent", UA)
    val total = c.contentLengthLong
    c.inputStream.use { i ->
        out.outputStream().use { o ->
            val b = ByteArray(8192); var n: Int; var done = 0L
            while (i.read(b).also { n = it } >= 0) {
                o.write(b, 0, n); done += n
                if (total > 0) onProgress(done.toFloat() / total)
            }
        }
    }
}

// ---------- layar ----------
@Composable
fun App(shared: MutableState<String?>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    var ready by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    var url by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<Info?>(null) }
    var busy by remember { mutableStateOf(false) }
    var audio by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(720) }
    var progress by remember { mutableStateOf(-1f) }
    var msg by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }
    var direct by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(loadHistory(ctx)) }
    val pid = "dl"

    fun fetch() {
        if (!url.startsWith("http")) { msg = "Tempel link yang bener dulu ya"; err = true; return }
        busy = true; info = null; direct = null; progress = -1f; err = false; msg = "Lagi nyari videonya..."
        scope.launch {
            try {
                val i = withContext(Dispatchers.IO) { YoutubeDL.getInstance().getInfo(url) }
                info = Info(i.title ?: "Tanpa judul", i.uploader ?: "", i.thumbnail, i.duration ?: 0)
                msg = ""
            } catch (ex: Throwable) {
                val tt = url.contains("tiktok")
                val m = withContext(Dispatchers.IO) {
                    runCatching {
                        if (tt) tiktokPhotos(url)
                        else if (url.contains("pin.it") || url.contains("pinterest")) pinMedia(url)
                        else null
                    }.getOrNull()
                }
                if (m != null) {
                    direct = m
                    info = Info(
                        if (tt) "Foto TikTok (${m.split("\n").size} gambar)" else "Pinterest ${m.substringBefore('?').substringAfterLast('.').uppercase()}",
                        "", if (m.endsWith(".mp4")) null else m.substringBefore("\n"), 0)
                    msg = ""
                } else {
                    msg = "Gagal: " + (ex.message?.lines()?.lastOrNull { it.isNotBlank() }?.take(180) ?: "tidak diketahui")
                    err = true
                }
            }
            busy = false
        }
    }

    fun download() {
        val inf = info ?: return
        busy = true; cancelled = false; progress = 0f; err = false; msg = "Mulai download..."
        scope.launch {
            val dir = File(ctx.getExternalFilesDir(null), "tmp").apply { deleteRecursively(); mkdirs() }
            try {
                withContext(Dispatchers.IO) {
                    val d = direct
                    if (d != null) {
                        val us = d.split("\n")
                        us.forEachIndexed { i, link ->
                            var ext = link.substringBefore('?').substringAfterLast('.')
                            if (ext.isEmpty() || ext.length > 4) ext = "jpg"
                            fetchFile(link, File(dir, "foto_%02d_${System.currentTimeMillis()}.$ext".format(i + 1))) {
                                progress = (i + it) / us.size; msg = "Gambar ${i + 1}/${us.size}"
                            }
                        }
                        return@withContext
                    }
                    val r = YoutubeDLRequest(url)
                    r.addOption("-o", "${dir.absolutePath}/%(title).80B.%(ext)s")
                    r.addOption("--no-playlist")
                    r.addOption("--restrict-filenames")
                    if (audio) {
                        r.addOption("-x"); r.addOption("--audio-format", "mp3"); r.addOption("--audio-quality", "0")
                    } else {
                        r.addOption("-f", "bv*[height<=$quality]+ba/b[height<=$quality]/b")
                        r.addOption("--merge-output-format", "mp4")
                    }
                    YoutubeDL.getInstance().execute(r, pid) { p, eta, _ ->
                        if (p >= 0) {
                            progress = p / 100f
                            msg = "${p.toInt()}%  •  sisa %d:%02d".format(eta / 60, eta % 60)
                        }
                    }
                }
                val ok = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }.orEmpty()
                val fs = if (direct != null) ok.sortedBy { it.name } else listOfNotNull(ok.maxByOrNull { it.lastModified() })
                if (fs.isEmpty()) error("File nggak ketemu")
                withContext(Dispatchers.IO) { fs.forEach { saveToDownloads(ctx, it) } }
                val tag = if (direct != null) "FOTO" else if (audio) "MP3" else "${quality}p"
                val date = SimpleDateFormat("dd MMM, HH:mm", Locale("id")).format(Date())
                val title = inf.title.replace("|", " ").replace("\n", " ")
                history = (listOf("$tag|$title|$date") + history).take(50)
                saveHistory(ctx, history)
                progress = 1f; msg = "Beres! Tersimpan di Download/GyeeDownloader"
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                progress = -1f
                err = !cancelled
                msg = if (cancelled) "Dibatalin." else "Download gagal. Coba kualitas atau link lain."
            }
            busy = false
        }
    }

    fun updateEngine() {
        tab = 0; busy = true; err = false; msg = "Ngecek update mesin download..."
        scope.launch {
            try {
                val st = withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().updateYoutubeDL(ctx.applicationContext, YoutubeDL.UpdateChannel.STABLE)
                }
                msg = if (st.toString().contains("ALREADY")) "Mesin download udah versi terbaru."
                else "Mesin download berhasil diupdate! Coba link yang tadi error."
            } catch (ex: Throwable) {
                msg = "Gagal update: " + (ex.message?.take(120) ?: "cek koneksi internet")
                err = true
            }
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        val fail = withContext(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(ctx.applicationContext)
                FFmpeg.getInstance().init(ctx.applicationContext)
                null
            } catch (ex: Throwable) { ex.message ?: "error" }
        }
        if (fail == null) ready = true else { msg = "Mesin gagal nyala: $fail"; err = true }
        clip.getText()?.text?.trim()?.let { if (url.isEmpty() && it.startsWith("http")) url = it }
        val cf = File(ctx.filesDir, "crash.txt")
        if (cf.exists()) {
            msg = "App tadi crash:\n" + cf.readLines().filter { it.isNotBlank() }.take(7).joinToString("\n") { it.trim().take(110) }
            err = true
            cf.delete()
        }
    }
    LaunchedEffect(shared.value, ready) {
        val s = shared.value
        if (s != null && ready) { url = s; tab = 0; shared.value = null; fetch() }
    }

    Box(Modifier.fillMaxSize().background(Paper).drawBehind {
        var y = 40.dp.toPx()
        while (y < size.height) { drawLine(Color(0xFFBFD9EE), Offset(0f, y), Offset(size.width, y), 2f); y += 32.dp.toPx() }
        drawLine(Color(0x88E4473B), Offset(36.dp.toPx(), 0f), Offset(36.dp.toPx(), size.height), 3f)
    }) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            BasicText(buildAnnotatedString {
                "Gyee Downloader".forEachIndexed { i, c -> withStyle(SpanStyle(color = CrayonBox[i % 6])) { append(c) } }
            }, style = TextStyle(fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold, fontSize = 40.sp))
            Squiggle(Red)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("Unduh", tab == 0, Blue, 11) { tab = 0 }
                Chip("Riwayat (${history.size})", tab == 1, Orange, 12) { tab = 1 }
                Chip("Update", false, Green, 13) { if (ready && !busy) updateEngine() }
            }
            Spacer(Modifier.height(14.dp))

            if (tab == 0) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).crayon(Color.White, Ink, 3).padding(14.dp)) {
                        BasicTextField(url, { url = it }, singleLine = true,
                            textStyle = TextStyle(color = Ink, fontSize = 17.sp),
                            decorationBox = { inner ->
                                if (url.isEmpty()) T("Tempel link di sini", 17, Ink.copy(alpha = .4f))
                                inner()
                            })
                    }
                    Chip("Tempel", false, Yellow, 4) { clip.getText()?.text?.trim()?.let { url = it } }
                }
                CButton(if (ready) "Cari video" else "Nyiapin pensil warna...", Green, 5, Modifier.fillMaxWidth(), ready && !busy) { fetch() }
                if (msg.isNotEmpty()) T(msg, 17, if (err) Red else Ink, hand = true)

                info?.let { inf ->
                    Column(Modifier.fillMaxWidth().crayon(Color.White, Blue, 6).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsyncImage(inf.thumb, null, Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
                        T(inf.title, 19, Ink, true)
                        T(listOf(inf.by, dur(inf.sec)).filter { it.isNotEmpty() }.joinToString("  •  "), 15, Ink.copy(alpha = .7f))
                    }
                    T("Mau simpan sebagai?", 20, Ink, true, true)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Chip("Video MP4", !audio, Red, 7) { audio = false }
                        Chip("Audio MP3", audio, Purple, 8) { audio = true }
                    }
                    if (!audio) {
                        T("Kualitas", 18, Ink, true, true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(360, 480, 720, 1080).forEachIndexed { i, q -> Chip("${q}p", quality == q, CrayonBox[i + 1], 20 + i) { quality = q } }
                        }
                    }
                    if (progress >= 0f) Box(Modifier.fillMaxWidth().height(26.dp).drawBehind {
                        drawRect(Green.copy(alpha = .65f), Offset(6f, 6f), Size((size.width - 12f) * progress.coerceIn(0f, 1f), size.height - 12f))
                    }.crayon(Color.Transparent, Ink, 9))
                    if (busy && progress >= 0f)
                        CButton("Batal", Red, 10, Modifier.fillMaxWidth()) { cancelled = true; YoutubeDL.getInstance().destroyProcessById(pid) }
                    else
                        CButton(if (audio) "Download MP3" else "Download ${quality}p", Red, 10, Modifier.fillMaxWidth(), !busy) { download() }
                }
                Spacer(Modifier.height(24.dp))
            } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (history.isEmpty()) T("Belum ada gambar... eh, unduhan. Yuk mulai dari tab Unduh!", 20, Ink, hand = true)
                history.forEachIndexed { i, h ->
                    val p = h.split("|", limit = 3)
                    val c = CrayonBox[i % 6]
                    Row(Modifier.fillMaxWidth().crayon(Color.White, c, 30 + i).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.crayon(c.copy(alpha = .5f), c, 60 + i).padding(horizontal = 10.dp, vertical = 6.dp)) { T(p[0], 15, Ink, true) }
                        Column(Modifier.weight(1f)) {
                            T(p.getOrElse(1) { "" }, 16, Ink, true)
                            T(p.getOrElse(2) { "" }, 13, Ink.copy(alpha = .6f))
                        }
                    }
                }
                if (history.isNotEmpty()) CButton("Hapus semua riwayat", Orange, 40, Modifier.fillMaxWidth()) { history = emptyList(); saveHistory(ctx, history) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

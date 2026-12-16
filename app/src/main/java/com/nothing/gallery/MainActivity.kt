package com.nothing.gallery

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ───────────────────────────── Activity ─────────────────────────────

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                App()
            }
        }
    }
}

// ───────────────────────────── Data ─────────────────────────────

data class Photo(val id: Long, val uri: Uri, val album: String, val date: Long)

enum class Section(val label: String) {
    ALL("Все"),
    ALBUMS("Альбомы"),
    FAV("Избранное")
}

fun loadPhotos(ctx: Context): List<Photo> {
    val out = ArrayList<Photo>()
    val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val proj = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Images.Media.DATE_TAKEN,
        MediaStore.Images.Media.DATE_ADDED
    )
    ctx.contentResolver.query(base, proj, null, null, null)?.use { c ->
        val iId = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val iBucket = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
        val iTaken = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
        val iAdded = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
        while (c.moveToNext()) {
            val id = c.getLong(iId)
            val taken = c.getLong(iTaken)
            val added = c.getLong(iAdded)
            out.add(
                Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    album = c.getString(iBucket) ?: "Без альбома",
                    date = if (taken > 0) taken else added * 1000
                )
            )
        }
    }
    return out.sortedByDescending { it.date }
}

// ───────────────────────────── App ─────────────────────────────

@Composable
fun App() {
    val ctx = LocalContext.current
    val perm = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    fun hasPerm() = ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(hasPerm()) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }

    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val owner = ctx as ComponentActivity
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                granted = hasPerm()
                tick++
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    var photos by remember { mutableStateOf<List<Photo>>(emptyList()) }
    LaunchedEffect(granted, tick) {
        if (granted) photos = withContext(Dispatchers.IO) { loadPhotos(ctx) }
    }

    val prefs = remember { ctx.getSharedPreferences("gallery", Context.MODE_PRIVATE) }
    var favs by remember {
        mutableStateOf(prefs.getStringSet("fav", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet())
    }
    fun toggleFav(id: Long) {
        favs = if (id in favs) favs - id else favs + id
        prefs.edit().putStringSet("fav", favs.map { it.toString() }.toSet()).apply()
    }

    var section by rememberSaveable { mutableStateOf(Section.ALL) }
    var album by rememberSaveable { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<Pair<List<Photo>, Int>?>(null) }

    BackHandler(enabled = album != null && viewer == null) { album = null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!granted) {
            PermissionScreen(
                denied = asked,
                onAllow = { launcher.launch(perm) },
                onSettings = {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    )
                }
            )
        } else {
            val albums = remember(photos) {
                photos.groupBy { it.album }.toList().sortedByDescending { it.second.size }
            }
            val favPhotos = remember(photos, favs) { photos.filter { it.id in favs } }

            val current = album
            when {
                current != null -> {
                    val list = albums.firstOrNull { it.first == current }?.second ?: emptyList()
                    PhotoGrid(
                        photos = list,
                        favs = favs,
                        emptyText = "В альбоме нет фото",
                        top = { Header("← $current", list.size, "ФОТО В АЛЬБОМЕ") { album = null } },
                        onOpen = { viewer = list to it }
                    )
                }
                section == Section.ALL -> PhotoGrid(
                    photos = photos,
                    favs = favs,
                    emptyText = "Фото не найдены",
                    top = { Header("Галерея", photos.size, "ВСЕГО ФОТО") },
                    onOpen = { viewer = photos to it }
                )
                section == Section.ALBUMS -> Bubbles(
                    albums = albums,
                    top = { Header("Альбомы", albums.size, "АЛЬБОМОВ") },
                    onOpen = { album = it }
                )
                else -> PhotoGrid(
                    photos = favPhotos,
                    favs = favs,
                    emptyText = "Откройте фото и нажмите «В избранное»",
                    top = { Header("Избранное", favPhotos.size, "В ИЗБРАННОМ") },
                    onOpen = { viewer = favPhotos to it }
                )
            }

            BottomBar(
                section = section,
                onSection = { section = it; album = null },
                onPlus = {
                    runCatching { ctx.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            viewer?.let { (list, start) ->
                if (list.isNotEmpty()) {
                    Viewer(
                        photos = list,
                        start = start.coerceIn(0, list.size - 1),
                        favs = favs,
                        onFav = { toggleFav(it) },
                        onClose = { viewer = null }
                    )
                }
            }
        }
    }
}

// ───────────────────────────── Typography helpers ─────────────────────────────

@Composable
fun Mono(text: String, size: Int = 12, color: Color = Color.White, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = size.sp,
        fontFamily = FontFamily.Monospace,
        letterSpacing = 1.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun OutlinePill(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    var m = modifier.clip(CircleShape).border(1.5.dp, Color.White, CircleShape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(
        modifier = m.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

// ───────────────────────────── Dot matrix number ─────────────────────────────

private val DOT_FONT: Map<Char, List<String>> = mapOf(
    '0' to listOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
    '1' to listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
    '2' to listOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
    '3' to listOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
    '4' to listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
    '5' to listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
    '6' to listOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
    '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
    '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
    '9' to listOf("01110", "10001", "10001", "01111", "00001", "00010", "01100")
)

@Composable
fun DotNumber(value: Int, modifier: Modifier = Modifier) {
    val s = value.coerceAtLeast(0).toString().padStart(4, '0')
    val firstSig = s.indexOfFirst { it != '0' }.let { if (it < 0) s.length - 1 else it }
    val n = s.length
    val cols = n * 6 - 1
    Canvas(modifier.fillMaxWidth().aspectRatio(cols / 7f)) {
        val cell = size.width / cols
        for (i in 0 until n) {
            val glyph = DOT_FONT[s[i]] ?: continue
            val dim = i < firstSig
            for (row in 0 until 7) {
                for (col in 0 until 5) {
                    val on = glyph[row][col] == '1'
                    val color = when {
                        on && !dim -> Color.White
                        on -> Color.White.copy(alpha = 0.16f)
                        else -> Color.White.copy(alpha = 0.10f)
                    }
                    drawCircle(
                        color = color,
                        radius = cell * 0.36f,
                        center = Offset((i * 6 + col + 0.5f) * cell, (row + 0.5f) * cell)
                    )
                }
            }
        }
    }
}

// ───────────────────────────── Header ─────────────────────────────

@Composable
fun Header(pill: String, number: Int, right: String, onPill: (() -> Unit)? = null) {
    val today = remember {
        SimpleDateFormat("EEE, d MMMM", Locale.forLanguageTag("ru")).format(Date()).uppercase()
    }
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            OutlinePill(onClick = onPill) {
                Box(Modifier.size(6.dp).background(Color.White, CircleShape))
                Spacer(Modifier.width(8.dp))
                Mono(pill, 13, modifier = Modifier.weight(1f, fill = false))
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Mono(today, 11, Color.Gray)
            Mono(right, 11, Color.Gray)
        }
        Spacer(Modifier.height(10.dp))
        DotNumber(number)
        Spacer(Modifier.height(16.dp))
    }
}

// ───────────────────────────── Photo grid ─────────────────────────────

@Composable
fun PhotoGrid(
    photos: List<Photo>,
    favs: Set<Long>,
    emptyText: String,
    top: @Composable () -> Unit,
    onOpen: (Int) -> Unit
) {
    val groups = remember(photos) {
        val keyFmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        photos.withIndex().groupBy { keyFmt.format(Date(it.value.date)) }.toList()
    }
    val labelFmt = remember { SimpleDateFormat("EEE, d MMMM", Locale.forLanguageTag("ru")) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 130.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item(key = "top", span = { GridItemSpan(maxLineSpan) }) { top() }

        if (photos.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    Text(emptyText, color = Color.Gray, fontSize = 14.sp, textAlign = TextAlign.Center)
                }
            }
        }

        groups.forEach { (dayKey, list) ->
            item(key = "h$dayKey", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Mono(labelFmt.format(Date(list.first().value.date)).uppercase(), 11, Color.Gray)
                    Mono("${list.size}", 11, Color.Gray)
                }
            }
            items(list, key = { it.value.id }) { iv ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                        .clickable { onOpen(iv.index) }
                ) {
                    AsyncImage(
                        model = iv.value.uri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (iv.value.id in favs) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(8.dp)
                                .background(Color.White, CircleShape)
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Album bubbles ─────────────────────────────

class Bub(val x: Float, val y: Float, val r: Float)
class Packed(val items: List<Bub>, val height: Float)

fun packBubbles(counts: List<Int>, w: Float): Packed {
    if (counts.isEmpty()) return Packed(emptyList(), 0f)
    val maxC = counts.max().coerceAtLeast(1)
    val maxR = w * 0.24f
    val minR = w * 0.11f
    val gap = w * 0.012f
    val order = counts.indices.sortedByDescending { counts[it] }
    val raw = arrayOfNulls<Bub>(counts.size)
    val done = ArrayList<Bub>()

    for (i in order) {
        val r = minR + (maxR - minR) * sqrt(counts[i].toFloat() / maxC)
        var found: Bub? = null
        var d = 0f
        while (found == null) {
            var a = 0
            while (a < 360 && found == null) {
                val rad = Math.toRadians(a.toDouble())
                val x = (w / 2 + d * cos(rad)).toFloat()
                val y = (d * sin(rad)).toFloat()
                val inside = x - r >= 0f && x + r <= w
                if (inside && done.none { hypot(it.x - x, it.y - y) < it.r + r + gap }) {
                    found = Bub(x, y, r)
                }
                a += 15
            }
            d += 6f
        }
        raw[i] = found
        done.add(found!!)
    }

    val top = done.minOf { it.y - it.r }
    val bottom = done.maxOf { it.y + it.r }
    val shifted = raw.map { Bub(it!!.x, it.y - top, it.r) }
    return Packed(shifted, bottom - top)
}

@Composable
fun Bubbles(
    albums: List<Pair<String, List<Photo>>>,
    top: @Composable () -> Unit,
    onOpen: (String) -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.padding(horizontal = 16.dp)) { top() }

        if (albums.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                Text("Альбомов пока нет", color = Color.Gray, fontSize = 14.sp)
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val density = LocalDensity.current
            val wPx = with(density) { maxWidth.toPx() }
            val packed = remember(albums, wPx) { packBubbles(albums.map { it.second.size }, wPx) }
            Box(Modifier.fillMaxWidth().height(with(density) { packed.height.toDp() })) {
                albums.forEachIndexed { i, entry ->
                    val b = packed.items[i]
                    Box(
                        Modifier
                            .offset { IntOffset((b.x - b.r).roundToInt(), (b.y - b.r).roundToInt()) }
                            .size(with(density) { (b.r * 2).toDp() })
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { onOpen(entry.first) },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                entry.first,
                                color = Color.Black,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                            Mono("${entry.second.size}", 11, Color(0xFF555555))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(130.dp))
    }
}

// ───────────────────────────── Bottom bar ─────────────────────────────

@Composable
fun BottomBar(
    section: Section,
    onSection: (Section) -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier
                .weight(1f)
                .height(56.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.92f))
                .border(1.5.dp, Color.White, CircleShape)
                .padding(5.dp)
        ) {
            Section.values().forEach { s ->
                val sel = s == section
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(if (sel) Color.White else Color.Transparent)
                        .clickable { onSection(s) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        s.label,
                        color = if (sel) Color.Black else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.92f))
                .border(1.5.dp, Color.White, CircleShape)
                .clickable(onClick = onPlus),
            contentAlignment = Alignment.Center
        ) {
            Text("+", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Light)
        }
    }
}

// ───────────────────────────── Fullscreen viewer ─────────────────────────────

@Composable
fun Viewer(
    photos: List<Photo>,
    start: Int,
    favs: Set<Long>,
    onFav: (Long) -> Unit,
    onClose: () -> Unit
) {
    val pager = rememberPagerState(initialPage = start) { photos.size }
    BackHandler(onBack = onClose)
    val dateFmt = remember { SimpleDateFormat("d MMMM yyyy, HH:mm", Locale.forLanguageTag("ru")) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 12.dp
        ) { p ->
            AsyncImage(
                model = photos[p].uri,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        val cur = photos[pager.currentPage.coerceIn(0, photos.size - 1)]
        val isFav = cur.id in favs

        Row(
            Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinePill(
                modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape),
                onClick = onClose
            ) { Text("Закрыть", color = Color.White, fontSize = 13.sp) }

            Mono("${pager.currentPage + 1} / ${photos.size}", 12)

            OutlinePill(
                modifier = Modifier.background(
                    if (isFav) Color.White else Color.Black.copy(alpha = 0.6f),
                    CircleShape
                ),
                onClick = { onFav(cur.id) }
            ) {
                Text(
                    if (isFav) "В избранном" else "В избранное",
                    color = if (isFav) Color.Black else Color.White,
                    fontSize = 13.sp
                )
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
            OutlinePill(modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape)) {
                Mono(dateFmt.format(Date(cur.date)), 12)
            }
        }
    }
}

// ───────────────────────────── Permission screen ─────────────────────────────

@Composable
fun PermissionScreen(denied: Boolean, onAllow: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DotNumber(0)
        Spacer(Modifier.height(28.dp))
        Text(
            "Нужен доступ к фото",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Галерея показывает только фото с устройства и ничего не отправляет в интернет.",
            color = Color.Gray,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        Box(
            Modifier
                .clip(CircleShape)
                .background(Color.White)
                .clickable(onClick = onAllow)
                .padding(horizontal = 28.dp, vertical = 14.dp)
        ) {
            Text("Разрешить доступ", color = Color.Black, fontWeight = FontWeight.Medium)
        }
        if (denied) {
            Spacer(Modifier.height(12.dp))
            OutlinePill(onClick = onSettings) {
                Text("Открыть настройки", color = Color.White, fontSize = 14.sp)
            }
        }
    }
}

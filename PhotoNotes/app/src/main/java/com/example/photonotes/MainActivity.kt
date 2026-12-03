package com.example.photonotes

import android.content.*
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import coil.compose.AsyncImage
import org.json.*
import java.io.File
import java.util.UUID

data class Note(val id: String, val text: String, val image: String, val labels: List<String>, val deletedAt: Long?, val created: Long)

object Store {
    lateinit var f: File
    val notes = mutableStateListOf<Note>()
    fun init(c: Context) {
        f = File(c.filesDir, "notes.json")
        if (f.exists()) {
            val a = JSONArray(f.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i); val l = o.getJSONArray("labels")
                notes.add(Note(o.getString("id"), o.getString("text"), o.getString("image"),
                    List(l.length()) { l.getString(it) }, if (o.has("del")) o.getLong("del") else null, o.getLong("created")))
            }
        }
        val lim = System.currentTimeMillis() - 20L * 86400000
        notes.removeAll { it.deletedAt != null && it.deletedAt < lim }
        save()
    }
    fun save() {
        val a = JSONArray()
        notes.forEach { n ->
            val o = JSONObject().put("id", n.id).put("text", n.text).put("image", n.image)
                .put("labels", JSONArray(n.labels)).put("created", n.created)
            n.deletedAt?.let { o.put("del", it) }; a.put(o)
        }
        f.writeText(a.toString())
    }
    fun trash(ids: Collection<String>) {
        ids.forEach { id -> val i = notes.indexOfFirst { it.id == id }; if (i >= 0) notes[i] = notes[i].copy(deletedAt = System.currentTimeMillis()) }
        save()
    }
    fun restore(id: String) { val i = notes.indexOfFirst { it.id == id }; if (i >= 0) notes[i] = notes[i].copy(deletedAt = null); save() }
    fun purge(id: String) { notes.removeAll { it.id == id }; save() }
}

class MainActivity : AppCompatActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Store.init(this)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF5B5BD6))) { App() } }
    }
}

fun title(n: Note, fallback: String) = n.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(60) ?: fallback

@Composable fun App() {
    var screen by rememberSaveable { mutableStateOf("home") }
    when {
        screen == "home" -> Home { screen = it }
        screen == "trash" -> TrashScreen { screen = "home" }
        else -> Editor(screen.removePrefix("edit:")) { screen = "home" }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable fun Home(go: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    var label by remember { mutableStateOf<String?>(null) }
    val sel = remember { mutableStateListOf<String>() }
    val active = Store.notes.filter { it.deletedAt == null }
    val all = active.flatMap { it.labels }.distinct()
    val shown = active.filter { n ->
        (label == null || label in n.labels) &&
        (q.isBlank() || n.text.contains(q, true) || n.labels.any { it.contains(q, true) })
    }
    BackHandler(sel.isNotEmpty()) { sel.clear() }
    Scaffold(
        topBar = {
            if (sel.isEmpty()) TopAppBar(title = { Text(stringResource(R.string.app_name)) }, actions = {
                TextButton({
                    val loc = if (AppCompatDelegate.getApplicationLocales().toLanguageTags().startsWith("bn")) "en" else "bn"
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(loc))
                }) { Text("বাং / EN") }
                IconButton({ go("trash") }) { Icon(Icons.Default.Delete, stringResource(R.string.trash)) }
            }) else TopAppBar(
                navigationIcon = { IconButton({ sel.clear() }) { Icon(Icons.Default.Close, null) } },
                title = { Text("${sel.size} ${stringResource(R.string.selected)}") },
                actions = { IconButton({ Store.trash(sel.toList()); sel.clear() }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) } })
        },
        floatingActionButton = { FloatingActionButton({ go("edit:new") }) { Icon(Icons.Default.Add, null) } }
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp)) {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
                placeholder = { Text(stringResource(R.string.search)) }, leadingIcon = { Icon(Icons.Default.Search, null) })
            LazyRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(label == null, { label = null }, { Text(stringResource(R.string.all)) }) }
                items(all) { l -> FilterChip(label == l, { label = if (label == l) null else l }, { Text(l) }) }
            }
            if (shown.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text(stringResource(R.string.empty)) }
            LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(shown, key = { it.id }) { n ->
                    val picked = n.id in sel
                    Card(Modifier.combinedClickable(
                        onClick = { if (sel.isNotEmpty()) { if (picked) sel.remove(n.id) else sel.add(n.id) } else go("edit:${n.id}") },
                        onLongClick = { if (picked) sel.remove(n.id) else sel.add(n.id) }),
                        shape = RoundedCornerShape(18.dp),
                        border = if (picked) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null) {
                        Box {
                            AsyncImage(File(n.image), null, Modifier.fillMaxWidth().aspectRatio(1f), contentScale = ContentScale.Crop)
                            if (picked) Icon(Icons.Default.Check, null, Modifier.align(Alignment.TopEnd).padding(8.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(title(n, stringResource(R.string.no_title)), Modifier.padding(10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Editor(id: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val old = Store.notes.find { it.id == id }
    var text by remember { mutableStateOf(old?.text ?: "") }
    var labels by remember { mutableStateOf(old?.labels?.joinToString(", ") ?: "") }
    var img by remember { mutableStateOf(old?.image ?: "") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) {
            val d = File(ctx.filesDir, "${UUID.randomUUID()}.img")
            ctx.contentResolver.openInputStream(u)?.use { i -> d.outputStream().use { i.copyTo(it) } }
            img = d.path
        }
    }
    fun saveNote() {
        if (text.isBlank() && img.isEmpty()) return
        val n = Note(old?.id ?: UUID.randomUUID().toString(), text, img,
            labels.split(",", "،").map { it.trim() }.filter { it.isNotEmpty() }, null, old?.created ?: System.currentTimeMillis())
        val i = Store.notes.indexOfFirst { it.id == n.id }
        if (i >= 0) Store.notes[i] = n else Store.notes.add(0, n)
        Store.save()
    }
    BackHandler { saveNote(); back() }
    Scaffold(topBar = {
        TopAppBar(title = {}, navigationIcon = { IconButton({ saveNote(); back() }) { Icon(Icons.Default.ArrowBack, null) } }, actions = {
            TextButton({
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("note", text))
                Toast.makeText(ctx, ctx.getString(R.string.copied), Toast.LENGTH_SHORT).show()
            }) { Text(stringResource(R.string.copy)) }
            if (old != null) IconButton({ Store.trash(listOf(old.id)); back() }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                contentAlignment = Alignment.Center) {
                if (img.isEmpty()) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceVariant) {}; Text(stringResource(R.string.add_photo)) }
                else AsyncImage(File(img), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            OutlinedTextField(labels, { labels = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.labels)) }, singleLine = true)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 200.dp), placeholder = { Text(stringResource(R.string.note_hint)) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun TrashScreen(back: () -> Unit) {
    BackHandler { back() }
    val items = Store.notes.filter { it.deletedAt != null }
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.trash)) }, navigationIcon = { IconButton(back) { Icon(Icons.Default.ArrowBack, null) } }) }) { pad ->
        Column(Modifier.padding(pad).padding(12.dp)) {
            Text(stringResource(R.string.trash_info), style = MaterialTheme.typography.bodySmall)
            if (items.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text(stringResource(R.string.empty)) }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 8.dp)) {
                items(items, key = { it.id }) { n ->
                    val left = 20 - ((System.currentTimeMillis() - n.deletedAt!!) / 86400000).toInt()
                    Card { Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(File(n.image), null, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(title(n, stringResource(R.string.no_title)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$left d", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton({ Store.restore(n.id) }) { Text(stringResource(R.string.restore)) }
                        IconButton({ Store.purge(n.id) }) { Icon(Icons.Default.Close, stringResource(R.string.delete_forever)) }
                    } }
                }
            }
        }
    }
}

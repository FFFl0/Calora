package com.calora.app.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import com.calora.app.CaloraApp
import com.calora.app.data.db.Meal
import com.calora.app.data.repo.FoodRepository
import com.calora.app.domain.mealFor
import com.calora.app.domain.title
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.CaloraSheet
import com.calora.app.ui.components.EmptyState
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineLoader
import com.calora.app.ui.components.Measure
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.CaloraPalette
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val Night = Color(0xFF131410)
private val PaperOnNight = CaloraPalette.Milk

@Composable
fun ScanScreen(nav: NavHostController, date: LocalDate, meal: Meal?, initialMode: String) {
    val context = LocalContext.current
    val container = (context.applicationContext as CaloraApp).container
    val uid = LocalUserId.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var barcodeMode by remember { mutableStateOf(initialMode == "barcode") }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    var selMeal by remember { mutableStateOf(meal ?: mealFor()) }
    val controller = remember { CameraController() }
    var torch by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(true) }
    var lookup by remember { mutableStateOf<FoodRepository.BarcodeResult?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    // Photo analysis is a Premium feature (Claude); null while settings load.
    var photoAccess by remember { mutableStateOf<PhotoAccess?>(null) }
    LaunchedEffect(uid) {
        // Live, so returning from the Premium or API-key screen unlocks photo mode at once.
        container.settings.settings(uid).collect { s ->
            photoAccess = when { !s.premium -> PhotoAccess.NO_PREMIUM; s.aiApiKey.isBlank() -> PhotoAccess.NO_KEY; else -> PhotoAccess.OK }
        }
    }
    val photoLocked = !barcodeMode && photoAccess != PhotoAccess.OK

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            // Copy into app storage so the diary keeps the photo after the picker grant expires.
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val f = newMealPhotoFile(context)
                    context.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
                    f
                }.getOrNull()
            }
            if (file == null) snackbar.showSnackbar("Не удалось открыть изображение")
            else nav.navigate(Routes.review(Uri.fromFile(file).toString(), date, selMeal)) { popUpTo(Routes.SCAN) { inclusive = true } }
        }
    }

    fun onCode(code: String) {
        busy = true
        scope.launch {
            val r = container.foods.lookupBarcode(code, uid)
            busy = false
            if (r is FoodRepository.BarcodeResult.Found) {
                nav.navigate(Routes.food(r.food.id, date, selMeal)) { popUpTo(Routes.SCAN) { inclusive = true } }
            } else lookup = r
        }
    }

    Box(Modifier.fillMaxSize().background(Night)) {
        if (!granted) {
            PermissionPane(asked, onAsk = { permission.launch(Manifest.permission.CAMERA) }, onGallery = if (photoAccess == PhotoAccess.OK) ({
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) else null, onClose = { nav.popBackStack() })
            return@Box
        }
        CameraPreview(
            Modifier.fillMaxSize(), controller, barcodeMode, scanning && lookup == null && !busy,
            onBarcode = ::onCode, onError = { cameraError = it },
        )
        Viewfinder(barcodeMode, busy)
        if (photoLocked && photoAccess != null) PhotoLockedPane(
            photoAccess!!,
            onUnlock = { nav.navigate(if (photoAccess == PhotoAccess.NO_PREMIUM) Routes.PREMIUM else Routes.AI_KEY) },
            onBarcode = { barcodeMode = true; scanning = true },
        )

        // Top controls
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CaloraIconButton(CaloraIcons.Close, "Закрыть", { nav.popBackStack() }, tint = PaperOnNight)
                Spacer(Modifier.weight(1f))
                Kicker(if (barcodeMode) "Штрихкод" else "Фото блюда", color = PaperOnNight)
                Spacer(Modifier.weight(1f))
                CaloraIconButton(CaloraIcons.Flash, if (torch) "Выключить фонарик" else "Включить фонарик", {
                    torch = !torch; controller.setTorch(torch)
                }, tint = if (torch) Calora.colors.tomato else PaperOnNight)
            }
            // meal chips on dark
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Meal.entries.forEach { m ->
                    val sel = m == selMeal
                    Box(
                        Modifier.weight(1f).background(if (sel) PaperOnNight else Color.White.copy(alpha = 0.12f), Corners.control)
                            .clickable(role = Role.Tab) { selMeal = m }.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(m.title.uppercase(), style = Calora.type.label, color = if (sel) Night else PaperOnNight, maxLines = 1) }
                }
            }
        }

        // Bottom controls
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            cameraError?.let { Text(it, style = Calora.type.small, color = Calora.colors.tomato, modifier = Modifier.padding(8.dp)) }
            if (barcodeMode) Text(
                "Наведите камеру на штрихкод — он считается автоматически",
                style = Calora.type.small, color = PaperOnNight.copy(alpha = 0.8f), textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 40.dp),
            ) else {
                val tilt = rememberTiltDegrees()
                val level = tilt != null && tilt <= 20f
                Text(
                    when {
                        tilt == null -> "Снимите тарелку сверху, целиком и при хорошем свете"
                        level -> "Отлично: камера смотрит сверху. Тарелка — целиком в круге"
                        else -> "Поднимите телефон над тарелкой и держите ровно · наклон ${tilt.toInt()}°"
                    },
                    style = Calora.type.small, color = if (tilt != null && !level) Calora.colors.tomato else PaperOnNight.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 40.dp),
                )
                Text("Рядом с тарелкой можно положить вилку или ложку — по ним проще оценить размер порции",
                    style = Calora.type.label, color = PaperOnNight.copy(alpha = 0.6f), textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 40.dp, vertical = 4.dp))
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!barcodeMode && !photoLocked) CaloraIconButton(CaloraIcons.Image, "Выбрать из галереи", {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, tint = PaperOnNight, background = Color.White.copy(alpha = 0.12f), size = 52.dp)
                else Box(Modifier.size(52.dp))
                Spacer(Modifier.weight(1f))
                if (!barcodeMode && !photoLocked) Shutter(enabled = !busy) {
                    busy = true
                    controller.takePhoto(context, onSaved = { f ->
                        busy = false
                        nav.navigate(Routes.review(Uri.fromFile(f).toString(), date, selMeal)) { popUpTo(Routes.SCAN) { inclusive = true } }
                    }, onError = { busy = false; cameraError = it })
                } else Box(Modifier.size(76.dp))
                Spacer(Modifier.weight(1f))
                CaloraIconButton(if (barcodeMode) CaloraIcons.Camera else CaloraIcons.Barcode, if (barcodeMode) "Режим фото" else "Режим штрихкода", {
                    barcodeMode = !barcodeMode; scanning = true; torch = false
                }, tint = PaperOnNight, background = Color.White.copy(alpha = 0.12f), size = 52.dp)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                ModeLabel("Фото", !barcodeMode) { barcodeMode = false }
                ModeLabel("Штрихкод", barcodeMode) { barcodeMode = true; scanning = true }
            }
        }
    }

    lookup?.let { r ->
        CaloraSheet(onDismiss = { lookup = null; scanning = true }) {
            val code = when (r) { is FoodRepository.BarcodeResult.NotFound -> r.barcode; is FoodRepository.BarcodeResult.Failed -> r.barcode; else -> "" }
            EmptyState(
                if (r is FoodRepository.BarcodeResult.Failed) "Не удалось проверить код" else "Продукт не найден",
                (r as? FoodRepository.BarcodeResult.Failed)?.message ?: "Кода $code нет ни в нашей базе, ни в Open Food Facts. Добавьте продукт по этикетке — в следующий раз он найдётся сразу.",
                icon = CaloraIcons.Barcode,
            )
            CaloraButton("Добавить вручную", {
                lookup = null
                nav.navigate(Routes.manual(date, selMeal, barcode = code)) { popUpTo(Routes.SCAN) { inclusive = true } }
            }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            CaloraButton("Сканировать снова", { lookup = null; scanning = true }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline)
        }
    }
}

@Composable
private fun ModeLabel(text: String, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(role = Role.Tab, onClick = onClick).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text.uppercase(), style = if (active) Calora.type.labelStrong else Calora.type.label, color = if (active) PaperOnNight else PaperOnNight.copy(alpha = 0.55f))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.width(if (active) 16.dp else 0.dp).height(2.dp).background(Calora.colors.tomato))
    }
}

/** Shutter: a squared ring rather than the stock round button. */
@Composable
private fun Shutter(enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(76.dp).border(2.dp, PaperOnNight, Corners.plate).padding(6.dp)
            .background(if (enabled) PaperOnNight else PaperOnNight.copy(alpha = 0.4f), Corners.control)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Сделать снимок" },
        contentAlignment = Alignment.Center,
    ) { if (!enabled) LineLoader(Modifier.width(32.dp), color = Night) }
}

/** Corner brackets + measurement ticks; barcode mode adds a sweeping read line. */
@Composable
private fun Viewfinder(barcode: Boolean, busy: Boolean) {
    val t = rememberInfiniteTransition(label = "vf")
    val sweep by t.animateFloat(0.1f, 0.9f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "sweep")
    val tomato = Calora.colors.tomato
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.widthIn(max = 420.dp).fillMaxWidth(0.8f).aspectRatio(if (barcode) 1.7f else 1f)) {
            val w = size.width; val h = size.height; val l = 28.dp.toPx(); val sw = 2.dp.toPx()
            val col = PaperOnNight
            listOf(Offset(0f, 0f) to (1 to 1), Offset(w, 0f) to (-1 to 1), Offset(0f, h) to (1 to -1), Offset(w, h) to (-1 to -1)).forEach { (o, d) ->
                drawLine(col, o, Offset(o.x + l * d.first, o.y), sw, StrokeCap.Square)
                drawLine(col, o, Offset(o.x, o.y + l * d.second), sw, StrokeCap.Square)
            }
            // ruler ticks along the bottom edge — a nod to "estimate by scale"
            if (!barcode) for (i in 1..9) {
                val x = w * i / 10f
                drawLine(col.copy(alpha = 0.6f), Offset(x, h + 8.dp.toPx()), Offset(x, h + (if (i == 5) 16 else 12).dp.toPx()), 1.dp.toPx())
            }
            if (barcode) drawLine(if (busy) col else tomato, Offset(12.dp.toPx(), h * sweep), Offset(w - 12.dp.toPx(), h * sweep), 2.dp.toPx())
            else {
                // Plate guide: the whole plate should sit inside this circle.
                drawCircle(
                    col.copy(alpha = 0.55f), w * 0.44f, Offset(w / 2, h / 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 10f))),
                )
                drawCircle(col.copy(alpha = 0.7f), 3.dp.toPx(), Offset(w / 2, h / 2))
            }
        }
        if (busy && barcode) Text("ИЩЕМ ПРОДУКТ…", style = Calora.type.labelStrong, color = PaperOnNight, modifier = Modifier.padding(top = 220.dp))
    }
}

@Composable
private fun PermissionPane(asked: Boolean, onAsk: () -> Unit, onGallery: (() -> Unit)?, onClose: () -> Unit) {
    val c = Calora.colors
    Column(Modifier.fillMaxSize().background(c.paper).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(8.dp)) { CaloraIconButton(CaloraIcons.Close, "Закрыть", onClose) }
        Measure {
            Column(Modifier.padding(horizontal = Space.gutter)) {
                EmptyState(
                    "Нужен доступ к камере",
                    "Камера используется только для штрихкодов и фото блюд. Снимки хранятся на устройстве." +
                        if (asked) " Если вы запретили доступ, включите его в настройках Android." else "",
                    icon = CaloraIcons.Camera,
                )
                CaloraButton("Разрешить камеру", onAsk, Modifier.fillMaxWidth())
                if (onGallery != null) {
                    Spacer(Modifier.height(8.dp))
                    CaloraButton("Выбрать фото из галереи", onGallery, Modifier.fillMaxWidth(), tone = ButtonTone.Outline)
                }
            }
        }
    }
}

private enum class PhotoAccess { OK, NO_PREMIUM, NO_KEY }

/** Shown over the camera in photo mode when photo analysis isn't available. */
@Composable
private fun PhotoLockedPane(access: PhotoAccess, onUnlock: () -> Unit, onBarcode: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Night.copy(alpha = 0.78f)), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Kicker(if (access == PhotoAccess.NO_PREMIUM) "Premium" else "API-ключ", color = PaperOnNight)
            Spacer(Modifier.height(10.dp))
            Text(
                "Анализ блюда по фото",
                style = Calora.type.display, color = PaperOnNight, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (access == PhotoAccess.NO_PREMIUM) "Распознавание по фото доступно в Premium: нейросеть разбирает блюдо на компоненты и оценивает вес каждого."
                else "Чтобы анализировать фото, добавьте API-ключ Claude, ChatGPT, Gemini или OpenRouter в профиле.",
                style = Calora.type.small, color = PaperOnNight.copy(alpha = 0.8f), textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            CaloraButton(if (access == PhotoAccess.NO_PREMIUM) "Открыть Premium" else "Добавить ключ", onUnlock, Modifier.fillMaxWidth(), tone = ButtonTone.Tomato)
            Spacer(Modifier.height(8.dp))
            CaloraButton("Сканировать штрихкод", onBarcode, Modifier.fillMaxWidth(), tone = ButtonTone.Outline)
        }
    }
}

/**
 * Angle between the camera's view and straight down, in degrees (0 = phone held flat
 * above the plate). Null when the device has no motion sensor.
 */
@Composable
private fun rememberTiltDegrees(): Float? {
    val context = LocalContext.current
    var tilt by remember { mutableStateOf<Float?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val sm = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? android.hardware.SensorManager
        val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        var smooth = -1f
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                val g = kotlin.math.sqrt(x * x + y * y + z * z).takeIf { it > 1f } ?: return
                // Screen up, camera down: gravity along +z.
                val deg = Math.toDegrees(kotlin.math.acos((z / g).coerceIn(-1f, 1f).toDouble())).toFloat()
                smooth = if (smooth < 0) deg else smooth * 0.8f + deg * 0.2f
                tilt = smooth
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) = Unit
        }
        if (sensor != null) sm?.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(listener) }
    }
    return tilt
}

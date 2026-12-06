package com.nova.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.ui.viewinterop.AndroidView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(5, 9, 20)
        window.navigationBarColor = android.graphics.Color.rgb(5, 9, 20)
        setContent { NovaApp() }
    }
}

private enum class NovaMood { CALM, HAPPY, BLINK }

@Composable
private fun NovaApp(vm: ChatViewModel = viewModel()) {
    val context = LocalContext.current
    val state by vm.state.collectAsState()
    var input by remember { mutableStateOf("") }
    var cameraOn by remember { mutableStateOf(false) }
    var cameraAllowed by remember { mutableStateOf(false) }
    var micStatus by remember { mutableStateOf("آماده‌ی شنیدن") }
    var mood by remember { mutableStateOf(NovaMood.CALM) }
    var faceStatus by remember { mutableStateOf("دوربین خاموش است") }
    var speakReplies by remember { mutableStateOf(true) }
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember { TextToSpeech(context) { status ->
        if (status == TextToSpeech.SUCCESS) ttsReady = true
    } }
    DisposableEffect(Unit) { onDispose { tts.stop(); tts.shutdown() } }

    LaunchedEffect(state.reply, state.busy, speakReplies, ttsReady) {
        if (ttsReady && speakReplies && !state.busy && state.ready && state.reply.isNotBlank()) {
            tts.language = Locale("fa", "IR")
            tts.setSpeechRate(0.94f)
            tts.speak(state.reply, TextToSpeech.QUEUE_FLUSH, null, "nova-reply")
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraAllowed = granted
        cameraOn = granted
        if (!granted) faceStatus = "برای بینایی، اجازه‌ی دوربین لازم است"
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startSpeech(context, { input = it; micStatus = "گفتار دریافت شد" }, { micStatus = it })
        else micStatus = "اجازه‌ی میکروفون داده نشد"
    }

    LaunchedEffect(state.ready) { if (!state.ready && !state.downloading && !state.loading) { /* model loads on request */ } }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF050914), Color(0xFF09162A), Color(0xFF050914))))) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("NOVA", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
                    Text("YOUR OFFLINE COMPANION", color = Color(0xFF63CFFF), fontSize = 9.sp, letterSpacing = 2.4.sp)
                }
                Surface(color = Color(0xFF10253A), shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF245A78))) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(if (state.ready) Color(0xFF55E6B0) else Color(0xFFFFC56B), CircleShape))
                        Spacer(Modifier.width(7.dp))
                        Text(if (state.ready) "کاملاً آفلاین" else "راه‌اندازی", color = Color(0xFFD8F4FF), fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Brush.verticalGradient(listOf(Color(0xFF10243A), Color(0xFF0A1426)))).border(1.dp, Color(0xFF1E5475), RoundedCornerShape(30.dp)).padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    NovaFace(mood = mood, modifier = Modifier.size(230.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(when (mood) { NovaMood.HAPPY -> "چه لبخند قشنگی! 💙"; NovaMood.BLINK -> "من اینجام..."; else -> "سلام! من نوا هستم" }, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(faceStatus, color = Color(0xFF8DAFC6), fontSize = 11.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        SmallAction(if (cameraOn) "بینایی روشن" else "فعال‌کردن بینایی", "◉", cameraOn) {
                            if (cameraOn) { cameraOn = false; faceStatus = "دوربین خاموش است" }
                            else if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) { cameraAllowed = true; cameraOn = true }
                            else cameraPermission.launch(Manifest.permission.CAMERA)
                        }
                        SmallAction(if (speakReplies) "صدا روشن" else "صدا خاموش", "♫", speakReplies) { speakReplies = !speakReplies }
                    }
                    if (cameraOn && cameraAllowed) {
                        FaceCameraAnalyzer(onFace = { smile, eyes ->
                            mood = when { smile > 0.66f -> NovaMood.HAPPY; eyes < 0.18f -> NovaMood.BLINK; else -> NovaMood.CALM }
                            faceStatus = if (smile > 0.66f) "لبخندت رو دیدم" else "چهره شناسایی شد؛ پردازش روی گوشی انجام می‌شود"
                        }, onLost = { mood = NovaMood.CALM; faceStatus = "چهره‌ای در کادر نیست" })
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoTile("هوش محلی", if (state.ready) "فعال" else "مدل ۰٫۶B", Modifier.weight(1f))
                InfoTile("بینایی", if (cameraOn) "فعال" else "آماده", Modifier.weight(1f))
                InfoTile("زبان", "فارسی + English", Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Surface(Modifier.fillMaxWidth(), color = Color(0xFF0D1C30), shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1A3D58))) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("گفتگوی من و نوا", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(if (state.ready) "LOCAL AI" else "NEEDS SETUP", color = Color(0xFF62CFFF), fontSize = 9.sp, letterSpacing = 1.4.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(state.reply.ifBlank { "نوا در حال آماده‌سازی پاسخ است..." }, color = Color(0xFFE0EDF7), fontSize = 14.sp, lineHeight = 23.sp)
                    if (state.busy) { Spacer(Modifier.height(8.dp)); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color(0xFF36C8FF), trackColor = Color(0xFF19334B)) }
                    state.error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Color(0xFFFFA6A6), fontSize = 12.sp) }
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF142A41)).padding(horizontal = 13.dp, vertical = 13.dp)) {
                            if (input.isEmpty()) Text("با نوا صحبت کن...", color = Color(0xFF7796AF), fontSize = 13.sp)
                            BasicTextField(value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp))
                        }
                        CircleAction("➤", enabled = state.ready && !state.busy) { vm.send(input); input = "" }
                        CircleAction("🎙", enabled = true) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                startSpeech(context, { input = it; micStatus = "گفتار دریافت شد" }, { micStatus = it })
                            } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(micStatus + " · برای تشخیص گفتار آفلاین باید بسته‌ی فارسی دستگاه نصب باشد", color = Color(0xFF7796AF), fontSize = 10.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Surface(Modifier.fillMaxWidth(), color = Color(0xFF0B1A2C), shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1D4B69))) {
                Column(Modifier.padding(16.dp)) {
                    Text("راه‌اندازی هوش مصنوعی آفلاین", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Text("مدل Qwen3 0.6B روی خود گوشی اجرا می‌شود. دانلود اولیه حدود ۶۰۰ مگابایت فضا می‌خواهد؛ پس از دانلود، گفتگو بدون اینترنت انجام می‌شود.", color = Color(0xFF9AB4C8), fontSize = 12.sp, lineHeight = 19.sp)
                    if (state.downloading) {
                        Spacer(Modifier.height(12.dp)); LinearProgressIndicator(progress = { state.progress / 100f }, Modifier.fillMaxWidth(), color = Color(0xFF37C9FF), trackColor = Color(0xFF1A344C))
                        Text("دانلود مدل: ${state.progress}%", color = Color(0xFFBDEEFF), fontSize = 11.sp)
                    }
                    if (state.loading) { Spacer(Modifier.height(10.dp)); Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF43CFFF)); Spacer(Modifier.width(9.dp)); Text("در حال بارگذاری مدل روی گوشی...", color = Color(0xFFBDEEFF), fontSize = 12.sp) } }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { vm.prepareModel() }, enabled = !state.ready && !state.loading && !state.downloading, modifier = Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF087EB5), disabledContainerColor = Color(0xFF18354A)), shape = RoundedCornerShape(15.dp)) {
                        Text(if (state.ready) "مدل آماده است ✓" else if (state.downloading) "در حال دانلود..." else "دانلود / فعال‌سازی هوش آفلاین", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("NOVA · همیشه کنار شما", color = Color(0xFF52728D), fontSize = 10.sp, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun NovaFace(mood: NovaMood, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "face")
    val pulse by transition.animateFloat(0.94f, 1.04f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val blink by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(170, delayMillis = 2800), RepeatMode.Reverse), label = "blink")
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val radius = size.minDimension * 0.43f
        drawCircle(Brush.radialGradient(listOf(Color(0xFF1D557A), Color(0xFF071426), Color(0xFF030914))), radius * pulse, c)
        drawCircle(Color(0xFF37C8FF).copy(alpha = 0.22f), radius * 1.04f, c, style = Stroke(width = 3.dp.toPx()))
        drawCircle(Color(0xFF48D4FF).copy(alpha = 0.12f), radius * 1.12f, c, style = Stroke(width = 1.dp.toPx()))
        val eyeY = c.y - radius * 0.12f
        val eyeDx = radius * 0.43f
        val eyeW = radius * 0.29f
        val eyeH = if (mood == NovaMood.BLINK) 3.dp.toPx() else radius * if (mood == NovaMood.HAPPY) 0.17f else 0.22f
        val eyeColor = Color(0xFF6BE3FF)
        listOf(-1f, 1f).forEach { side ->
            val x = c.x + eyeDx * side
            if (mood == NovaMood.HAPPY) {
                drawArc(eyeColor, 205f, 130f, false, Offset(x - eyeW, eyeY - eyeH * 0.2f), Size(eyeW * 2, eyeH * 1.8f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
            } else {
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFB5F5FF), eyeColor, Color(0xFF159FD8))), Offset(x - eyeW * 0.48f, eyeY - eyeH / 2), Size(eyeW * 0.96f, eyeH), eyeW * 0.42f)
                drawCircle(Color.White.copy(alpha = 0.65f), radius * 0.035f, Offset(x - eyeW * 0.1f, eyeY - eyeH * 0.18f))
            }
        }
        val mouthY = c.y + radius * 0.37f
        if (mood == NovaMood.HAPPY) drawArc(Color(0xFF73E6FF), 15f, 150f, false, Offset(c.x - radius * 0.28f, mouthY - radius * 0.18f), Size(radius * 0.56f, radius * 0.40f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
        else drawLine(Color(0xFF73E6FF), Offset(c.x - radius * 0.16f, mouthY), Offset(c.x + radius * 0.16f, mouthY), 5.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(Color(0xFF3EBBEB).copy(alpha = 0.18f), radius * 0.10f, Offset(c.x - radius * 0.65f, c.y + radius * 0.22f))
        drawCircle(Color(0xFF3EBBEB).copy(alpha = 0.18f), radius * 0.10f, Offset(c.x + radius * 0.65f, c.y + radius * 0.22f))
    }
}

@Composable
private fun FaceCameraAnalyzer(onFace: (Float, Float) -> Unit, onLost: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val detector = remember {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .enableTracking().build()
        FaceDetection.getClient(options)
    }
    DisposableEffect(Unit) { onDispose { detector.close() } }
    AndroidView(
        modifier = Modifier.size(1.dp).alpha(0f),
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                val executor = Executors.newSingleThreadExecutor()
                analysis.setAnalyzer(executor) { proxy ->
                    val media = proxy.image
                    if (media == null) { proxy.close(); return@setAnalyzer }
                    val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    detector.process(image)
                        .addOnSuccessListener { faces ->
                            val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                            if (face == null) onLost()
                            else onFace(face.smilingProbability ?: 0f, minOf(face.leftEyeOpenProbability ?: 1f, face.rightEyeOpenProbability ?: 1f))
                        }
                        .addOnFailureListener { onLost() }
                        .addOnCompleteListener { proxy.close() }
                }
                try {
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
                } catch (_: Exception) { onLost() }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}

private fun startSpeech(context: android.content.Context, onText: (String) -> Unit, onStatus: (String) -> Unit) {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) { onStatus("سرویس تشخیص گفتار در دسترس نیست"); return }
    val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
    recognizer.setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { onStatus("گوش می‌دهم...") }
        override fun onBeginningOfSpeech() { onStatus("در حال شنیدن") }
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { onStatus("در حال تبدیل گفتار به متن...") }
        override fun onError(error: Int) { onStatus("تشخیص گفتار انجام نشد؛ بسته‌ی زبان آفلاین را بررسی کن"); recognizer.destroy() }
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) onText(text) else onStatus("گفتاری دریافت نشد")
            recognizer.destroy()
        }
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    })
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
    }
    try { recognizer.startListening(intent) } catch (_: Exception) { onStatus("شروع میکروفون ممکن نشد"); recognizer.destroy() }
}

@Composable
private fun SmallAction(label: String, symbol: String, selected: Boolean, onClick: () -> Unit) {
    Surface(color = if (selected) Color(0xFF124968) else Color(0xFF13273C), shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) Color(0xFF35BDEB) else Color(0xFF27445B)), modifier = Modifier.clickable { onClick() }) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(symbol, color = Color(0xFF6EDFFF), fontSize = 13.sp); Spacer(Modifier.width(6.dp)); Text(label, color = Color.White, fontSize = 11.sp)
        }
    }
}

@Composable
private fun InfoTile(title: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = Color(0xFF0D1D30), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF193C56))) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = Color(0xFFB9EDFF), fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp)); Text(title, color = Color(0xFF789BB5), fontSize = 10.sp)
        }
    }
}

@Composable
private fun CircleAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(43.dp).clip(CircleShape).background(if (enabled) Color(0xFF087EB5) else Color(0xFF1C3348)).clickable(enabled = enabled) { onClick() }, contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

package com.minitradescanner.pro

import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Camera
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

private val Bg = Color(0xFF0B1220)
private val Panel = Color(0xFF172235)
private val Green = Color(0xFF21C58E)
private val Red = Color(0xFFFF647C)
private data class Candle(val open: Double, val high: Double, val low: Double, val close: Double)
private data class CandlePattern(val name: String, val direction: String)
private data class Signal(val symbol: String, val price: String, val side: String, val rsi: String, val ema: String, val note: String, val entry: String = "—", val stop: String = "—", val target: String = "—", val target2: String = "—", val rr: String = "—", val pattern: String = "Aucune figure", val strength: String = "—", val support: String = "—", val resistance: String = "—", val levelContext: String = "Niveaux en cours de calcul")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { ScannerScreen() } }
}

@Composable
private fun ScannerScreen() {
    val scope = rememberCoroutineScope()
    var interval by remember { mutableStateOf("5m") }
    var apiKey by remember { mutableStateOf("") }
    var apiTesting by remember { mutableStateOf(false) }
    var apiCheckOk by remember { mutableStateOf(false) }
    var apiCheckStatus by remember { mutableStateOf("Clé API non testée") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Prêt à scanner") }
    var signals by remember { mutableStateOf(emptyList<Signal>()) }
    var showCamera by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = darkColorScheme(primary = Green, background = Bg, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("MINI TRADE SCANNER", color = Color.White, fontSize = 23.sp)
            Text("PRO  •  MODE POCKET OPTION · MARCHÉS CLASSIQUES", color = Green, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { showCamera = !showCamera }, modifier = Modifier.fillMaxWidth()) { Text(if (showCamera) "FERMER SCAN CAMÉRA LIVE" else "OUVRIR SCAN CAMÉRA LIVE") }
            if (showCamera) { Spacer(Modifier.height(10.dp)); CameraLivePreview(); Text("Place le graphique de l’autre téléphone face à la caméra. La lecture visuelle est indicative ; utilise le scan des données de marché pour les indicateurs et les niveaux.", color = Color.LightGray, fontSize = 11.sp) }
            Spacer(Modifier.height(18.dp)); Text("HORIZON D’ANALYSE", color = Color.LightGray)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) { listOf("1m", "5m", "15m").forEach { tf -> FilterChip(selected = interval == tf, onClick = { interval = tf }, label = { Text(tf) }) } }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it; apiCheckStatus = "Clé modifiée · test à refaire"; apiCheckOk = false }, label = { Text("Clé API Twelve Data (Forex / Or)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    val key = apiKey.trim()
                    if (key.isBlank()) {
                        apiCheckOk = false
                        apiCheckStatus = "ERREUR · Saisis d’abord ta clé Twelve Data."
                    } else {
                        apiTesting = true
                        apiCheckStatus = "Vérification de la clé Twelve Data…"
                        scope.launch {
                            val check = withContext(Dispatchers.IO) { testTwelveDataKey(key) }
                            apiCheckOk = check.first
                            apiCheckStatus = check.second
                            apiTesting = false
                        }
                    }
                },
                enabled = !apiTesting,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (apiTesting) "TEST API EN COURS…" else "TESTER LA CLÉ API") }
            Text(
                apiCheckStatus,
                color = if (apiCheckOk) Green else if (apiCheckStatus.startsWith("ERREUR")) Red else Color.LightGray,
                fontSize = 12.sp
            )
            Text("Marchés classiques uniquement · OTC exclu. Twelve Data requis pour Forex et Or ; Binance pour crypto.", color = Color.Gray, fontSize = 11.sp)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { busy = true; status = "Analyse des marchés…"; scope.launch { signals = withContext(Dispatchers.IO) { scan(interval, apiKey.trim()) }; busy = false; status = if (signals.isEmpty()) "Aucune donnée reçue. Vérifie la connexion et la clé API." else "Scan terminé · ${signals.size} marchés analysés" } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "SCAN EN COURS…" else "LANCER LE SCAN AUTOMATIQUE") }
            Spacer(Modifier.height(12.dp)); Text(status, color = Color.LightGray, fontSize = 12.sp); Spacer(Modifier.height(8.dp))
            if (signals.isEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Text("Les résultats du scan apparaîtront ici. Choisis un horizon puis lance le scan automatique.", color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
                }
            }
            signals.forEach { s ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(s.symbol, color = Color.White, fontSize = 18.sp)
                            Text(s.side, color = if (s.side == "BUY") Green else if (s.side == "SELL") Red else Color.LightGray)
                        }
                        Text("Prix : ${s.price}", color = Color.White)
                        Text("RSI : ${s.rsi}    EMA : ${s.ema}", color = Color.LightGray, fontSize = 12.sp)
                        Text("Support : ${s.support}    Résistance : ${s.resistance}", color = Color.White, fontSize = 12.sp)
                        Text(s.levelContext, color = Color.LightGray, fontSize = 11.sp)
                        if (s.side == "BUY" || s.side == "SELL") {
                            Spacer(Modifier.height(6.dp))
                            Text("Entrée indicative : ${s.entry}", color = Color.White, fontSize = 12.sp)
                            Text("Stop Loss : ${s.stop}", color = Red, fontSize = 12.sp)
                            Text("Take Profit : ${s.target}", color = Green, fontSize = 12.sp)
                            Text("Take Profit 2 : ${s.target2}", color = Green, fontSize = 12.sp)
                            Text("Risque / rendement : ${s.rr}", color = Color.LightGray, fontSize = 11.sp)
                            Text("Bougie : ${s.pattern} · Force : ${s.strength}", color = Color.LightGray, fontSize = 11.sp)
                        }
                        Text("Figure : ${s.pattern}", color = Color.LightGray, fontSize = 11.sp)
                        Text(s.note, color = Color.Gray, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp)); Text("Bougies clôturées · marchés classiques, pas OTC. Les durées 1/5/15 min sont des horizons d’analyse, pas une promesse d’expiration gagnante. Aucun ordre n’est exécuté.", color = Color.Gray, fontSize = 10.sp)
        }
    }
}


@Composable
private fun CameraLivePreview() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var visualResult by remember { mutableStateOf("En attente du graphique…") }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (!granted) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            Text("Autorisation caméra nécessaire pour observer le graphique.", color = Color.White)
            Button(onClick = { request.launch(Manifest.permission.CAMERA) }) { Text("AUTORISER LA CAMÉRA") }
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(360.dp).background(Color.Black),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        private var camera: Camera? = null
                        private var frameCounter = 0
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            try {
                                val cam = Camera.open()
                                camera = cam
                                cam.setDisplayOrientation(90)
                                // Améliore la netteté du graphique placé devant la caméra.
                                val cameraParams = cam.parameters
                                val focusModes = cameraParams.supportedFocusModes ?: emptyList()
                                cameraParams.focusMode = when {
                                    focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO) -> Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO
                                    focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE) -> Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
                                    focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO) -> Camera.Parameters.FOCUS_MODE_AUTO
                                    else -> cameraParams.focusMode
                                }
                                if (cameraParams.supportedFlashModes?.contains(Camera.Parameters.FLASH_MODE_OFF) == true) {
                                    cameraParams.flashMode = Camera.Parameters.FLASH_MODE_OFF
                                }
                                cam.parameters = cameraParams
                                cam.setPreviewDisplay(holder)
                                cam.setPreviewCallback { data, activeCamera ->
                                    frameCounter++
                                    if (frameCounter % 12 == 0) {
                                        val size = activeCamera.parameters.previewSize
                                        visualResult = analyzeChartFrame(data, size.width, size.height)
                                    }
                                }
                                cam.startPreview()
                            } catch (_: Exception) {
                                camera?.setPreviewCallback(null)
                                camera?.release()
                                camera = null
                                visualResult = "Caméra indisponible. Ferme les autres applications utilisant la caméra."
                            }
                        }
                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                            camera?.let { cam ->
                                try { cam.stopPreview(); cam.setPreviewDisplay(holder); cam.startPreview() } catch (_: Exception) {}
                            }
                        }
                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            camera?.let { cam ->
                                try { cam.setPreviewCallback(null); cam.stopPreview() } catch (_: Exception) {}
                                cam.release()
                            }
                            camera = null
                        }
                    })
                }
            }
        )
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("LECTURE VISUELLE DU GRAPHIQUE", color = Green, fontSize = 12.sp)
                Text(visualResult, color = if (visualResult.contains("HAUSSIER")) Green else if (visualResult.contains("BAISSIER")) Red else Color.White, fontSize = 16.sp)
                Text("Cadre uniquement la zone des bougies, évite les reflets et garde le téléphone stable. Cette lecture estime les couleurs visibles : elle ne confirme pas à elle seule un signal d’achat ou de vente.", color = Color.LightGray, fontSize = 11.sp)
            }
        }
    }
}

private fun analyzeChartFrame(data: ByteArray, width: Int, height: Int): String {
    if (width < 80 || height < 80 || data.size < width * height * 3 / 2) {
        return "ATTENTE · Image caméra en cours de lecture."
    }
    val xStart = width / 5
    val xEnd = width * 4 / 5
    val yStart = height / 4
    val yEnd = height * 3 / 4
    val green = IntArray(width)
    val red = IntArray(width)
    var y = yStart
    while (y < yEnd) {
        var x = xStart
        while (x < xEnd) {
            val yy = data[y * width + x].toInt() and 0xff
            val uv = width * height + (y / 2) * width + (x / 2) * 2
            if (uv + 1 < data.size) {
                val v = (data[uv].toInt() and 0xff) - 128
                val u = (data[uv + 1].toInt() and 0xff) - 128
                val r = (yy + 1.402 * v).toInt().coerceIn(0, 255)
                val g = (yy - 0.344136 * u - 0.714136 * v).toInt().coerceIn(0, 255)
                val b = (yy + 1.772 * u).toInt().coerceIn(0, 255)
                if (g > r * 1.25 && g > b * 0.90 && g > 75) green[x]++
                if (r > g * 1.25 && r > b * 1.15 && r > 75) red[x]++
            }
            x += 2
        }
        y += 2
    }
    val active = (xStart until xEnd).filter { x ->
        green[x] + red[x] >= maxOf(2, (yEnd - yStart) / 180)
    }
    val groups = mutableListOf<MutableList<Int>>()
    for (x in active) {
        if (groups.isEmpty() || x - groups.last().last() > 4) groups.add(mutableListOf())
        groups.last().add(x)
    }
    val candles = groups.mapNotNull { xs ->
        val gx = xs.sumOf { green[it] }
        val rx = xs.sumOf { red[it] }
        val total = gx + rx
        if (xs.size !in 1..18 || total < 5) null
        else if (gx >= rx * 1.35) "VERT"
        else if (rx >= gx * 1.35) "ROUGE"
        else null
    }.takeLast(8)
    if (candles.size < 7) {
        return "ATTENTE · Je ne distingue pas assez de chandeliers séparés. Rapproche la caméra de la zone des bougies, sans couper les dernières."
    }
    val greenCount = candles.count { it == "VERT" }
    val redCount = candles.count { it == "ROUGE" }
    val last = candles.last()
    val previous = candles[candles.size - 2]
    val greenPct = greenCount * 100 / candles.size
    val redPct = redCount * 100 / candles.size
    return when {
        greenCount >= 7 && last == "VERT" && previous == "VERT" ->
            "ACHAT À SURVEILLER · Dominante verte : ${greenCount}/${candles.size} chandeliers estimés. Les deux derniers sont verts. Signal visuel provisoire : attends la clôture et confirme avec une autre analyse."
        redCount >= 7 && last == "ROUGE" && previous == "ROUGE" ->
            "VENTE À SURVEILLER · Dominante rouge : ${redCount}/${candles.size} chandeliers estimés. Les deux derniers sont rouges. Signal visuel provisoire : attends la clôture et confirme avec une autre analyse."
        else ->
            "ATTENTE · Lecture mixte : vert ${greenPct}%, rouge ${redPct}%. Pas assez de confirmation visuelle pour proposer ACHAT ou VENTE."
    }
}

private fun scan(tf: String, key: String): List<Signal> {
    val result = mutableListOf<Signal>()
    val binanceInterval = when (tf) { "1m" -> "1m"; "5m" -> "5m"; else -> "15m" }
    listOf("BTCUSDT", "ETHUSDT", "SOLUSDT").forEach { symbol -> runCatching {
        val url = URL("https://api.binance.com/api/v3/klines?symbol=$symbol&interval=$binanceInterval&limit=100")
        val json = JSONArray(readUrl(url)); val allCandles = (0 until json.length()).map { val row = json.getJSONArray(it); Candle(row.getString(1).toDouble(), row.getString(2).toDouble(), row.getString(3).toDouble(), row.getString(4).toDouble()) }; val candles = allCandles.dropLast(1)
        result += makeSignal(symbol, candles)
    }.onFailure { result += Signal(symbol, "—", "ERREUR", "—", "—", it.message ?: "Erreur Binance") } }
    if (key.isNotBlank()) {
        val twelveInterval = when (tf) { "1m" -> "1min"; "5m" -> "5min"; else -> "15min" }
        listOf("EUR/USD", "GBP/USD", "USD/JPY", "AUD/USD", "USD/CAD", "USD/CHF", "NZD/USD", "XAU/USD").forEach { symbol -> try {
            val url = URL("https://api.twelvedata.com/time_series?symbol=${symbol.replace("/", "%2F")}&interval=$twelveInterval&outputsize=100&apikey=$key")
            val root = org.json.JSONObject(readUrl(url))
            if (!root.has("values")) result += Signal(symbol, "—", "ERREUR API", "—", "—", root.optString("message", root.optString("code", "Réponse Twelve Data invalide")))
            else { val values = root.getJSONArray("values"); val allCandles = (0 until values.length()).map { val v = values.getJSONObject(it); Candle(v.getString("open").toDouble(), v.getString("high").toDouble(), v.getString("low").toDouble(), v.getString("close").toDouble()) }.reversed(); val candles = allCandles.dropLast(1); if (candles.size >= 22) result += makeSignal(symbol, candles) else result += Signal(symbol, "—", "DONNÉES INSUFFISANTES", "—", "—", "Trop peu de bougies") }
        } catch (e: Exception) { result += Signal(symbol, "—", "ERREUR API", "—", "—", e.message ?: "Vérifie la clé et la connexion") } }
    } else { listOf("EUR/USD", "GBP/USD", "USD/JPY", "AUD/USD", "USD/CAD", "USD/CHF", "NZD/USD", "XAU/USD").forEach { symbol -> result += Signal(symbol, "—", "CLÉ REQUISE", "—", "—", "Ajoute une clé Twelve Data pour analyser ce marché") } }
    return result
}

private fun testTwelveDataKey(key: String): Pair<Boolean, String> {
    return try {
        val url = URL("https://api.twelvedata.com/time_series?symbol=EUR%2FUSD&interval=5min&outputsize=2&apikey=$key")
        val root = org.json.JSONObject(readUrl(url))
        val values = root.optJSONArray("values")
        if (values != null && values.length() > 0) {
            true to "API CONNECTÉE · Twelve Data a renvoyé des bougies EUR/USD."
        } else {
            val detail = root.optString("message").ifBlank {
                root.optString("code").ifBlank { "Réponse inattendue de Twelve Data." }
            }
            false to "ERREUR API · $detail"
        }
    } catch (e: Exception) {
        false to "ERREUR API · ${e.message ?: "Connexion impossible."}"
    }
}

private fun readUrl(url: URL): String { val c = url.openConnection() as HttpURLConnection; c.connectTimeout = 12000; c.readTimeout = 12000; c.requestMethod = "GET"; return try { val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream; stream.bufferedReader().use { it.readText() } } finally { c.disconnect() } }

private fun makeSignal(symbol: String, candles: List<Candle>): Signal {
    if (candles.size < 22) return Signal(symbol, "—", "DONNÉES INSUFFISANTES", "—", "—", "Il faut au moins 22 bougies clôturées")
    val closes = candles.map { it.close }
    val last = closes.last()
    val r = rsi(closes, 14)
    val e9 = ema(closes, 9)
    val e21 = ema(closes, 21)
    val pattern = detectPattern(candles)
    val levels = findSupportResistance(candles, last)
    val trendUp = e9 > e21 && last > e9
    val trendDown = e9 < e21 && last < e9
    // RSI volontairement plus strict : éviter les achats/ventes en zone neutre.
    val rsiBuyOk = r in 52.0..68.0
    val rsiSellOk = r in 32.0..48.0
    val a = atr(candles, 14)
    val previous = candles[candles.lastIndex - 1]
    // Une bougie de confirmation doit clôturer au-delà du plus haut/bas précédent.
    val breakoutBuy = candles.last().close > previous.high
    val breakoutSell = candles.last().close < previous.low
    val levels = findSupportResistance(candles, last)
    val roomBuy = levels.second - last > a * 0.50
    val roomSell = last - levels.first > a * 0.50
    val scoreBuy = (if (pattern?.direction == "BUY") 1 else 0) +
        (if (trendUp) 1 else 0) + (if (rsiBuyOk) 1 else 0) +
        (if (breakoutBuy) 1 else 0) + (if (roomBuy) 1 else 0)
    val scoreSell = (if (pattern?.direction == "SELL") 1 else 0) +
        (if (trendDown) 1 else 0) + (if (rsiSellOk) 1 else 0) +
        (if (breakoutSell) 1 else 0) + (if (roomSell) 1 else 0)
    val side = when {
        pattern?.direction == "BUY" && scoreBuy >= 4 -> "BUY"
        pattern?.direction == "SELL" && scoreSell >= 4 -> "SELL"
        else -> "ATTENTE"
    }
    val score = if (side == "BUY") scoreBuy else if (side == "SELL") scoreSell else max(scoreBuy, scoreSell)

    val digits = when (symbol) { "EUR/USD" -> 5; "XAU/USD" -> 2; else -> 4 }
    val fmt: (Double) -> String = { String.format(Locale.US, "%1$.${digits}f", it) }
    val risk = a * 1.5
    val entry = if (side == "BUY" || side == "SELL") last else Double.NaN
    val stop = when (side) { "BUY" -> entry-risk; "SELL" -> entry+risk; else -> Double.NaN }
    val target1 = when (side) { "BUY" -> entry+risk; "SELL" -> entry-risk; else -> Double.NaN }
    val target2 = when (side) { "BUY" -> entry+2*risk; "SELL" -> entry-2*risk; else -> Double.NaN }
    val nearSupport = abs(last - levels.first) <= a * 0.35
    val nearResistance = abs(levels.second - last) <= a * 0.35
    val levelContext = when {
        nearSupport -> "Prix proche du support : surveiller un rebond confirmé"
        nearResistance -> "Prix proche de la résistance : surveiller un rejet confirmé"
        else -> "Prix entre les niveaux clés"
    }
    val note = when {
        side == "BUY" && nearSupport -> "Signal haussier + proximité du support ; confirmation à attendre"
        side == "SELL" && nearResistance -> "Signal baissier + proximité de la résistance ; confirmation à attendre"
        side == "BUY" -> "ACHAT confirmé : figure + tendance + RSI + cassure + espace disponible"
        side == "SELL" -> "VENTE confirmée : figure + tendance + RSI + cassure + espace disponible"
        pattern != null -> "Figure détectée, mais il manque une ou plusieurs confirmations : attendre"
        else -> "Aucune figure de retournement confirmée : attendre"
    }
    return Signal(
        symbol, fmt(last), side, String.format(Locale.US, "%.1f", r),
        if (trendUp) "Haussière" else "Baissière", note,
        if (entry.isNaN()) "—" else fmt(entry),
        if (stop.isNaN()) "—" else fmt(stop),
        if (target1.isNaN()) "—" else fmt(target1),
        if (target2.isNaN()) "—" else fmt(target2),
        if (side == "BUY" || side == "SELL") "1:2" else "—",
        pattern?.name ?: "Aucune figure", "Score ${score}/5 · confiance indicative ${score * 20}%",
        fmt(levels.first), fmt(levels.second), levelContext
    )
}

private fun findSupportResistance(candles: List<Candle>, price: Double): Pair<Double, Double> {
    val recent = candles.takeLast(60)
    val pivotLows = mutableListOf<Double>()
    val pivotHighs = mutableListOf<Double>()
    for (i in 2 until recent.size - 2) {
        val low = recent[i].low
        val high = recent[i].high
        if ((i - 2 until i).all { recent[it].low > low } &&
            (i + 1..i + 2).all { recent[it].low > low }) pivotLows.add(low)
        if ((i - 2 until i).all { recent[it].high < high } &&
            (i + 1..i + 2).all { recent[it].high < high }) pivotHighs.add(high)
    }
    val support = pivotLows.filter { it <= price }.maxOrNull() ?: recent.minOf { it.low }
    val resistance = pivotHighs.filter { it >= price }.minOrNull() ?: recent.maxOf { it.high }
    return support to resistance
}

private fun detectPattern(c: List<Candle>): CandlePattern? {
    if (c.size < 2) return null
    val prev = c[c.lastIndex - 1]
    val cur = c.last()
    val prevBull = prev.close > prev.open
    val prevBear = prev.close < prev.open
    val curBull = cur.close > cur.open
    val curBear = cur.close < cur.open
    if (prevBear && curBull && cur.open <= prev.close && cur.close >= prev.open)
        return CandlePattern("Englobante haussière", "BUY")
    if (prevBull && curBear && cur.open >= prev.close && cur.close <= prev.open)
        return CandlePattern("Englobante baissière", "SELL")
    val body = kotlin.math.max(kotlin.math.abs(cur.close - cur.open), 1e-10)
    val upper = cur.high - max(cur.open, cur.close)
    val lower = minOf(cur.open, cur.close) - cur.low
    val range = cur.high - cur.low
    if (range > 0 && lower >= body * 2.0 && upper <= body * 0.7 && cur.close > cur.low + range * 0.55)
        return CandlePattern("Marteau", "BUY")
    if (range > 0 && upper >= body * 2.0 && lower <= body * 0.7 && cur.close < cur.low + range * 0.45)
        return CandlePattern("Étoile filante", "SELL")
    return null
}

private fun atr(c: List<Candle>, p: Int): Double { val ranges = c.zipWithNext().map { (prev, cur) -> max(cur.high-cur.low, max(abs(cur.high-prev.close), abs(cur.low-prev.close))) }; return ranges.takeLast(p).average().takeIf { it.isFinite() && it > 0.0 } ?: 0.0 }
private fun ema(v: List<Double>, p: Int): Double { val k = 2.0/(p+1); val s = v.takeLast(p*3); return s.drop(1).fold(s.first()) { acc, x -> x*k+acc*(1-k) } }
private fun rsi(v: List<Double>, p: Int): Double { val d = v.zipWithNext { a,b -> b-a }.takeLast(p); val g = d.filter { it>0 }.sum()/p; val l = abs(d.filter { it<0 }.sum())/p; if (l==0.0) return 100.0; val rs=g/l; return 100.0-100.0/(1.0+rs) }

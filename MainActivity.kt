package com.minitradescanner.pro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
private data class Candle(val high: Double, val low: Double, val close: Double)
private data class Signal(val symbol: String, val price: String, val side: String, val rsi: String, val ema: String, val note: String, val entry: String = "—", val stop: String = "—", val target: String = "—", val rr: String = "—")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { ScannerScreen() } }
}

@Composable
private fun ScannerScreen() {
    val scope = rememberCoroutineScope()
    var interval by remember { mutableStateOf("15m") }
    var apiKey by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Prêt à scanner") }
    var signals by remember { mutableStateOf(emptyList<Signal>()) }
    MaterialTheme(colorScheme = darkColorScheme(primary = Green, background = Bg, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Bg).padding(16.dp)) {
            Text("MINI TRADE SCANNER", color = Color.White, fontSize = 23.sp)
            Text("PRO  •  Forex · XAUUSD · Crypto", color = Green, fontSize = 13.sp)
            Spacer(Modifier.height(18.dp)); Text("UNITÉ DE TEMPS", color = Color.LightGray)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) { listOf("15m", "1h", "4h").forEach { tf -> FilterChip(selected = interval == tf, onClick = { interval = tf }, label = { Text(tf) }) } }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Clé API Twelve Data (Forex / Or)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Crypto Binance fonctionne sans clé. Pour EUR/USD et XAU/USD, une clé Twelve Data est requise.", color = Color.Gray, fontSize = 11.sp)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { busy = true; status = "Analyse des marchés…"; scope.launch { signals = withContext(Dispatchers.IO) { scan(interval, apiKey.trim()) }; busy = false; status = if (signals.isEmpty()) "Aucune donnée reçue. Vérifie la connexion et la clé API." else "Scan terminé · ${signals.size} marchés analysés" } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "SCAN EN COURS…" else "LANCER LE SCAN AUTOMATIQUE") }
            Spacer(Modifier.height(12.dp)); Text(status, color = Color.LightGray, fontSize = 12.sp); Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(signals) { s -> Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(s.symbol, color = Color.White, fontSize = 18.sp); Text(s.side, color = if (s.side == "BUY") Green else if (s.side == "SELL") Red else Color.LightGray) }
                        Text("Prix : ${s.price}", color = Color.White); Text("RSI : ${s.rsi}    EMA : ${s.ema}", color = Color.LightGray, fontSize = 12.sp)
                        if (s.side == "BUY" || s.side == "SELL") { Spacer(Modifier.height(6.dp)); Text("Entrée indicative : ${s.entry}", color = Color.White, fontSize = 12.sp); Text("Stop Loss : ${s.stop}", color = Red, fontSize = 12.sp); Text("Take Profit : ${s.target}", color = Green, fontSize = 12.sp); Text("Risque / rendement : ${s.rr}", color = Color.LightGray, fontSize = 11.sp) }
                        Text(s.note, color = Color.Gray, fontSize = 11.sp)
                    }
                } }
            }
            Spacer(Modifier.height(8.dp)); Text("SL basé sur ATR(14), TP à 2R. Niveaux indicatifs, non garantis. Aucun ordre n'est exécuté.", color = Color.Gray, fontSize = 10.sp)
        }
    }
}

private fun scan(tf: String, key: String): List<Signal> {
    val result = mutableListOf<Signal>()
    val binanceInterval = when (tf) { "15m" -> "15m"; "1h" -> "1h"; else -> "4h" }
    listOf("BTCUSDT", "ETHUSDT", "SOLUSDT").forEach { symbol -> runCatching {
        val url = URL("https://api.binance.com/api/v3/klines?symbol=$symbol&interval=$binanceInterval&limit=100")
        val json = JSONArray(readUrl(url)); val candles = (0 until json.length()).map { val row = json.getJSONArray(it); Candle(row.getString(2).toDouble(), row.getString(3).toDouble(), row.getString(4).toDouble()) }
        result += makeSignal(symbol, candles)
    }.onFailure { result += Signal(symbol, "—", "ERREUR", "—", "—", it.message ?: "Erreur Binance") } }
    if (key.isNotBlank()) {
        val twelveInterval = when (tf) { "15m" -> "15min"; "1h" -> "1h"; else -> "4h" }
        listOf("EUR/USD", "XAU/USD").forEach { symbol -> try {
            val url = URL("https://api.twelvedata.com/time_series?symbol=${symbol.replace("/", "%2F")}&interval=$twelveInterval&outputsize=100&apikey=$key")
            val root = org.json.JSONObject(readUrl(url))
            if (!root.has("values")) result += Signal(symbol, "—", "ERREUR API", "—", "—", root.optString("message", root.optString("code", "Réponse Twelve Data invalide")))
            else { val values = root.getJSONArray("values"); val candles = (0 until values.length()).map { val v = values.getJSONObject(it); Candle(v.getString("high").toDouble(), v.getString("low").toDouble(), v.getString("close").toDouble()) }.reversed(); if (candles.size >= 22) result += makeSignal(symbol, candles) else result += Signal(symbol, "—", "DONNÉES INSUFFISANTES", "—", "—", "Trop peu de bougies") }
        } catch (e: Exception) { result += Signal(symbol, "—", "ERREUR API", "—", "—", e.message ?: "Vérifie la clé et la connexion") } }
    } else { result += Signal("EUR/USD", "—", "CLÉ REQUISE", "—", "—", "Ajoute une clé Twelve Data pour analyser le Forex"); result += Signal("XAU/USD", "—", "CLÉ REQUISE", "—", "—", "Ajoute une clé Twelve Data pour analyser l'or") }
    return result
}

private fun readUrl(url: URL): String { val c = url.openConnection() as HttpURLConnection; c.connectTimeout = 12000; c.readTimeout = 12000; c.requestMethod = "GET"; return try { val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream; stream.bufferedReader().use { it.readText() } } finally { c.disconnect() } }

private fun makeSignal(symbol: String, candles: List<Candle>): Signal {
    val closes = candles.map { it.close }; val last = closes.last(); val r = rsi(closes, 14); val e9 = ema(closes, 9); val e21 = ema(closes, 21)
    val side = when { r < 35 && e9 > e21 -> "BUY"; r > 65 && e9 < e21 -> "SELL"; else -> "ATTENTE" }
    val a = atr(candles, 14); val digits = when (symbol) { "EUR/USD" -> 5; "XAU/USD" -> 2; else -> 4 }; val fmt: (Double) -> String = { String.format(Locale.US, "%1$.${digits}f", it) }
    val risk = a * 1.5; val entry = if (side == "BUY" || side == "SELL") last else Double.NaN; val stop = when (side) { "BUY" -> entry-risk; "SELL" -> entry+risk; else -> Double.NaN }; val target = when (side) { "BUY" -> entry+2*risk; "SELL" -> entry-2*risk; else -> Double.NaN }
    val note = when (side) { "BUY" -> "RSI bas + EMA courte au-dessus de l'EMA longue"; "SELL" -> "RSI haut + EMA courte sous l'EMA longue"; else -> "Conditions BUY/SELL non réunies" }
    return Signal(symbol, fmt(last), side, String.format(Locale.US, "%.1f", r), if (e9 > e21) "Haussière" else "Baissière", note, if (entry.isNaN()) "—" else fmt(entry), if (stop.isNaN()) "—" else fmt(stop), if (target.isNaN()) "—" else fmt(target), if (side == "BUY" || side == "SELL") "1:2" else "—")
}

private fun atr(c: List<Candle>, p: Int): Double { val ranges = c.zipWithNext().map { (prev, cur) -> max(cur.high-cur.low, max(abs(cur.high-prev.close), abs(cur.low-prev.close))) }; return ranges.takeLast(p).average().takeIf { it.isFinite() && it > 0.0 } ?: 0.0 }
private fun ema(v: List<Double>, p: Int): Double { val k = 2.0/(p+1); val s = v.takeLast(p*3); return s.drop(1).fold(s.first()) { acc, x -> x*k+acc*(1-k) } }
private fun rsi(v: List<Double>, p: Int): Double { val d = v.zipWithNext { a,b -> b-a }.takeLast(p); val g = d.filter { it>0 }.sum()/p; val l = abs(d.filter { it<0 }.sum())/p; if (l==0.0) return 100.0; val rs=g/l; return 100.0-100.0/(1.0+rs) }

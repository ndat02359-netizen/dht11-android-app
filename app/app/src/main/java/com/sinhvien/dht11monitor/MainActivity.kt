package com.sinhvien.dht11monitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class DhtRecord(
    val time: String,
    val temperature: Double,
    val humidity: Double
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MonitorScreen()
                }
            }
        }
    }
}

@Composable
fun MonitorScreen() {
    var owner by remember { mutableStateOf("ndat02359-netizen") }
    var repo by remember { mutableStateOf("esp32-dht11-data") }
    var records by remember { mutableStateOf<List<DhtRecord>>(emptyList()) }
    var status by remember { mutableStateOf("Đang tải dữ liệu...") }
    val scope = rememberCoroutineScope()

    suspend fun refresh() {
        val o = owner.trim()
        val r = repo.trim()
        if (o.isEmpty() || r.isEmpty()) {
            status = "Nhập đủ tài khoản và tên repository"
            return
        }
        status = "Đang đồng bộ từ GitHub..."
        val result = fetchGitHubData(o, r)
        result.onSuccess { list ->
            records = list
            status = "Đã tải ${list.size} bản ghi"
        }.onFailure { err ->
            status = "Lỗi: ${err.message}"
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            refresh()
            delay(60_000L) // tự làm mới mỗi 60 giây
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Giám sát DHT11", fontSize = 22.sp, fontWeight = FontWeight.Bold)

        OutlinedTextField(
            value = owner,
            onValueChange = { owner = it },
            label = { Text("Tài khoản GitHub") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = repo,
            onValueChange = { repo = it },
            label = { Text("Tên repository") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = { scope.launch { refresh() } },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Tải lại")
        }

        Text(status, fontSize = 13.sp, color = MaterialTheme.colorScheme.secondary)

        val latest = records.lastOrNull()
        if (latest != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Giá trị mới nhất", fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Nhiệt độ", fontSize = 18.sp)
                        Text(
                            String.format("%.1f °C", latest.temperature),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Độ ẩm", fontSize = 18.sp)
                        Text(
                            String.format("%.0f %%", latest.humidity),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text("Thời điểm: ${latest.time}", fontSize = 12.sp)
                }
            }

            Text("Lịch sử đo gần nhất", fontWeight = FontWeight.Bold)
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(records.reversed()) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(item.time.drop(11).take(8))
                            Text(
                                String.format("%.1f °C  |  %.0f %%", item.temperature, item.humidity),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

suspend fun fetchGitHubData(owner: String, repo: String): Result<List<DhtRecord>> =
    withContext(Dispatchers.IO) {
        try {
            val url = URL("https://api.github.com/repos/$owner/$repo/contents/data.json")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github.raw+json")
                setRequestProperty("User-Agent", "android-dht11-monitor")
            }
            val code = conn.responseCode
            if (code != 200) {
                return@withContext Result.failure(Exception("HTTP $code"))
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        DhtRecord(
                            time = obj.optString("time", ""),
                            temperature = obj.optDouble("temperature", Double.NaN),
                            humidity = obj.optDouble("humidity", Double.NaN)
                        )
                    )
                }
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

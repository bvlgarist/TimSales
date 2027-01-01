package com.timsales.app

import android.os.Bundle
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone


/**
 * Короткие оригинальные сигналы TimSales.
 * 1 — обычное сохранение, 2 — успешная продажа, 3 — получение оплаты.
 */
private object TimSalesSounds {
    private const val SAMPLE_RATE = 44100

    fun play(kind: Int) {
        Thread {
            try {
                val notes = when (kind) {
                    2 -> listOf(
                        Note(783.99, 0.00, 0.25, 0.17),
                        Note(987.77, 0.13, 0.30, 0.16)
                    )
                    3 -> listOf(
                        Note(880.0, 0.00, 0.42, 0.13),
                        Note(1108.73, 0.00, 0.42, 0.055),
                        Note(1760.0, 0.00, 0.42, 0.013)
                    )
                    else -> listOf(
                        Note(1046.50, 0.00, 0.20, 0.16),
                        Note(1568.0, 0.00, 0.20, 0.035),
                        Note(1318.51, 0.105, 0.23, 0.14),
                        Note(1976.0, 0.105, 0.23, 0.023)
                    )
                }
                val duration = notes.maxOf { it.start + it.duration } + 0.06
                val count = (duration * SAMPLE_RATE).toInt()
                val pcm = ShortArray(count)
                notes.forEach { note ->
                    val start = (note.start * SAMPLE_RATE).toInt()
                    val length = (note.duration * SAMPLE_RATE).toInt()
                    for (i in 0 until length) {
                        val t = i.toDouble() / SAMPLE_RATE
                        val attack = minOf(1.0, t / 0.012)
                        val envelope = attack * kotlin.math.exp(-5.5 * t / note.duration)
                        val fundamental = kotlin.math.sin(2.0 * Math.PI * note.frequency * t)
                        val harmonic = kotlin.math.sin(2.0 * Math.PI * note.frequency * 2.0 * t) * 0.10
                        val sample = (fundamental + harmonic) * envelope * note.volume
                        val index = start + i
                        if (index in pcm.indices) {
                            val mixed = pcm[index].toInt() + (sample * 32767.0).toInt()
                            pcm[index] = mixed.coerceIn(-32768, 32767).toShort()
                        }
                    }
                }
                val track = AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    pcm.size * 2,
                    AudioTrack.MODE_STATIC
                )
                try {
                    track.write(pcm, 0, pcm.size)
                    track.setVolume(0.72f)
                    track.play()
                    Thread.sleep((duration * 1000).toLong() + 80)
                } finally {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                    track.release()
                }
            } catch (_: Exception) {
                // Звук не должен влиять на сохранение данных или работу приложения.
            }
        }.start()
    }

    private data class Note(
        val frequency: Double,
        val start: Double,
        val duration: Double,
        val volume: Double
    )
}

private val Bg = Color(0xFF101010)
private val Panel = Color(0xFF1D1D20)
private val Green = Color(0xFFE2AD55)
private val White = Color(0xFFF2F5F3)
private val Muted = Color(0xFF9AA69E)
private val Red = Color(0xFFFF7777)
private val MarcellusFamily = FontFamily(Font(R.font.marcellus_regular, FontWeight.Normal))

data class Product(
    val id: Int,
    val name: String,
    val buyPrice: Double,
    val sellPrice: Double
)

data class Appointment(
    val id: Int,
    val client: String,
    val date: String,
    val time: String,
    val place: String,
    val products: String,
    val status: String = "Предстоящая",
    val deliveryFee: Double = 0.0
)

data class Sale(
    val id: Int, val date: String, val productName: String, val quantity: Int,
    val buyPrice: Double, val sellPrice: Double, val deliveryFee: Double,
    val source: String = "Обычная продажа", val client: String = "", val referenceId: Int = 0
) {
    val revenue: Double
        get() = sellPrice * quantity

    val cost: Double
        get() = buyPrice * quantity

    val productProfit: Double
        get() = revenue - cost

    val totalProfit: Double
        get() = productProfit + deliveryFee
}

    
data class DebtPayment(
    val id: Int,
    val date: String,
    val amount: Double
)

data class Debt(
    val id: Int,
    val debtor: String,
    val date: String,
    val amount: Double,
    val note: String,
    val payments: List<DebtPayment> = emptyList(),
    val productsText: String = ""
) {
    val paid: Double
        get() = payments.sumOf { it.amount }

    val remaining: Double
        get() = (amount - paid).coerceAtLeast(0.0)

    val isPaid: Boolean
        get() = remaining <= 0.001
}


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (
            android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                1001
            )
        }

        setContent {
            TimSalesApp()
        }
    }
}

fun money(value: Double): String {
    return String.format(Locale.US, "%.2f", value)
}

// DatePicker stores selected days as UTC midnight. Keep this formatter in UTC
// so the calendar day is not shifted by the device's local time zone.
fun dateText(millis: Long): String {
    val formatter = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
    formatter.timeZone = TimeZone.getTimeZone("UTC")
    return formatter.format(Date(millis))
}

// Dates created from the current clock must use the device's local time zone.
fun currentLocalDateText(): String {
    return SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        .format(Date())
}

fun parseProductLines(value: String): List<Pair<String, Int>> {
    return value.replace("\\n", "\n").lines().mapNotNull { line ->
        val separator = line.lastIndexOf(" × ")
        if (separator <= 0) return@mapNotNull null
        val name = line.substring(0, separator).trim()
        val quantity = line.substring(separator + 3).trim().toIntOrNull()
        if (name.isBlank() || quantity == null || quantity <= 0) null else name to quantity
    }
}

fun dateMillis(value: String): Long {
    return try {
        val formatter = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        formatter.parse(value)?.time ?: System.currentTimeMillis()
    } catch (e: Exception) {
        System.currentTimeMillis()
    }
}

fun loadProducts(context: Context): List<Product> {
    val prefs = context.getSharedPreferences("timsales", 0)
    val json = prefs.getString("products", "[]") ?: "[]"
    val result = mutableListOf<Product>()

    try {
        val array = JSONArray(json)
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            result.add(
                Product(
                    item.getInt("id"),
                    item.getString("name"),
                    item.getDouble("buyPrice"),
                    item.getDouble("sellPrice")
                )
            )
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }

    return result
}

fun loadAppointments(context: Context): List<Appointment> {
    val prefs = context.getSharedPreferences("timsales", 0)
    val json = prefs.getString("appointments", "[]") ?: "[]"
    val result = mutableListOf<Appointment>()

    try {
        val array = JSONArray(json)
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            result.add(
                Appointment(
                    item.getInt("id"),
                    item.getString("client"),
                    item.getString("date"),
                    item.getString("time"),
                    item.getString("place"),
                    item.getString("products"),
                    item.optString("status", "Предстоящая"),
                    item.optDouble("deliveryFee", 0.0)
                )
            )
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }

    return result
}

fun loadSales(context: Context): List<Sale> {
    val prefs = context.getSharedPreferences("timsales", 0)
    val json = prefs.getString("sales", "[]") ?: "[]"
    val result = mutableListOf<Sale>()

    try {
        val array = JSONArray(json)
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            result.add(
                Sale(
                    id = item.getInt("id"),
                    date = item.getString("date"),
                    productName = item.getString("productName"),
                    quantity = item.getInt("quantity"),
                    buyPrice = item.getDouble("buyPrice"),
                    sellPrice = item.getDouble("sellPrice"),
                    deliveryFee = item.optDouble("deliveryFee", 0.0),
                    source = item.optString("source", "Обычная продажа"),
                    client = item.optString("client", ""),
                    referenceId = item.optInt("referenceId", 0)
                )
            )
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }

    return result
}

fun loadDebts(context: Context): List<Debt> {
    val prefs = context.getSharedPreferences("timsales", 0)
    val json = prefs.getString("debts", "[]") ?: "[]"
    val result = mutableListOf<Debt>()

    try {
        val array = JSONArray(json)

        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val paymentsArray = item.optJSONArray("payments") ?: JSONArray()
            val payments = mutableListOf<DebtPayment>()

            for (j in 0 until paymentsArray.length()) {
                val payment = paymentsArray.getJSONObject(j)

                payments.add(
                    DebtPayment(
                        id = payment.getInt("id"),
                        date = payment.getString("date"),
                        amount = payment.getDouble("amount")
                    )
                )
            }

            result.add(
                Debt(
                    id = item.getInt("id"),
                    debtor = item.getString("debtor"),
                    date = item.getString("date"),
                    amount = item.getDouble("amount"),
                    note = item.optString("note", ""),
                    payments = payments,
                    productsText = item.optString("productsText", "")
                )
            )
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }

    return result
}


fun saveData(
    context: Context,
    products: List<Product>,
    appointments: List<Appointment>,
    sales: List<Sale>,
    debts: List<Debt>
) {
    val productsArray = JSONArray()
    products.forEach { p ->
        productsArray.put(
            JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("buyPrice", p.buyPrice)
                put("sellPrice", p.sellPrice)
            }
        )
    }

    val appointmentsArray = JSONArray()
    appointments.forEach { a ->
        appointmentsArray.put(
            JSONObject().apply {
                put("id", a.id)
                put("client", a.client)
                put("date", a.date)
                put("time", a.time)
                put("place", a.place)
                put("products", a.products)
                put("status", a.status)
                put("deliveryFee", a.deliveryFee)
            }
        )
    }

    val salesArray = JSONArray()
    sales.forEach { s ->
        salesArray.put(
            JSONObject().apply {
                put("id", s.id)
                put("date", s.date)
                put("productName", s.productName)
                put("quantity", s.quantity)
                put("buyPrice", s.buyPrice)
                put("sellPrice", s.sellPrice)
                put("deliveryFee", s.deliveryFee)
                put("source", s.source)
                put("client", s.client)
                put("referenceId", s.referenceId)
            }
        )
    }

    val debtsArray = JSONArray()
    debts.forEach { d ->
        val paymentsArray = JSONArray()

        d.payments.forEach { p ->
            paymentsArray.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("date", p.date)
                    put("amount", p.amount)
                }
            )
        }

        debtsArray.put(
            JSONObject().apply {
                put("id", d.id)
                put("debtor", d.debtor)
                put("date", d.date)
                put("amount", d.amount)
                put("note", d.note)
                put("productsText", d.productsText)
                put("payments", paymentsArray)
            }
        )
    }

    context.getSharedPreferences("timsales", 0)
        .edit()
        .putString("products", productsArray.toString())
        .putString("appointments", appointmentsArray.toString())
        .putString("sales", salesArray.toString())
        .putString("debts", debtsArray.toString())
        .apply()
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimSalesApp() {
    val context = LocalContext.current

    val products = remember {
        mutableStateListOf<Product>().apply {
            addAll(loadProducts(context))
        }
    }

    val appointments = remember {
        mutableStateListOf<Appointment>().apply {
            addAll(loadAppointments(context))
        }
    }

    val sales = remember {
        mutableStateListOf<Sale>().apply {
            addAll(loadSales(context))
        }
    }

    val debts = remember {
    mutableStateListOf<Debt>().apply {
        addAll(loadDebts(context))
    }
    }

    var nextProductId by remember {
        mutableIntStateOf((products.maxOfOrNull { it.id } ?: 0) + 1)
    }
    var nextAppointmentId by remember {
        mutableIntStateOf((appointments.maxOfOrNull { it.id } ?: 0) + 1)
    }

    val prefs = context.getSharedPreferences("timsales", 0)

    var remindersEnabled by remember {
        mutableStateOf(
            prefs.getBoolean("remindersEnabled", true)
        )
    }

    var statsResetThroughId by remember {
        mutableIntStateOf(prefs.getInt("statsResetThroughId", 0))
    }
    var completedAppointmentsMigrated by remember {
        mutableStateOf(prefs.getBoolean("completedAppointmentsMigrated", false))
    }

    var nextSaleId by remember {
        mutableIntStateOf(
            prefs.getInt(
                "nextSaleId",
                (sales.maxOfOrNull { it.id } ?: 0) + 1
            )
        )
    }

var nextDebtId by remember {
    mutableIntStateOf(
        prefs.getInt(
            "nextDebtId",
            (debts.maxOfOrNull { it.id } ?: 0) + 1
        )
    )
}

var nextDebtPaymentId by remember {
    mutableIntStateOf(
        prefs.getInt(
            "nextDebtPaymentId",
            (debts.flatMap { it.payments }.maxOfOrNull { it.id } ?: 0) + 1
        )
    )
}


    var page by remember {
        mutableStateOf("Главная")
    }

    
LaunchedEffect(
    products.toList(),
    appointments.toList(),
    sales.toList(),
    debts.toList(),
    statsResetThroughId,
    remindersEnabled,
    nextSaleId,
    nextDebtId,
    nextDebtPaymentId,
    completedAppointmentsMigrated
) {
    if (!completedAppointmentsMigrated) {
        appointments.filter { it.status == "Завершена" }.forEach { appointment ->
            val recorded = sales.any { it.source == "Встреча" && it.referenceId == appointment.id }
            if (!recorded) {
                val matched = parseProductLines(appointment.products).mapNotNull { (name, quantity) ->
                    val product = products.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    product?.let { it to quantity }
                }
                matched.forEachIndexed { i, (product, quantity) ->
                    sales.add(Sale(nextSaleId++, appointment.date, product.name, quantity,
                        product.buyPrice, product.sellPrice,
                        if (i == 0) appointment.deliveryFee else 0.0,
                        "Встреча", appointment.client, appointment.id))
                }
                if (matched.isEmpty() && appointment.deliveryFee > 0) {
                    sales.add(Sale(nextSaleId++, appointment.date, "Доставка", 1, 0.0, 0.0,
                        appointment.deliveryFee, "Встреча", appointment.client, appointment.id))
                }
            }
        }
        completedAppointmentsMigrated = true
    }
    saveData(context, products, appointments, sales, debts)
    scheduleAppointmentReminders(context, appointments, remindersEnabled)

    prefs.edit()
        .putInt("statsResetThroughId", statsResetThroughId)
        .putBoolean("remindersEnabled", remindersEnabled)
        .putInt("nextSaleId", nextSaleId)
        .putInt("nextDebtId", nextDebtId)
        .putInt("nextDebtPaymentId", nextDebtPaymentId)
        .putBoolean("completedAppointmentsMigrated", completedAppointmentsMigrated)
        .apply()
}


    MaterialTheme(
        typography = Typography(defaultFontFamily = MarcellusFamily),
        colorScheme = darkColorScheme(
            background = Bg,
            surface = Panel,
            primary = Green,
            onPrimary = Bg,
            onBackground = White,
            onSurface = White
        )
    ) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    val pages = listOf(
                        "Главная",
                        "План",
                        "Товары",
                        "Продажи",
                        "Долги",
                        "Стата"
                    )

                    pages.forEach { item ->
                        NavigationBarItem(
                            selected = page == item,
                            onClick = { page = item },
                            icon = {
                                val iconRes = when (item) {
                                    "Главная" -> R.drawable.ic_nav_home
                                    "План" -> R.drawable.ic_nav_calendar
                                    "Товары" -> R.drawable.ic_nav_products
                                    "Продажи" -> R.drawable.ic_nav_sales
                                    "Долги" -> R.drawable.ic_nav_debts
                                    else -> R.drawable.ic_nav_stats
                                }
                                Image(
                                    painter = androidx.compose.ui.res.painterResource(iconRes),
                                    contentDescription = item,
                                    modifier = Modifier.size(36.dp),
                                    colorFilter = ColorFilter.tint(
                                        if (page == item) Green
                                        else Color(0xFF9B835F)
                                    )
                                )
                            },
                            label = {
                                Text(item, fontSize = 9.sp, maxLines = 1)
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Green,
                                selectedTextColor = Green,
                                indicatorColor = Color(0xFF3A2D1C),
                                unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .background(Bg)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                when (page) {
                    "Главная" -> HomeScreen(
    appointments = appointments,
    sales = sales.filter { it.id > statsResetThroughId },
    debts = debts,
    onOpenPlanner = { page = "План" }
)

                    "План" -> PlannerScreen(
                        appointments = appointments,
                        products = products,
                        onAdd = { client, date, time, place, productsText, deliveryFee ->
                            appointments.add(
                                Appointment(
                                    nextAppointmentId++,
                                    client,
                                    date,
                                    time,
                                    place,
                                    productsText,
                                    deliveryFee = deliveryFee
                                )
                            )
                        },
                        onUpdate = { updated ->
                            val index = appointments.indexOfFirst { it.id == updated.id }
                            if (index >= 0) appointments[index] = updated
                            if (updated.status == "Завершена") {
                                val linked = sales.filter { it.source == "Встреча" && it.referenceId == updated.id }
                                if (linked.isNotEmpty()) {
                                    linked.forEachIndexed { i, sale ->
                                        val saleIndex = sales.indexOfFirst { it.id == sale.id }
                                        if (saleIndex >= 0) sales[saleIndex] = sale.copy(
                                            deliveryFee = if (i == 0) updated.deliveryFee else 0.0
                                        )
                                    }
                                } else if (updated.deliveryFee > 0) {
                                    sales.add(Sale(nextSaleId++, updated.date, "Доставка", 1, 0.0, 0.0,
                                        updated.deliveryFee, "Встреча", updated.client, updated.id))
                                }
                            }
                        },
                        onComplete = { appointment ->
                            val recorded = sales.any { it.source == "Встреча" && it.referenceId == appointment.id }
                            if (!recorded) {
                                val matched = parseProductLines(appointment.products).mapNotNull { (name, quantity) ->
                                    val product = products.firstOrNull { it.name.equals(name, ignoreCase = true) }
                                    product?.let { it to quantity }
                                }
                                matched.forEachIndexed { i, (product, quantity) ->
                                    sales.add(Sale(nextSaleId++, appointment.date, product.name, quantity,
                                        product.buyPrice, product.sellPrice,
                                        if (i == 0) appointment.deliveryFee else 0.0,
                                        "Встреча", appointment.client, appointment.id))
                                }
                                if (matched.isEmpty() && appointment.deliveryFee > 0) {
                                    sales.add(Sale(nextSaleId++, appointment.date, "Доставка", 1, 0.0, 0.0,
                                        appointment.deliveryFee, "Встреча", appointment.client, appointment.id))
                                }
                            }
                            val index = appointments.indexOfFirst { it.id == appointment.id }
                            if (index >= 0) appointments[index] = appointment.copy(status = "Завершена")
                            if (sales.any { it.source == "Встреча" && it.referenceId == appointment.id }) TimSalesSounds.play(2)
                        },
                        remindersEnabled = remindersEnabled,
                        onRemindersEnabledChange = { remindersEnabled = it }
                    )

                    "Товары" -> ProductsScreen(
                        products = products,
                        onAdd = { name, buy, sell ->
                            products.add(
                                Product(nextProductId++, name, buy, sell)
                            )
                        },
                        onUpdate = { updated ->
                            val index = products.indexOfFirst {
                                it.id == updated.id
                            }
                            if (index >= 0) products[index] = updated
                        },
                        onDelete = { products.remove(it) }
                    )

                    "Продажи" -> SalesScreen(
                        products = products,
                        sales = sales,
                        onAdd = { name, quantity, buy, sell, delivery ->
                            sales.add(
                                Sale(
                                    nextSaleId++,
                                    currentLocalDateText(),
                                    name,
                                    quantity,
                                    buy,
                                    sell,
                                    delivery
                                )
                            )
                        },
                        onUpdate = { updated ->
                            val index = sales.indexOfFirst {
                                it.id == updated.id
                            }
                            if (index >= 0) sales[index] = updated
                        },
                        onDelete = { sales.remove(it) }
                    )

                    
"Долги" -> DebtsScreen(
    debts = debts,
    products = products,
    onAdd = { debtor, date, amount, note, productsText ->
        val debtId = nextDebtId++
        debts.add(Debt(debtId, debtor, date, amount, note, productsText = productsText))
        parseProductLines(productsText).forEach { (name, quantity) ->
            val product = products.firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (product != null) sales.add(Sale(nextSaleId++, date, product.name, quantity,
                product.buyPrice, product.sellPrice, 0.0, "В долг", debtor, debtId))
        }
        if (productsText.isNotBlank()) TimSalesSounds.play(2)
    },
    onUpdate = { updated ->
        val index = debts.indexOfFirst { it.id == updated.id }
        if (index >= 0) {
            val previous = debts[index]
            debts[index] = updated
            val linkedSales = sales.filter { it.source == "В долг" && it.referenceId == updated.id }
            if (previous.productsText != updated.productsText) {
                sales.removeAll { it.source == "В долг" && it.referenceId == updated.id }
                parseProductLines(updated.productsText).forEach { (name, quantity) ->
                    val product = products.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    if (product != null) sales.add(Sale(nextSaleId++, updated.date, product.name,
                        quantity, product.buyPrice, product.sellPrice, 0.0, "В долг", updated.debtor, updated.id))
                }
            } else {
                linkedSales.forEach { sale ->
                    val saleIndex = sales.indexOfFirst { it.id == sale.id }
                    if (saleIndex >= 0) sales[saleIndex] = sale.copy(date = updated.date, client = updated.debtor)
                }
            }
        }
    },
    onDelete = { debt -> debts.remove(debt) },
    onAddPayment = { debtId, date, amount ->
        val index = debts.indexOfFirst {
            it.id == debtId
        }
        if (index >= 0) {
            val debt = debts[index]
            debts[index] = debt.copy(
                payments = debt.payments + DebtPayment(
                    id = nextDebtPaymentId++,
                    date = date,
                    amount = amount
                )
            )
        }
    }
)


                    "Стата" -> StatisticsScreen(
    sales = sales.filter { it.id > statsResetThroughId },
    debts = debts,
    onResetStats = {
        statsResetThroughId = sales.maxOfOrNull { it.id }
            ?: statsResetThroughId
    },
    onResetSales = {
        sales.clear()
        statsResetThroughId = 0
    }
)
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    appointments: List<Appointment>,
    sales: List<Sale>,
    debts: List<Debt>,
    onOpenPlanner: () -> Unit
) {
    val upcoming = appointments.filter {
        it.status == "Предстоящая"
    }

    val revenue = sales.sumOf { it.revenue }
    val cost = sales.sumOf { it.cost }
    val delivery = sales.sumOf { it.deliveryFee }
    val profit = sales.sumOf { it.totalProfit }
    val cashReceived = sales.filter { it.source != "В долг" }.sumOf { it.revenue } + debts.sumOf { it.paid }
    val outstandingDebt = debts.sumOf { it.remaining }

    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text(
            "TimSales",
            color = Green,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )

        Text("Обзор бизнеса", color = Muted)

        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MetricCard("Выручка", revenue, Modifier.weight(1f))
            MetricCard("Прибыль", profit, Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MetricCard("Себестоимость", cost, Modifier.weight(1f))
            MetricCard("Доставка", delivery, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MetricCard("Получено денег", cashReceived, Modifier.weight(1f))
            MetricCard("Долги", outstandingDebt, Modifier.weight(1f))
        }

        Spacer(Modifier.height(5.dp))

        Text(
            "Предстоящие встречи",
            color = Green,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )

        TextButton(onClick = onOpenPlanner) {
            Text("Открыть планировщик →", color = Green)
        }

        if (upcoming.isEmpty()) {
            Text("Запланированных встреч пока нет.", color = Muted)
        } else {
            upcoming.sortedBy { dateMillis(it.date) }.forEach { appointment ->
                AppointmentCard(
                    appointment = appointment,
                    onEdit = onOpenPlanner,
                    onComplete = {},
                    onCancel = {},
                    historyMode = true
                )
            }
        }

        Text(
            "Всего продаж: ${sales.size}",
            color = Muted
        )
    }
}

@Composable
fun MetricCard(
    label: String,
    amount: Double,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(Panel, RoundedCornerShape(15.dp))
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(
            "${money(amount)} AZN",
            color = Green,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun PlannerScreen(
    appointments: SnapshotStateList<Appointment>,
    products: SnapshotStateList<Product>,
    onAdd: (String, String, String, String, String, Double) -> Unit,
    onUpdate: (Appointment) -> Unit,
    onComplete: (Appointment) -> Unit,
    remindersEnabled: Boolean,
    onRemindersEnabledChange: (Boolean) -> Unit
) {
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Appointment?>(null) }
    var selectedForDeletion by remember {
    mutableStateOf<Appointment?>(null)
    }
    var showClearHistoryConfirmation by remember { mutableStateOf(false) }

    val upcoming = appointments.filter {
        it.status == "Предстоящая"
    }

    val history = appointments.filter {
        it.status != "Предстоящая"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "Планировщик",
                color = Green,
                fontSize = 29.sp,
                fontFamily = MarcellusFamily,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Green.copy(alpha = 0.95f), Green.copy(alpha = 0.38f), Color.Transparent)
                        )
                    )
            )
        }
        Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
) {
    Column {
        Text("Напоминания за 1 час до встречи", color = White)
        Text(
            "Уведомлять о предстоящих встречах",
            color = Muted,
            fontSize = 12.sp
        )
    }

    Switch(
        checked = remindersEnabled,
        onCheckedChange = onRemindersEnabledChange
    )
        }
        Text("Предстоящие встречи: ${upcoming.size}", color = Muted)

        Button(
            onClick = {
                editing = null
                showForm = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = Green,
                contentColor = Bg
            )
        ) {
            Text("+ Добавить встречу")
        }

        if (upcoming.isEmpty()) {
            Text("Пока нет запланированных встреч.", color = Muted)
        }

        upcoming.sortedBy { dateMillis(it.date) }.forEach { appointment ->
            AppointmentCard(
                appointment = appointment,
                onEdit = {
                    editing = appointment
                    showForm = true
                },
                onComplete = { onComplete(appointment) },
                onCancel = {
                    onUpdate(appointment.copy(status = "Отменена"))
                }
            )
        }

        
        if (history.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "История",
                    color = Green,
                    fontSize = 23.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp
                )
                OutlinedButton(
                    onClick = { showClearHistoryConfirmation = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Red)
                ) {
                    Text("Очистить историю", fontSize = 12.sp)
                }
            }

            history.forEach { appointment ->
                AppointmentCard(
                    appointment = appointment,
                    onEdit = {
                        editing = appointment
                        showForm = true
                    },
                    onComplete = {},
                    onCancel = {},
                    historyMode = true,
                    onLongPress = {
                        selectedForDeletion = appointment
                    }
                )
            }
        }

    
    if (showForm) {
        AppointmentForm(
            initial = editing,
            products = products,
            onDismiss = { showForm = false },
            onSave = { client, date, time, place, productsText, deliveryFee ->
                TimSalesSounds.play(1)
                if (editing == null) {
                    onAdd(client, date, time, place, productsText, deliveryFee)
                } else {
                    onUpdate(
                        editing!!.copy(
                            client = client,
                            date = date,
                            time = time,
                            place = place,
                            products = productsText,
                            deliveryFee = deliveryFee
                        )
                    )
                }
                showForm = false
            }
        )
    }

    if (showClearHistoryConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirmation = false },
            title = { Text("Очистить историю") },
            text = {
                Text("Удалить все завершённые и отменённые встречи из истории? Предстоящие встречи и записи о продажах останутся без изменений.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        appointments.removeAll { it.status != "Предстоящая" }
                        showClearHistoryConfirmation = false
                    }
                ) {
                    Text("Очистить", color = Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirmation = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (selectedForDeletion != null) {
        AlertDialog(
            onDismissRequest = {
                selectedForDeletion = null
            },
            title = {
                Text("Удалить из истории")
            },
            text = {
                Text("Удалить встречу с клиентом ${selectedForDeletion!!.client}?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedForDeletion?.let {
    appointments.remove(it)
}
selectedForDeletion = null
                    }
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        selectedForDeletion = null
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }
    }
}



@Composable
fun AppointmentCard(
    appointment: Appointment,
    onEdit: () -> Unit,
    onComplete: () -> Unit,
    onCancel: () -> Unit,
    historyMode: Boolean = false,
    onLongPress: () -> Unit = {}
) {
    Column(
    modifier = Modifier
        .fillMaxWidth()
        .pointerInput(appointment.id) {
            detectTapGestures(
                onLongPress = {
                    if (historyMode) {
                        onLongPress()
                    }
                }
            )
        }
        .background(Panel, RoundedCornerShape(16.dp))
        .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            appointment.client,
            color = Green,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            "${appointment.date}  •  ${appointment.time}",
            color = White
        )

        
        if (appointment.place.isNotBlank()) {
            Text("Место: ${appointment.place}", color = Muted)
        }

        if (appointment.products.isNotBlank()) {
            Text("Товары: ${appointment.products}", color = Muted)
        }
        if (appointment.deliveryFee > 0) {
            Text("Доставка: ${money(appointment.deliveryFee)} AZN", color = Green)
        }

        Text("Статус: ${appointment.status}", color = Muted)

        if (!historyMode) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Изменить", fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = onComplete,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Готово", fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Отмена", fontSize = 11.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppointmentForm(
    initial: Appointment?,
    products: List<Product>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, Double) -> Unit
) {
    var client by remember(initial) {
        mutableStateOf(initial?.client ?: "")
    }
    var selectedDate by remember(initial) {
        mutableLongStateOf(
            dateMillis(initial?.date ?: currentLocalDateText())
        )
    }
    val defaultTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    val initialTime = initial?.time?.takeIf { it.matches(Regex("\\d{2}:\\d{2}")) }
        ?: defaultTime
    var selectedHour by remember(initial) {
        mutableIntStateOf(initialTime.substringBefore(":").toIntOrNull()?.coerceIn(0, 23) ?: 0)
    }
    var selectedMinute by remember(initial) {
        mutableIntStateOf(initialTime.substringAfter(":").toIntOrNull()?.coerceIn(0, 59) ?: 0)
    }
    var place by remember(initial) {
        mutableStateOf(initial?.place ?: "")
    }
    var productsText by remember(initial) {
        mutableStateOf(initial?.products ?: "")
    }
    val deliveryOptions = listOf("---") + (1..10).map { it.toString() }
    var selectedDelivery by remember(initial) {
        mutableStateOf(initial?.deliveryFee?.toInt()?.takeIf { it in 1..10 && initial.deliveryFee == it.toDouble() }?.toString() ?: "---")
    }
    var deliveryMenuExpanded by remember { mutableStateOf(false) }
    var showCalendar by remember { mutableStateOf(false) }
    var showProductPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = {
            Text(
                if (initial == null) "Новая встреча" else "Изменить встречу",
                color = Green
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                FormField(
                    "Имя клиента",
                    client,
                    capitalization = KeyboardCapitalization.Words
                ) {
                    client = it.replaceFirstChar { first ->
                        first.titlecase(Locale.getDefault())
                    }
                }

                OutlinedButton(
                    onClick = { showCalendar = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Дата: ${dateText(selectedDate)}", color = Green)
                }

                Text("Время встречи", color = White, fontWeight = FontWeight.SemiBold)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Часы",
                            color = Muted,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            fontSize = 12.sp
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            (0..23).forEach { hour ->
                                Text(
                                    text = String.format(Locale.US, "%02d", hour),
                                    color = if (selectedHour == hour) Green else White,
                                    fontWeight = if (selectedHour == hour) FontWeight.Bold else FontWeight.Normal,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (selectedHour == hour) Color(0xFF263B30) else Color.Transparent,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { selectedHour = hour }
                                        .padding(vertical = 7.dp)
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Минуты",
                            color = Muted,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            fontSize = 12.sp
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            (0..59).forEach { minute ->
                                Text(
                                    text = String.format(Locale.US, "%02d", minute),
                                    color = if (selectedMinute == minute) Green else White,
                                    fontWeight = if (selectedMinute == minute) FontWeight.Bold else FontWeight.Normal,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (selectedMinute == minute) Color(0xFF263B30) else Color.Transparent,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { selectedMinute = minute }
                                        .padding(vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    "Выбрано: " + String.format(Locale.US, "%02d:%02d", selectedHour, selectedMinute),
                    color = Green,
                    fontWeight = FontWeight.Bold
                )

                FormField("Место встречи", place) {
                    place = it
                }

                Text("Доставка", color = White, fontWeight = FontWeight.SemiBold)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { deliveryMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(selectedDelivery, color = Green)
                        Spacer(Modifier.weight(1f))
                        Text("⌄", color = Muted)
                    }
                    DropdownMenu(
                        expanded = deliveryMenuExpanded,
                        onDismissRequest = { deliveryMenuExpanded = false },
                        modifier = Modifier.background(Panel)
                    ) {
                        deliveryOptions.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        option,
                                        color = if (selectedDelivery == option) Green else White
                                    )
                                },
                                onClick = {
                                    selectedDelivery = option
                                    deliveryMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Text("Товары и количество", color = White, fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = { showProductPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (products.isEmpty()) "Каталог товаров пуст" else "Выбрать из каталога (${products.size})",
                        color = Green
                    )
                }
                FormField(
                    "Выбранные товары (можно изменить вручную)",
                    productsText,
                    singleLine = false
                ) {
                    productsText = it
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val deliveryFee = selectedDelivery.toDoubleOrNull() ?: 0.0
                    if (client.isNotBlank()) {
                        onSave(
                            client.trim(),
                            dateText(selectedDate),
                            String.format(Locale.US, "%02d:%02d", selectedHour, selectedMinute),
                            place.trim(),
                            productsText.trim(),
                            deliveryFee
                        )
                    }
                }
            ) {
                Text("Сохранить", color = Green)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Назад", color = Muted)
            }
        }
    )

    if (showProductPicker) {
        AlertDialog(
            onDismissRequest = { showProductPicker = false },
            containerColor = Panel,
            title = { Text("Выбрать товары", color = Green) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (products.isEmpty()) {
                        Text("Сначала добавь товары в разделе «Товары».", color = Muted)
                    } else {
                        products.forEach { product ->
                            OutlinedButton(
                                onClick = {
                                    val lines = productsText
                                        .replace("\\n", "\n")
                                        .lines()
                                        .map { it.trim() }
                                        .filter { it.isNotBlank() }
                                        .toMutableList()
                                    val existingIndex = lines.indexOfFirst { line ->
                                        val separatorIndex = line.lastIndexOf(" × ")
                                        separatorIndex > 0 &&
                                            line.substring(0, separatorIndex).trim() == product.name
                                    }

                                    if (existingIndex >= 0) {
                                        val currentLine = lines[existingIndex]
                                        val quantity = currentLine
                                            .substringAfterLast(" × ")
                                            .toIntOrNull() ?: 1
                                        lines[existingIndex] = "${product.name} × ${quantity + 1}"
                                    } else {
                                        lines.add("${product.name} × 1")
                                    }

                                    productsText = lines.joinToString("\n")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(product.name, color = Green)
                                    Text(
                                        "Продажа: ${money(product.sellPrice)} AZN",
                                        color = Muted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProductPicker = false }) {
                    Text("Готово", color = Green)
                }
            }
        )
    }

    if (showCalendar) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate
        )

        DatePickerDialog(
            onDismissRequest = { showCalendar = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            selectedDate = it
                        }
                        showCalendar = false
                    }
                ) {
                    Text("Выбрать", color = Green)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCalendar = false }) {
                    Text("Назад", color = Muted)
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
fun ProductsScreen(
    products: SnapshotStateList<Product>,
    onAdd: (String, Double, Double) -> Unit,
    onUpdate: (Product) -> Unit,
    onDelete: (Product) -> Unit
) {
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Product?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text(
            "Справочник товаров",
            color = Green,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Text("${products.size} товаров сохранено", color = Muted)

        Button(
            onClick = {
                editing = null
                showForm = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = Green,
                contentColor = Bg
            )
        ) {
            Text("+ Добавить товар")
        }

        if (products.isEmpty()) {
            Text("Пока товаров нет.", color = Muted)
        }

        products.forEach { product ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(16.dp))
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    product.name,
                    color = Green,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Text("Закупка: ${money(product.buyPrice)} AZN", color = White)
                Text("Продажа: ${money(product.sellPrice)} AZN", color = White)

                Text(
                    "Прибыль с единицы: ${money(product.sellPrice - product.buyPrice)} AZN",
                    color = Green
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            editing = product
                            showForm = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Изменить")
                    }

                    OutlinedButton(
                        onClick = { onDelete(product) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Red
                        )
                    ) {
                        Text("Удалить")
                    }
                }
            }
        }
    }

    if (showForm) {
        ProductForm(
            initial = editing,
            onDismiss = { showForm = false },
            onSave = { name, buy, sell ->
                TimSalesSounds.play(1)
                if (editing == null) {
                    onAdd(name, buy, sell)
                } else {
                    onUpdate(
                        editing!!.copy(
                            name = name,
                            buyPrice = buy,
                            sellPrice = sell
                        )
                    )
                }
                showForm = false
            }
        )
    }
}

@Composable
fun ProductForm(
    initial: Product?,
    onDismiss: () -> Unit,
    onSave: (String, Double, Double) -> Unit
) {
    var name by remember(initial) {
        mutableStateOf(initial?.name ?: "")
    }
    var buyPrice by remember(initial) {
        mutableStateOf(initial?.buyPrice?.toString() ?: "")
    }
    var sellPrice by remember(initial) {
        mutableStateOf(initial?.sellPrice?.toString() ?: "")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = {
            Text(
                if (initial == null) "Новый товар" else "Изменить товар",
                color = Green
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FormField("Название товара", name) {
                    name = it
                }
                FormField(
                    "Цена закупки (AZN)",
                    buyPrice,
                    keyboardType = KeyboardType.Decimal
                ) {
                    buyPrice = it
                }
                FormField(
                    "Цена продажи (AZN)",
                    sellPrice,
                    keyboardType = KeyboardType.Decimal
                ) {
                    sellPrice = it
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val buy = buyPrice.replace(",", ".").toDoubleOrNull()
                    val sell = sellPrice.replace(",", ".").toDoubleOrNull()

                    if (
                        name.isNotBlank() &&
                        buy != null && sell != null &&
                        buy >= 0 && sell >= 0
                    ) {
                        onSave(name.trim(), buy, sell)
                    }
                }
            ) {
                Text("Сохранить", color = Green)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Назад", color = Muted)
            }
        }
    )
}

@Composable
fun SalesScreen(
    products: SnapshotStateList<Product>,
    sales: SnapshotStateList<Sale>,
    onAdd: (String, Int, Double, Double, Double) -> Unit,
    onUpdate: (Sale) -> Unit,
    onDelete: (Sale) -> Unit
) {
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Sale?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Продажи",
            color = Green,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold
        )

        Text("Всего операций: ${sales.size}", color = Muted)

        Button(
            onClick = {
                editing = null
                showForm = true
            },
            enabled = products.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = Green,
                contentColor = Bg
            )
        ) {
            Text("+ Добавить продажу")
        }

        if (products.isEmpty()) {
            Text("Сначала добавь товары в справочник.", color = Muted)
        }

        if (sales.isEmpty()) {
            Text("История продаж пока пуста.", color = Muted)
        }

        sales.forEach { sale ->
            SaleCard(
                sale = sale,
                onEdit = {
                    editing = sale
                    showForm = true
                },
                onDelete = { onDelete(sale) }
            )
        }
    }

    if (showForm) {
        SaleForm(
            products = products,
            initial = editing,
            onDismiss = { showForm = false },
            onSave = { name, quantity, buy, sell, delivery ->
                if (editing == null) {
                    TimSalesSounds.play(2)
                    onAdd(name, quantity, buy, sell, delivery)
                } else {
                    onUpdate(
                        editing!!.copy(
                            productName = name,
                            quantity = quantity,
                            buyPrice = buy,
                            sellPrice = sell,
                            deliveryFee = delivery
                        )
                    )
                }
                showForm = false
            }
        )
    }
}

@Composable
fun SaleCard(
    sale: Sale,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            sale.productName,
            color = Green,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )

        Text("Дата: ${sale.date}", color = Muted)
        if (sale.source != "Обычная продажа") {
            Text("Источник: ${sale.source}", color = Green, fontWeight = FontWeight.SemiBold)
            if (sale.client.isNotBlank()) Text("Клиент: ${sale.client}", color = Muted)
        }
        Text("Количество: ${sale.quantity}", color = White)
        Text("Выручка: ${money(sale.revenue)} AZN", color = White)
        Text("Себестоимость: ${money(sale.cost)} AZN", color = White)
        Text("Прибыль товара: ${money(sale.productProfit)} AZN", color = Green)
        Text("Доставка: ${money(sale.deliveryFee)} AZN", color = White)

        Text(
            "Итого прибыль: ${money(sale.totalProfit)} AZN",
            color = Green,
            fontWeight = FontWeight.Bold
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onEdit,
                modifier = Modifier.weight(1f)
            ) {
                Text("Изменить")
            }

            OutlinedButton(
                onClick = onDelete,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Red
                )
            ) {
                Text("Удалить")
            }
        }
    }
}

@Composable
fun SaleForm(
    products: List<Product>,
    initial: Sale?,
    onDismiss: () -> Unit,
    onSave: (String, Int, Double, Double, Double) -> Unit
) {
    var selectedName by remember(initial, products) {
        mutableStateOf(
            initial?.productName ?: products.firstOrNull()?.name.orEmpty()
        )
    }

    val selectedProduct = products.firstOrNull {
        it.name == selectedName
    }

    var quantity by remember(initial) {
        mutableStateOf(initial?.quantity?.toString() ?: "1")
    }

    var buyPrice by remember(initial, selectedProduct) {
        mutableStateOf(
            initial?.buyPrice?.toString()
                ?: selectedProduct?.buyPrice?.toString().orEmpty()
        )
    }

    var sellPrice by remember(initial, selectedProduct) {
        mutableStateOf(
            initial?.sellPrice?.toString()
                ?: selectedProduct?.sellPrice?.toString().orEmpty()
        )
    }

    var delivery by remember(initial) {
        mutableStateOf(initial?.deliveryFee?.toString() ?: "0")
    }

    var expanded by remember { mutableStateOf(false) }

    val qty = quantity.toIntOrNull() ?: 0
    val buy = buyPrice.replace(",", ".").toDoubleOrNull() ?: 0.0
    val sell = sellPrice.replace(",", ".").toDoubleOrNull() ?: 0.0
    val deliveryAmount = delivery.replace(",", ".").toDoubleOrNull() ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = {
            Text(
                if (initial == null) "Новая продажа" else "Изменить продажу",
                color = Green
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 450.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box {
                    OutlinedButton(
                        onClick = { expanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(selectedName.ifBlank { "Выбрать товар" }, color = Green)
                    }

                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        products.forEach { product ->
                            DropdownMenuItem(
                                text = { Text(product.name) },
                                onClick = {
                                    selectedName = product.name
                                    buyPrice = product.buyPrice.toString()
                                    sellPrice = product.sellPrice.toString()
                                    expanded = false
                                }
                            )
                        }
                    }
                }

                FormField(
                    "Количество",
                    quantity,
                    keyboardType = KeyboardType.Number
                ) {
                    quantity = it
                }

                FormField(
                    "Закупочная цена за единицу",
                    buyPrice,
                    keyboardType = KeyboardType.Decimal
                ) {
                    buyPrice = it
                }

                FormField(
                    "Цена продажи за единицу",
                    sellPrice,
                    keyboardType = KeyboardType.Decimal
                ) {
                    sellPrice = it
                }

                FormField(
                    "Доставка (AZN, если была)",
                    delivery,
                    keyboardType = KeyboardType.Decimal
                ) {
                    delivery = it
                }

                HorizontalDivider(color = Muted)

                Text("Выручка: ${money(sell * qty)} AZN", color = White)
                Text("Себестоимость: ${money(buy * qty)} AZN", color = White)
                Text(
                    "Прибыль товара: ${money((sell - buy) * qty)} AZN",
                    color = Green
                )
                Text(
                    "Общая прибыль с доставкой: ${
                        money((sell - buy) * qty + deliveryAmount)
                    } AZN",
                    color = Green,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (
                        selectedName.isNotBlank() &&
                        qty > 0 &&
                        buy >= 0 &&
                        sell >= 0 &&
                        deliveryAmount >= 0
                    ) {
                        onSave(
                            selectedName,
                            qty,
                            buy,
                            sell,
                            deliveryAmount
                        )
                    }
                }
            ) {
                Text("Сохранить", color = Green)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Назад", color = Muted)
            }
        }
    )
}

@Composable
fun StatisticsScreen(
    sales: List<Sale>,
    debts: List<Debt>,
    onResetStats: () -> Unit,
    onResetSales: () -> Unit
) {
    var showStatsDialog by remember { mutableStateOf(false) }
    var showSalesDialog by remember { mutableStateOf(false) }

    val revenue = sales.sumOf { it.revenue }
    val cost = sales.sumOf { it.cost }
    val productProfit = sales.sumOf { it.productProfit }
    val delivery = sales.sumOf { it.deliveryFee }
    val totalProfit = sales.sumOf { it.totalProfit }
    val cashReceived = sales.filter { it.source != "В долг" }.sumOf { it.revenue } + debts.sumOf { it.paid }
    val outstandingDebt = debts.sumOf { it.remaining }

    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text(
            "Статистика",
            color = Green,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold
        )

        Text("Продаж в текущей статистике: ${sales.size}", color = Muted)

        StatisticRow("Выручка от товаров", revenue)
        StatisticRow("Себестоимость товаров", cost)
        StatisticRow("Прибыль от товаров", productProfit)
        StatisticRow("Доход от доставки", delivery)

        HorizontalDivider(color = Muted)

        StatisticRow("Общая прибыль", totalProfit, true)
        StatisticRow("Получено денег", cashReceived)
        StatisticRow("Остаток долгов", outstandingDebt)

        Spacer(Modifier.height(10.dp))

        Button(
            onClick = { showStatsDialog = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = Green,
                contentColor = Bg
            )
        ) {
            Text("Обнулить статистику")
        }

        OutlinedButton(
            onClick = { showSalesDialog = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = Red
            )
        ) {
            Text("Обнулить продажи")
        }

        Text(
            "Сброс статистики сохраняет историю продаж. " +
                "Удаление продаж стирает всю историю.",
            color = Muted,
            fontSize = 12.sp
        )
    }

    if (showStatsDialog) {
        AlertDialog(
            onDismissRequest = { showStatsDialog = false },
            containerColor = Panel,
            title = {
                Text("Обнулить статистику?", color = Green)
            },
            text = {
                Text(
                    "Показатели обнулятся. История продаж останется " +
                        "в разделе «Продажи»."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetStats()
                        showStatsDialog = false
                    }
                ) {
                    Text("Обнулить", color = Green)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStatsDialog = false }) {
                    Text("Отмена", color = Muted)
                }
            }
        )
    }

    if (showSalesDialog) {
        AlertDialog(
            onDismissRequest = { showSalesDialog = false },
            containerColor = Panel,
            title = {
                Text("Удалить все продажи?", color = Red)
            },
            text = {
                Text(
                    "Вся история продаж будет удалена без возможности " +
                        "восстановления. Товары и долги останутся."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetSales()
                        showSalesDialog = false
                    }
                ) {
                    Text("Удалить всё", color = Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSalesDialog = false }) {
                    Text("Отмена", color = Muted)
                }
            }
        )
    }
}


@Composable
fun StatisticRow(
    label: String,
    amount: Double,
    highlight: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(12.dp))
            .padding(14.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            color = if (highlight) Green else White,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal
        )

        Text(
            "${money(amount)} AZN",
            color = Green,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun FormField(
    label: String,
    value: String,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = capitalization
        )
    )
}


@Composable
fun DebtsScreen(
    debts: SnapshotStateList<Debt>,
    products: SnapshotStateList<Product>,
    onAdd: (String, String, Double, String, String) -> Unit,
    onUpdate: (Debt) -> Unit,
    onDelete: (Debt) -> Unit,
    onAddPayment: (Int, String, Double) -> Unit
) {
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Debt?>(null) }
    var paymentDebt by remember { mutableStateOf<Debt?>(null) }

    val totalRemaining = debts.sumOf { it.remaining }

    Column(
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Text(
            "Учёт задолженностей",
            color = Green,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            "Всего записей: ${debts.size}",
            color = Muted
        )

        Text(
            "Остаток всех долгов: ${money(totalRemaining)} AZN",
            color = Green,
            fontWeight = FontWeight.Bold
        )

        Button(
            onClick = {
                editing = null
                showForm = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = Green,
                contentColor = Bg
            )
        ) {
            Text("+ Добавить долг")
        }

        if (debts.isEmpty()) {
            Text("Задолженностей пока нет.", color = Muted)
        }

        debts.forEach { debt ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(16.dp))
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    debt.debtor,
                    color = Green,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Text("Дата: ${debt.date}", color = Muted)
                if (debt.productsText.isNotBlank()) {
                    Text("Товары:", color = Green, fontWeight = FontWeight.SemiBold)
                    parseProductLines(debt.productsText).forEach { (name, quantity) ->
                        Text("${name} × ${quantity}", color = White)
                    }
                }
                Text("Первоначальный долг: ${money(debt.amount)} AZN", color = White)
                Text("Оплачено: ${money(debt.paid)} AZN", color = White)

                Text(
                    "Осталось: ${money(debt.remaining)} AZN",
                    color = if (debt.isPaid) Green else White,
                    fontWeight = FontWeight.Bold
                )

                if (debt.note.isNotBlank()) {
                    Text("Примечание: ${debt.note}", color = Muted)
                }

                Text(
                    if (debt.isPaid) "Полностью оплачено" else "Есть задолженность",
                    color = if (debt.isPaid) Green else Red
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!debt.isPaid) {
                        OutlinedButton(
                            onClick = { paymentDebt = debt },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Платёж")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            editing = debt
                            showForm = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Изменить")
                    }

                    OutlinedButton(
                        onClick = { onDelete(debt) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Red
                        )
                    ) {
                        Text("Удалить")
                    }
                }

                if (debt.payments.isNotEmpty()) {
                    Text(
                        "История платежей:",
                        color = Green,
                        fontWeight = FontWeight.Bold
                    )

                    debt.payments.forEach { payment ->
                        Text(
                            "${payment.date} — ${money(payment.amount)} AZN",
                            color = Muted
                        )
                    }
                }
            }
        }
    }

    if (showForm) {
        DebtForm(
            initial = editing,
            products = products,
            onDismiss = { showForm = false },
            onSave = { debtor, date, amount, note, productsText ->
                TimSalesSounds.play(1)
                if (editing == null) {
                    onAdd(debtor, date, amount, note, productsText)
                } else {
                    onUpdate(
                        editing!!.copy(
                            debtor = debtor,
                            date = date,
                            amount = amount,
                            note = note,
                            productsText = productsText
                        )
                    )
                }
                showForm = false
            }
        )
    }

    paymentDebt?.let { debt ->
        PaymentForm(
            remaining = debt.remaining,
            onDismiss = { paymentDebt = null },
            onSave = { date, amount ->
                TimSalesSounds.play(3)
                onAddPayment(debt.id, date, amount)
                paymentDebt = null
            }
        )
    }
}


@Composable
fun DebtForm(
    initial: Debt?,
    products: List<Product>,
    onDismiss: () -> Unit,
    onSave: (String, String, Double, String, String) -> Unit
) {
    var debtor by remember(initial) {
        mutableStateOf(initial?.debtor ?: "")
    }
    var date by remember(initial) {
        mutableStateOf(initial?.date ?: currentLocalDateText())
    }
    var amount by remember(initial) {
        mutableStateOf(initial?.amount?.toString() ?: "")
    }
    var note by remember(initial) { mutableStateOf(initial?.note ?: "") }
    var productsText by remember(initial) { mutableStateOf(initial?.productsText ?: "") }
    var showProductPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = {
            Text(
                if (initial == null) "Новый долг" else "Изменить долг",
                color = Green
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 450.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FormField("Имя должника", debtor) {
                    debtor = it
                }
                FormField("Дата (дд.мм.гггг)", date) {
                    date = it
                }
                FormField(
                    "Сумма долга (AZN, если без списка товаров)",
                    amount,
                    keyboardType = KeyboardType.Decimal
                ) {
                    amount = it
                }
                Text("Товары и количество", color = White, fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { showProductPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Выбрать товары из каталога", color = Green)
                }
                FormField("Список товаров (название × количество)", productsText, singleLine = false) { productsText = it }
                if (productsText.isNotBlank()) {
                    val calculatedTotal = parseProductLines(productsText).sumOf { (name, qty) ->
                        (products.firstOrNull { it.name.equals(name, ignoreCase = true) }?.sellPrice ?: 0.0) * qty
                    }
                    Text("Стоимость выбранных товаров: ${money(calculatedTotal)} AZN", color = Green)
                }
                FormField("Примечание", note, singleLine = false) { note = it }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val enteredAmount = amount.replace(",", ".").toDoubleOrNull()
                    val itemLines = parseProductLines(productsText)
                    val matchedCount = itemLines.count { (name, _) ->
                        products.any { it.name.equals(name, ignoreCase = true) }
                    }
                    val itemTotal = itemLines.sumOf { (name, qty) ->
                        (products.firstOrNull { it.name.equals(name, ignoreCase = true) }?.sellPrice ?: 0.0) * qty
                    }
                    val finalAmount = if (productsText.isNotBlank()) {
                        if (initial != null && productsText.trim() == initial.productsText.trim()) initial.amount else itemTotal
                    } else enteredAmount ?: 0.0

                    if (debtor.isNotBlank() && date.isNotBlank() && finalAmount > 0 &&
                        (productsText.isBlank() || (itemLines.isNotEmpty() && matchedCount == itemLines.size)) &&
                        (initial == null || finalAmount >= initial.paid)) {
                        onSave(debtor.trim(), date.trim(), finalAmount, note.trim(), productsText.trim())
                    }
                }
            ) {
                Text("Сохранить", color = Green)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Назад", color = Muted)
            }
        }
    )

    if (showProductPicker) {
        AlertDialog(
            onDismissRequest = { showProductPicker = false },
            containerColor = Panel,
            title = { Text("Товары в долг", color = Green) },
            text = {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (products.isEmpty()) Text("Сначала добавь товары в каталог.", color = Muted)
                    products.forEach { product ->
                        OutlinedButton(onClick = {
                            val lines = productsText.replace("\\n", "\n").lines()
                                .map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
                            val index = lines.indexOfFirst { line ->
                                val split = line.lastIndexOf(" × ")
                                split > 0 && line.substring(0, split).trim() == product.name
                            }
                            if (index >= 0) {
                                val current = lines[index]
                                val qty = current.substringAfterLast(" × ").toIntOrNull() ?: 1
                                lines[index] = "${product.name} × ${qty + 1}"
                            } else lines.add("${product.name} × 1")
                            productsText = lines.joinToString("\n")
                        }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(product.name, color = Green)
                                Text("Цена: ${money(product.sellPrice)} AZN", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showProductPicker = false }) { Text("Готово", color = Green) } }
        )
    }
}

@Composable
fun PaymentForm(
    remaining: Double,
    onDismiss: () -> Unit,
    onSave: (String, Double) -> Unit
) {
    var date by remember {
        mutableStateOf(currentLocalDateText())
    }
    var amount by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("Новый платёж", color = Green) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Остаток долга: ${money(remaining)} AZN",
                    color = White
                )

                FormField("Дата (дд.мм.гггг)", date) {
                    date = it
                }

                FormField(
                    "Сумма платежа (AZN)",
                    amount,
                    keyboardType = KeyboardType.Decimal
                ) {
                    amount = it
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val value = amount.replace(",", ".").toDoubleOrNull()

                if (
                    date.isNotBlank() &&
                    value != null &&
                    value > 0 &&
                    value <= remaining
                ) {
                    onSave(date.trim(), value)
                }
            }) {
                Text("Сохранить", color = Green)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Назад", color = Muted)
            }
        }
    )
}

@Composable
fun SimpleScreen(
    title: String,
    description: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            title,
            color = Green,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(description, color = Muted, fontSize = 15.sp)
    }
}


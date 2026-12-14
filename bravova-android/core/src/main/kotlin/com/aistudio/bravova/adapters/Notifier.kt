package com.aistudio.bravova.adapters

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aistudio.bravova.core.R
import com.aistudio.bravova.domain.FulfillmentMode
import com.aistudio.bravova.domain.Order
import com.aistudio.bravova.domain.OrderProgress
import com.aistudio.bravova.domain.Ports
import com.aistudio.bravova.domain.Restock
import com.aistudio.bravova.domain.load
import com.aistudio.bravova.domain.save
import com.aistudio.bravova.domain.Dates
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.roundToInt

/** Aviso que ya llegó (o va a llegar), para la pantalla "Avisos" */
@Serializable
data class AppNotice(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    /** Cuándo llega (milisegundos desde 1970) */
    val date: Long,
    val orderId: String? = null,
)

/**
 * Avisos locales (sin servidor): las etapas estimadas del pedido se programan al confirmarlo con
 * AlarmManager y llegan aunque BravoVa esté cerrada. La pantalla "Avisos" muestra los que ya llegaron.
 */
object Notifier {
    private const val CHANNEL_ORDERS = "pedidos"
    private const val CHANNEL_LIVE = "pedido_en_vivo"
    private const val CHANNEL_RESTOCK = "reponer"
    /** Un solo aviso de "se te está acabando" pendiente a la vez: cada vez se reemplaza */
    private const val RESTOCK_CODE = 0x5E7AC0
    private const val FEED_KEY = "avisos"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ORDERS, "Avisos del pedido", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Cuando tu pedido se prepara, sale y llega" },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_LIVE, "Pedido en curso", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "El estado del pedido mientras BravoVa está abierta" },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_RESTOCK, "Se te está acabando", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Cuando algo que compras seguido está por acabarse, según tus pedidos" },
        )
    }

    fun canNotify(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Programa "preparando", "en camino" y "entregado/listo" según las estimaciones del pedido */
    fun schedule(context: Context, order: Order, enabled: Boolean) {
        // Sin conexión no se programa nada: se hace cuando el pedido se confirme
        if (!enabled || order.isWaitingForConnection) return
        val track = OrderProgress(order)
        val items = buildList {
            add(Triple(order.startedAt + 120_000, "Preparando tu pedido", "Estamos armando tu pedido ${order.id}."))
            if (order.mode == FulfillmentMode.DELIVERY) {
                add(Triple(order.startedAt + (OrderProgress.PREP_MINUTES * 60_000).roundToInt(), "Tu pedido va en camino",
                    "Llega cerca de las ${Dates.time(track.arrival)}."))
            }
            val pickup = order.mode == FulfillmentMode.PICKUP
            add(Triple(track.arrival, if (pickup) "Listo para recoger" else "Pedido entregado",
                if (pickup) "Tu pedido ${order.id} está listo en ${order.branch}." else "¿Cómo te fue? Califica tu entrega en Mis pedidos."))
        }
        val alarms = context.getSystemService(AlarmManager::class.java)
        val feed = load().toMutableList()
        items.forEachIndexed { i, (date, title, body) ->
            val intent = Intent(context, NoticeReceiver::class.java)
                .putExtra("title", title).putExtra("body", body).putExtra("order", order.id).putExtra("id", requestCode(order.id, i))
            val pending = PendingIntent.getBroadcast(context, requestCode(order.id, i), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(date, System.currentTimeMillis() + 1_000), pending)
            feed.add(0, AppNotice(title = title, body = body, date = date, orderId = order.id))
        }
        save(feed.take(60))
    }

    /** Pedido borrado: sus avisos pendientes ya no deben llegar */
    fun cancel(context: Context, order: Order) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        repeat(3) { i ->
            val pending = PendingIntent.getBroadcast(context, requestCode(order.id, i), Intent(context, NoticeReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            pending?.let(alarms::cancel)
        }
        NotificationManagerCompat.from(context).cancel(liveId(order.id))
        save(load().filter { it.orderId != order.id })
    }

    /**
     * "Se te está acabando": deja programado solo el próximo aviso (reemplaza el anterior). Se
     * recalcula al abrir la app y con cada pedido, así que siempre va con el historial al día.
     */
    fun scheduleRestock(context: Context, reminder: Restock.Reminder?, enabled: Boolean) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        PendingIntent.getBroadcast(context, RESTOCK_CODE, Intent(context, RestockReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let(alarms::cancel)
        if (!enabled || reminder == null) return
        val names = reminder.skus.mapNotNull { Catalog.shared.product(it)?.name }
        val first = names.firstOrNull() ?: return
        val body = when (names.size) {
            1 -> "$first. Tócalo para pedirlo de nuevo."
            else -> "$first y ${names.size - 1} más. Tócalo para pedirlos de nuevo."
        }
        val intent = Intent(context, RestockReceiver::class.java)
            .putExtra("title", "Se te está acabando").putExtra("body", body).putExtra("store", reminder.store)
        val pending = PendingIntent.getBroadcast(context, RESTOCK_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(reminder.at, System.currentTimeMillis() + 1_000), pending)
    }

    internal fun postRestock(context: Context, title: String, body: String, store: String) {
        if (!canNotify(context)) return
        fun link(add: Boolean, code: Int) = PendingIntent.getActivity(
            context, code,
            Intent(Intent.ACTION_VIEW, Uri.parse("bravova://reponer?tienda=$store" + if (add) "&agregar=1" else "")).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_RESTOCK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(link(add = false, code = RESTOCK_CODE + 1))
            // Recompra en un toque: abre BravoVa con todo en el carrito, listo para revisar y pagar
            .addAction(0, "Añadir al carrito", link(add = true, code = RESTOCK_CODE + 2))
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(RESTOCK_CODE, notification)
    }

    fun load(): List<AppNotice> = Ports.persistence.load<List<AppNotice>>(FEED_KEY).orEmpty()

    fun save(feed: List<AppNotice>) = Ports.persistence.save(feed, FEED_KEY)

    private fun requestCode(orderId: String, index: Int) = (orderId.hashCode() and 0xFFFFFF) * 4 + index

    private fun liveId(orderId: String) = orderId.hashCode() or 1

    /** Abre bravova://pedido/<id> al tocar el aviso, en la misma app que lo mostró (BravoVa o Expressive) */
    fun openOrder(context: Context, orderId: String): PendingIntent = PendingIntent.getActivity(
        context, orderId.hashCode(),
        Intent(Intent.ACTION_VIEW, Uri.parse("bravova://pedido/$orderId")).setPackage(context.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    internal fun post(context: Context, id: Int, title: String, body: String, orderId: String?) {
        if (!canNotify(context)) return
        val builder = NotificationCompat.Builder(context, CHANNEL_ORDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
        orderId?.let { builder.setContentIntent(openOrder(context, it)) }
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    /**
     * Pedido en vivo (lo que en iOS es la Live Activity): una notificación fija con la etapa y la
     * barra de avance. Se actualiza mientras BravoVa está abierta y se quita al entregarse.
     */
    fun live(context: Context, order: Order, track: OrderProgress, stage: OrderProgress.Stage) {
        if (stage == OrderProgress.Stage.WAITING || !canNotify(context)) return
        val manager = NotificationManagerCompat.from(context)
        if (stage == OrderProgress.Stage.DONE) {
            manager.cancel(liveId(order.id))
            return
        }
        val place = if (order.mode == FulfillmentMode.PICKUP) order.branch else "Entrega a domicilio"
        val notification = NotificationCompat.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(track.title(stage))
            .setContentText("Pedido ${order.id} · $place · cerca de las ${Dates.time(track.arrival)}")
            .setProgress(100, (track.progress() * 100).roundToInt(), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openOrder(context, order.id))
            .build()
        @Suppress("MissingPermission")
        manager.notify(liveId(order.id), notification)
    }
}

/** Recibe la alarma de cada etapa y muestra el aviso */
class NoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.post(
            context, intent.getIntExtra("id", 0), intent.getStringExtra("title").orEmpty(),
            intent.getStringExtra("body").orEmpty(), intent.getStringExtra("order"),
        )
    }
}

/** Recibe la alarma de "se te está acabando" y muestra el aviso */
class RestockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.postRestock(
            context, intent.getStringExtra("title").orEmpty(), intent.getStringExtra("body").orEmpty(),
            intent.getStringExtra("store") ?: "bravo",
        )
    }
}

package com.aistudio.bravova.domain

/**
 * Etapas del pedido. BravoVa no recibe la ubicación del repartidor, así que la etapa se estima con
 * la hora del pedido y el tiempo de la ruta (y se dice así).
 */
data class OrderProgress(val order: Order, val travelMinutes: Int = 20) {
    enum class Stage { WAITING, RECEIVED, PREPARING, ON_THE_WAY, DONE }

    private val pickup: Boolean get() = order.mode == FulfillmentMode.PICKUP
    private val totalMinutes: Double get() = PREP_MINUTES + if (pickup) 0.0 else travelMinutes.toDouble()

    fun stage(now: Long = System.currentTimeMillis()): Stage {
        if (order.isWaitingForConnection) return Stage.WAITING
        val m = (now - order.startedAt) / 60_000.0
        return when {
            m < 2 -> Stage.RECEIVED
            m < PREP_MINUTES -> Stage.PREPARING
            pickup -> Stage.DONE
            m < PREP_MINUTES + travelMinutes -> Stage.ON_THE_WAY
            else -> Stage.DONE
        }
    }

    fun progress(now: Long = System.currentTimeMillis()): Double {
        if (order.isWaitingForConnection) return 0.0
        return ((now - order.startedAt) / 60_000.0 / totalMinutes).coerceIn(0.0, 1.0)
    }

    /** Hora estimada de llegada (o de listo para recoger), en milisegundos */
    val arrival: Long get() = order.startedAt + (totalMinutes * 60_000).toLong()

    fun title(s: Stage): String = when (s) {
        Stage.WAITING -> "Esperando conexión"
        Stage.RECEIVED -> "Pedido recibido"
        Stage.PREPARING -> "Preparando tu pedido"
        Stage.ON_THE_WAY -> "En camino"
        Stage.DONE -> if (pickup) "Listo para recoger" else "Entregado"
    }

    val stages: List<Stage>
        get() {
            val base = if (pickup) listOf(Stage.RECEIVED, Stage.PREPARING, Stage.DONE)
            else listOf(Stage.RECEIVED, Stage.PREPARING, Stage.ON_THE_WAY, Stage.DONE)
            return if (order.isWaitingForConnection) listOf(Stage.WAITING) + base else base
        }

    /** En curso: esperando conexión (sin límite) o confirmado hace menos de 6 horas */
    val isActive: Boolean
        get() = order.isWaitingForConnection ||
            (stage() != Stage.DONE && System.currentTimeMillis() - order.startedAt < 6 * 3_600_000L)

    /** "Se me olvidó algo": se puede sumar mientras el pedido no ha salido */
    val acceptsAdditions: Boolean get() = allowsAdditions(stage())

    companion object {
        const val PREP_MINUTES = 25.0

        fun allowsAdditions(stage: Stage): Boolean =
            stage in setOf(Stage.WAITING, Stage.RECEIVED, Stage.PREPARING)
    }
}

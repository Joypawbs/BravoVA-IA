package com.aistudio.bravova.app

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aistudio.bravova.domain.SharedCart

/** Acciones que llegan de fuera de la app: enlaces bravova://, atajos del ícono y avisos. */
sealed interface RouteAction {
    data object Search : RouteAction
    data object Bravisima : RouteAction
    data object Reorder : RouteAction
    data object Cart : RouteAction
    data object Home : RouteAction
    data class Bravia(val prompt: String?) : RouteAction
    data class ProductLink(val sku: String) : RouteAction
    /** Un pedido concreto (desde su aviso) o, sin número, el que va en curso */
    data class OrderLink(val id: String?) : RouteAction
    /** Carrito que alguien compartió */
    data class Shared(val cart: SharedCart) : RouteAction
    /** "Se te está acabando" (desde su aviso): abre Inicio en esa tienda; con add, lo pone en el carrito */
    data class RestockLink(val store: String?, val add: Boolean) : RouteAction

    companion object {
        /**
         * bravova://bravia?q=…, bravova://carrito, bravova://carrito?c=BRV-001*2,…, bravova://buscar,
         * bravova://bravisima, bravova://repetir, bravova://producto/BRV-001, bravova://pedido/BV-123456,
         * bravova://reponer?tienda=bravo (&agregar=1 lo pone en el carrito).
         * También el enlace web del carrito compartido (joypawbs.github.io/BravoVA-IA/carrito.html?c=…).
         */
        fun from(uri: Uri): RouteAction? {
            if (uri.scheme == "https" && uri.path.orEmpty().endsWith("/carrito.html")) {
                return uri.getQueryParameter("c")?.let(SharedCart::parse)?.let(::Shared)
            }
            if (uri.scheme != "bravova") return null
            val path = uri.pathSegments.firstOrNull()?.takeIf { it.isNotEmpty() }
            return when (uri.host) {
                "bravia" -> Bravia(uri.getQueryParameter("q"))
                "carrito" -> uri.getQueryParameter("c")?.let(SharedCart::parse)?.let(::Shared) ?: Cart
                "buscar" -> Search
                "bravisima" -> Bravisima
                "repetir" -> Reorder
                "pedido" -> OrderLink(path)
                "reponer" -> RestockLink(uri.getQueryParameter("tienda"), uri.getQueryParameter("agregar") == "1")
                "ofertas", "inicio" -> Home
                "producto" -> path?.let(::ProductLink)
                else -> null
            }
        }

        /** Atajos del ícono (mantener presionado) */
        fun shortcut(id: String?): RouteAction? = when (id) {
            "buscar" -> Search
            "bravisima" -> Bravisima
            "repetir" -> Reorder
            else -> null
        }
    }
}

/** Acción pendiente: la deja la actividad y la recoge la interfaz en cuanto está lista */
object Router {
    var pending by mutableStateOf<RouteAction?>(null)
}

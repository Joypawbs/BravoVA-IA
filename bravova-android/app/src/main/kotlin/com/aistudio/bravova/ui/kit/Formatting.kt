package com.aistudio.bravova.ui.kit

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shower
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.Agriculture
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.KebabDining
import androidx.compose.material.icons.outlined.Fastfood
import androidx.compose.material.icons.outlined.RamenDining
import androidx.compose.material.icons.outlined.LocalBar
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material.icons.outlined.TakeoutDining
import androidx.compose.material.icons.outlined.Grass
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BakeryDining
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.ChildFriendly
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.Egg
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SetMeal
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SoupKitchen
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.SportsBaseball
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WineBar
import androidx.compose.material.icons.outlined.FlutterDash
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Fechas y horas en español de República Dominicana */
object Dates {
    private val esDO: Locale = Locale.forLanguageTag("es-DO")
    private val time = DateTimeFormatter.ofPattern("h:mm a", esDO)
    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", esDO)
    private val full = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", esDO)

    private fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

    /** "3:42 p. m." */
    fun time(millis: Long): String = time.format(at(millis))
    /** "2 dic" */
    fun dayMonth(millis: Long): String = dayMonth.format(at(millis)).replace(".", "")
    /** "2 dic 2026, 3:42 p. m." */
    fun full(millis: Long): String = full.format(at(millis))

    /** "hace 5 minutos", "hace 2 horas", "ayer" */
    fun relative(millis: Long, now: Long = System.currentTimeMillis()): String {
        val minutes = (now - millis) / 60_000
        return when {
            minutes < 1 -> "ahora"
            minutes < 60 -> "hace $minutes min"
            minutes < 24 * 60 -> "hace ${minutes / 60} h"
            minutes < 48 * 60 -> "ayer"
            else -> dayMonth(millis)
        }
    }
}

/** Tipo de sección del catálogo → ícono (cada pasillo con el suyo). */
object SectionIcon {
    private val icons: Map<String, ImageVector> = mapOf(
        "new_badge" to Icons.Outlined.AutoAwesome, "oil_bottle" to Icons.Outlined.WaterDrop,
        "water_soda" to Icons.Outlined.LocalDrink, "plate_cutlery" to Icons.Outlined.Restaurant,
        "baby_bottle" to Icons.Outlined.ChildFriendly, "wine_glass" to Icons.Outlined.WineBar,
        "cow_meat" to Icons.Outlined.LocalFireDepartment, "salami" to Icons.Outlined.SoupKitchen,
        "salami_deli" to Icons.Outlined.SoupKitchen, "fresh_produce" to Icons.Outlined.Eco,
        "cleaning_spray" to Icons.Outlined.CleaningServices, "milk_cheese" to Icons.Outlined.Coffee,
        "bakery_bread" to Icons.Outlined.BakeryDining, "fish_seafood" to Icons.Outlined.SetMeal,
        "frozen_ice" to Icons.Outlined.AcUnit, "personal_care" to Icons.Outlined.Spa,
        "snacks_candy" to Icons.Outlined.Cookie, "kibble_bag" to Icons.Outlined.Pets, "wet_food" to Icons.Outlined.Pets,
        "vet_cross" to Icons.Outlined.LocalHospital, "pet_pharmacy" to Icons.Outlined.LocalHospital,
        "litter_box" to Icons.Outlined.Inventory2, "leash" to Icons.Outlined.Link,
        "pet_toy" to Icons.Outlined.SportsBaseball, "exotic_pets" to Icons.Outlined.FlutterDash,
        "eggs" to Icons.Outlined.Egg, "bubbles" to Icons.Outlined.BubbleChart,
        // Secciones del catálogo oficial
        "jar" to Icons.Outlined.Kitchen, "cereal" to Icons.Outlined.Grass, "taco" to Icons.Outlined.LocalFireDepartment,
        "disposable" to Icons.Outlined.TakeoutDining, "can" to Icons.Outlined.Inventory2, "spices" to Icons.Outlined.Whatshot,
        "grains" to Icons.Outlined.Grain, "juice" to Icons.Outlined.LocalBar, "pasta" to Icons.Outlined.RamenDining,
        "chips" to Icons.Outlined.Fastfood, "poultry" to Icons.Outlined.KebabDining, "sauce" to Icons.Outlined.Opacity,
        "healthy" to Icons.Outlined.FavoriteBorder, "roots" to Icons.Outlined.Agriculture, "pet_food" to Icons.Outlined.Pets,
        "gift" to Icons.Outlined.Redeem, "cat_food" to Icons.Outlined.Pets, "pet_hygiene" to Icons.Outlined.Shower,
        "aquarium" to Icons.Outlined.SetMeal,
    )

    fun icon(type: String): ImageVector = icons[type]
        ?: if (listOf("pet", "dog", "cat").any { type.contains(it) }) Icons.Outlined.Pets else Icons.Outlined.ShoppingBag
}

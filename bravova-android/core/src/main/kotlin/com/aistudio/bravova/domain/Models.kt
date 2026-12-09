package com.aistudio.bravova.domain

import kotlinx.serialization.Serializable

/** Producto del catálogo (Resources/Datos/catalogo.json, el mismo de la app de iOS). */
@Serializable
data class Product(
    val sku: String,
    val name: String,
    /** Precio en pesos dominicanos (enteros, como en la app original) */
    val price: Int,
    val category: String,
    val unit: String,
    val isBravo: Boolean,
    val artType: String,
    val colorHex: String,
    val badge: String,
    val imageUrl: String? = null,
    /** Por peso o por unidad, si BravDev lo publicó (null = según el pasillo, ver Weighing.kt) */
    val byWeight: Boolean? = null,
) {
    val id: String get() = sku
}

@Serializable
data class CatalogSection(val id: String, val name: String, val iconType: String)

@Serializable
data class CatalogFile(
    val bravoProducts: List<Product>,
    val arcaProducts: List<Product>,
    val bravoSections: List<CatalogSection>,
    val arcaSections: List<CatalogSection>,
    val homeBravoSections: List<String>,
    val bravoBranches: List<String>,
)

@Serializable
data class ProductDescription(val summary: String, val highlights: List<String>, val tip: String)

@Serializable
data class RecipeIngredient(
    val amount: String,
    val name: String,
    val skus: List<String>,
    val pantry: Boolean,
    val optional: Boolean,
    val unitsToBuy: Int,
)

@Serializable
data class Recipe(
    val id: String,
    val name: String,
    val aliases: List<String>,
    val kind: String,
    val servings: Int,
    val prepMinutes: Int,
    val cookMinutes: Int,
    val ingredients: List<RecipeIngredient>,
    val steps: List<String>,
    val serveWith: String? = null,
    /** Porciones de la receta original cuando se ajustó a otro número de personas (ver RecipeScaling) */
    val originalServings: Int? = null,
) {
    val totalMinutes: Int get() = prepMinutes + cookMinutes
}

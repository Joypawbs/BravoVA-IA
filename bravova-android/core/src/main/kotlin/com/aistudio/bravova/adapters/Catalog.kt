package com.aistudio.bravova.adapters

import android.util.Log
import com.aistudio.bravova.domain.CatalogFile
import com.aistudio.bravova.domain.CatalogSection
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.ProductDescription
import com.aistudio.bravova.domain.Recipe
import com.aistudio.bravova.domain.RemoteContent
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.domain.folded
import com.aistudio.bravova.domain.patched
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Catálogo cargado desde los JSON que trae la app (los mismos de iOS), con lo publicado desde
 * BravDev encima. Si un archivo falta o está dañado, el catálogo queda vacío y la pantalla lo dice
 * (nunca se inventan productos de relleno).
 */
class Catalog private constructor(read: (String) -> String?) {
    var bravoProducts: List<Product> private set
    var arcaProducts: List<Product> private set
    val bravoSections: List<CatalogSection>
    val arcaSections: List<CatalogSection>
    val homeBravoSections: List<String>
    val bravoBranches: List<String>
    val recipes: List<Recipe>
    private val descriptions: Map<String, ProductDescription>
    private var bySku: Map<String, Product>
    private val baseBravo: List<Product>
    private val baseArca: List<Product>
    private val photoOverrides: Map<String, String?>
    private val extraPhotos: Map<String, List<String>>

    /** Lo publicado que está aplicado ahora mismo */
    var content: RemoteContent = RemoteContent.EMPTY
        private set

    /** Todos los SKUs de la app, ocultos incluidos (para validar lo que llega de la nube) */
    val knownSkus: Set<String> get() = (baseBravo + baseArca).mapTo(HashSet()) { it.sku }

    init {
        val file = load(read, "catalogo", CatalogFile.serializer())
        baseBravo = file?.bravoProducts.orEmpty()
        baseArca = file?.arcaProducts.orEmpty()
        bravoProducts = baseBravo
        arcaProducts = baseArca
        bravoSections = file?.bravoSections.orEmpty()
        arcaSections = file?.arcaSections.orEmpty()
        homeBravoSections = file?.homeBravoSections.orEmpty()
        bravoBranches = file?.bravoBranches.orEmpty()
        recipes = load(read, "recetas", ListSerializer(Recipe.serializer())).orEmpty()
        descriptions = load(read, "descripciones", MapSerializer(String.serializer(), ProductDescription.serializer())).orEmpty()
        bySku = (baseBravo + baseArca).associateBy { it.sku }
        // Fotos corregidas (fotos.json: sku → url o null). Si falla, se queda el catálogo tal cual.
        photoOverrides = load(read, "fotos", MapSerializer(String.serializer(), String.serializer().nullable)).orEmpty()
        // Fotos del carrusel de la ficha (fotos_extra.json: sku → [urls]), después de la principal
        extraPhotos = load(read, "fotos_extra", MapSerializer(String.serializer(), ListSerializer(String.serializer()))).orEmpty()
        val withPhoto = (baseBravo + baseArca).count { photoUrl(it) != null }
        // Control del CI: el catálogo completo debe cargar
        Log.i("BravoVa", "CATALOGO bravo=${baseBravo.size} arca=${baseArca.size} conFoto=$withPhoto")
    }

    /**
     * Aplica lo publicado desde BravDev sobre el catálogo de la app. Se llama antes de que se pinte
     * la tienda (al arrancar), así las listas y la búsqueda nacen ya con los cambios.
     */
    fun apply(published: RemoteContent): Boolean {
        val valid = published.validated(knownSkus) ?: return false
        content = valid
        val patch = { p: Product -> p.patched(valid.products[p.sku]) }
        val visible = { p: Product -> valid.products[p.sku]?.hidden != true }
        bravoProducts = baseBravo.map(patch).filter(visible)
        arcaProducts = baseArca.map(patch).filter(visible)
        // Los ocultos siguen aquí: los pedidos y listas viejas los encuentran
        bySku = (baseBravo + baseArca).associate { it.sku to patch(it) }
        byCategory = null
        searchIndex = null
        return true
    }

    /** URL de la foto del producto, con la corrección aplicada si existe */
    fun photoUrl(product: Product): String? {
        val raw = if (photoOverrides.containsKey(product.sku)) photoOverrides[product.sku] else product.imageUrl
        return raw?.takeIf { it.isNotEmpty() }
    }

    /** Todas las fotos del producto para el carrusel de la ficha: la principal y las de atrás, etiqueta… */
    fun photoUrls(product: Product): List<String> = listOfNotNull(photoUrl(product)) + extraPhotos[product.sku].orEmpty()

    fun products(store: StoreMode): List<Product> = if (store == StoreMode.BRAVO) bravoProducts else arcaProducts

    // Pasillos (agrupados una vez)
    private var byCategory: Map<StoreMode, Map<String, List<Product>>>? = null

    fun products(category: String, store: StoreMode): List<Product> {
        val groups = byCategory ?: StoreMode.entries.associateWith { s -> products(s).groupBy { it.category } }
            .also { byCategory = it }
        return groups[store]?.get(category).orEmpty()
    }

    // Búsqueda (índice precalculado: sin tildes ni mayúsculas, se calcula una sola vez)
    private class Key(val name: String, val all: String)
    private var searchIndex: Map<String, Key>? = null

    /**
     * Productos que contienen TODAS las palabras buscadas ("arroz 5 lb"), los que empiezan con lo
     * buscado primero. Ignora tildes y mayúsculas.
     */
    fun search(query: String, store: StoreMode): List<Product> {
        val q = query.folded
        val words = q.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val index = searchIndex ?: (bravoProducts + arcaProducts)
            .associate { it.sku to Key(it.name.folded, "${it.name} ${it.category} ${it.badge}".folded) }
            .also { searchIndex = it }
        return products(store).mapNotNull { p ->
            val key = index[p.sku] ?: return@mapNotNull null
            if (words.all { key.all.contains(it) }) p to rank(key.name, q) else null
        }.sortedBy { it.second }.map { it.first } // sortedBy es estable: a igual rango, orden del catálogo
    }

    private fun rank(name: String, query: String): Int = when {
        name.startsWith(query) -> 0
        name.contains(" $query") -> 1
        name.contains(query) -> 2
        else -> 3
    }

    fun sections(store: StoreMode): List<CatalogSection> = if (store == StoreMode.BRAVO) bravoSections else arcaSections

    /** Sucursales para recoger: las de Bravo vienen del catálogo; El Arca tiene una sola tienda */
    fun branches(store: StoreMode): List<String> = if (store == StoreMode.BRAVO) bravoBranches else listOf(store.title)

    fun isHidden(sku: String): Boolean = content.products[sku]?.hidden == true

    fun product(sku: String): Product? = bySku[sku]

    /** Producto solo si no está oculto en BravDev (para comprar, compartir y recomendar en IA) */
    fun availableProduct(sku: String): Product? = if (isHidden(sku)) null else bySku[sku]

    fun description(sku: String): ProductDescription? = descriptions[sku]

    companion object {
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        @Volatile private var instance: Catalog? = null

        /** Se crea una vez al arrancar, leyendo los JSON de assets/ */
        val shared: Catalog get() = instance ?: error("Catalog.install() no se llamó")

        fun install(read: (String) -> String?) {
            if (instance == null) instance = Catalog(read)
        }

        private fun <T> load(read: (String) -> String?, name: String, strategy: DeserializationStrategy<T>): T? {
            val text = read("$name.json") ?: return null
            return runCatching { json.decodeFromString(strategy, text) }
                .onFailure { Log.e("BravoVa", "Catálogo: no se pudo leer $name.json", it) }
                .getOrNull()
        }
    }
}

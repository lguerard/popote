package com.popote.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import retrofit2.HttpException

/** Vrai quand les recettes affichées viennent du téléphone, faute de serveur (bandeau à l'écran). */
object HorsLigne {
    var actif by mutableStateOf(false)
}

/** Serveur hors d'atteinte : pas de réseau, serveur ou tunnel Cloudflare arrêté (502 à 504, 52x, 530). */
internal fun serveurInjoignable(e: Exception): Boolean =
    e is java.io.IOException || (e is HttpException && (e.code() in 502..504 || e.code() >= 520))

/**
 * Recettes gardées sur le téléphone pour les relire sans réseau : la
 * dernière liste complète reçue, et les fiches ouvertes depuis.
 *
 * [dossier] est propre à un serveur et à une session (voir [cleHorsLigne]) :
 * un autre compte ne peut pas tomber dessus.
 */
class RecettesHorsLigne(private val dossier: File) {
    private val gson = Gson()
    private val fichierListe = File(dossier, "liste.json")

    fun garderListe(recettes: List<Recipe>) {
        ecrire(fichierListe, gson.toJson(recettes))
        // La liste contient tout, en plus récent : les fiches à part ne servent plus.
        dossier.listFiles { f -> f.name.startsWith(FICHE) }?.forEach { it.delete() }
    }

    fun garder(recette: Recipe) = ecrire(fiche(recette.id), gson.toJson(recette))

    fun liste(): List<Recipe>? {
        val recettes = lire(fichierListe, Array<Recipe>::class.java)?.toList() ?: return null
        return recettes.map { r -> lire(fiche(r.id), Recipe::class.java) ?: r }
    }

    fun recette(id: String): Recipe? =
        lire(fiche(id), Recipe::class.java)
            ?: lire(fichierListe, Array<Recipe>::class.java)?.firstOrNull { it.id == id }

    fun oublier(id: String) {
        fiche(id).delete()
        val reste = lire(fichierListe, Array<Recipe>::class.java)?.filter { it.id != id } ?: return
        ecrire(fichierListe, gson.toJson(reste))
    }

    /** Repas d'un jour et liste de courses : ce que les widgets montrent sans réseau. */
    fun garderRepas(plans: List<MealPlan>) = ecrire(File(dossier, "repas.json"), gson.toJson(plans))
    fun repas(jour: String): List<MealPlan>? =
        lire(File(dossier, "repas.json"), Array<MealPlan>::class.java)?.filter { it.date == jour }
    fun garderCourses(liste: ShoppingListResponse) = ecrire(File(dossier, "courses.json"), gson.toJson(liste))
    fun courses(): ShoppingListResponse? = lire(File(dossier, "courses.json"), ShoppingListResponse::class.java)

    private fun fiche(id: String) = File(dossier, FICHE + id.filter { it.isLetterOrDigit() || it == '-' } + ".json")

    /** Fichier à part puis renommé : une écriture interrompue ne laisse pas de fichier tronqué. */
    private fun ecrire(fichier: File, texte: String) {
        try {
            dossier.mkdirs()
            val provisoire = File.createTempFile("ecriture", ".tmp", dossier)
            provisoire.writeText(texte)
            if (!provisoire.renameTo(fichier)) provisoire.delete()
        } catch (_: java.io.IOException) {
            // Téléphone plein : on se passe de la copie, la recette reste affichée.
        }
    }

    private fun <T> lire(fichier: File, type: Class<T>): T? =
        try { if (fichier.exists()) gson.fromJson(fichier.readText(), type) else null } catch (_: Exception) { null }

    private companion object { const val FICHE = "fiche-" }
}

/** Nom du dossier d'une session : une empreinte, le jeton n'est pas écrit en clair. */
internal fun cleHorsLigne(serveur: String, jeton: String): String =
    MessageDigest.getInstance("SHA-256").digest("$serveur|$jeton".toByteArray())
        .take(16).joinToString("") { "%02x".format(it) }

private fun plier(s: String): String =
    Normalizer.normalize(s.lowercase().replace("œ", "oe").replace("æ", "ae"), Normalizer.Form.NFD)
        .replace(Regex("""\p{Mn}+"""), "")

/** Recherche, filtres et tris de l'accueil, comme le serveur (list_recipes dans backend/app/api/recipes.py). */
data class FiltreRecettes(
    val search: String? = null,
    val category: String? = null,
    val sourceType: String? = null,
    val maxTime: Int? = null,
    val favoritesOnly: Boolean = false,
    val neverCooked: Boolean = false,
    val cookAgain: Boolean = false,
    val shared: Boolean = false,
    val sort: String? = null,
) {
    /** Rien de filtré : la réponse du serveur est la collection entière. */
    val toutes get() = copy(sort = null) == FiltreRecettes()

    fun appliquer(recettes: List<Recipe>): List<Recipe> {
        val cherche = search?.let(::plier)
        val gardees = recettes.filter { r ->
            (cherche == null || (listOfNotNull(r.title, r.description) + r.tags).any { cherche in plier(it) }) &&
                (category == null || r.category == category) &&
                (sourceType == null || r.source_type == sourceType) &&
                (maxTime == null || r.totalTime <= maxTime) &&
                (!favoritesOnly || r.is_favorite) &&
                (!neverCooked || r.cooked_count == 0) &&
                (!cookAgain || r.cook_again == true) &&
                (!shared || r.shared_by_name != null)
        }
        val recentes = gardees.sortedByDescending { it.created_at }
        return when (sort) {
            "rating" -> recentes.sortedByDescending { it.rating ?: -1 }
            "last_cooked" -> recentes.sortedByDescending { it.last_cooked_at.orEmpty() }
            "most_cooked" -> recentes.sortedByDescending { it.cooked_count }
            "title" -> recentes.sortedBy { it.title.lowercase() }
            else -> recentes
        }
    }
}

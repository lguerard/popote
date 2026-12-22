package com.popote.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Langue de l'appli : celle du compte (users.language), choisie dans les
 * paramètres ou sur le site. Le serveur rédige aussi les nouvelles recettes
 * dans cette langue. Avant la connexion, celle du téléphone.
 *
 * État Compose : changer de langue redessine les textes à l'écran.
 */
object Langue {
    var code by mutableStateOf(duTelephone())

    val anglais get() = code == "en"
    val locale: Locale get() = if (anglais) Locale.ENGLISH else Locale.FRENCH

    fun duTelephone(): String = if (Locale.getDefault().language == "fr") "fr" else "en"
}

/**
 * Texte [fr] dans la langue de l'appli ; {0}, {1}… remplacés par [args].
 * Un texte absent du dictionnaire (message du serveur…) reste tel quel.
 */
fun tr(fr: String, vararg args: Any?): String = traduire(Langue.code, fr, *args)

private val VALEUR = Regex("""\{(\d)\}""")

internal fun traduire(langue: String, fr: String, vararg args: Any?): String {
    val texte = if (langue == "en") ANGLAIS[fr] ?: fr else fr
    if (args.isEmpty()) return texte
    // En un seul passage : une valeur qui contient « {0} » n'est pas remplacée à son tour.
    return VALEUR.replace(texte) { m -> args.getOrNull(m.groupValues[1].toInt())?.toString() ?: "" }
}

/** « s » du pluriel. En anglais, zéro est au pluriel (« 0 recipes »). */
fun pluriel(n: Int): String = pluriel(Langue.code, n)

internal fun pluriel(langue: String, n: Int): String = if (n > 1 || (n == 0 && langue == "en")) "s" else ""

/** « 2026-09-25 » → « 25/09/2026 », ou « 25 Sep 2026 » en anglais (25/09 se lit à l'envers aux États-Unis). */
fun formatIsoDate(iso: String?): String = formatIsoDate(Langue.code, iso)

internal fun formatIsoDate(langue: String, iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val date = try { LocalDate.parse(iso.take(10)) } catch (_: Exception) { return iso }
    return if (langue == "en") date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
        else date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRENCH))
}

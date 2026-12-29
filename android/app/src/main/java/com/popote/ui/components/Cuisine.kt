package com.popote.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.popote.R
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * La cuisine du site (frontend/src/components/Cuisine.jsx), dessinée par
 * l'appli : mur, étagère et récipient adapté à la recette (casserole sur le
 * gaz, plat à gratin au four ou saladier en bois d'olivier), dans le même
 * repère de 1600 × 600. Les ingrédients tombent dans le récipient quand
 * l'étape les demande.
 */

private const val L = 1600f
private const val H = 600f
private const val PLACES = 6
private const val PLANCHE = 321

/** Couleurs du décor : ombre, mur, lampe, et ce qui est autour. */
data class Lumiere(val ombre: Color, val mur: Color, val lampe: Color, val fond: Color)

// Du soir calme (0) à la cuisine chaude du service (1).
private val LUMIERES = listOf(
    Lumiere(Color(0xFF0B2B25), Color(0xFF1D5A49), Color(0xFFFFCF86), Color(0xFF0C2A24)),
    Lumiere(Color(0xFF10302A), Color(0xFF276049), Color(0xFFFFC476), Color(0xFF112C22)),
    Lumiere(Color(0xFF1B3426), Color(0xFF3B6643), Color(0xFFFFB862), Color(0xFF1A2D1E)),
    Lumiere(Color(0xFF2C3520), Color(0xFF5A6A3A), Color(0xFFFFAA50), Color(0xFF262C18)),
    Lumiere(Color(0xFF33331C), Color(0xFF6F6C36), Color(0xFFFFB45C), Color(0xFF2B2A15)),
    Lumiere(Color(0xFF3A2F18), Color(0xFF8A6A34), Color(0xFFFFD089), Color(0xFF2F2412)),
)

// Cuisine fraîche : lumière du jour, qui ne se réchauffe pas.
private val FROIDES = listOf(
    Lumiere(Color(0xFF0B2A33), Color(0xFF22616E), Color(0xFFD8F0F2), Color(0xFF0C2830)),
    Lumiere(Color(0xFF12353B), Color(0xFF33767C), Color(0xFFEEF8EC), Color(0xFF113035)),
)

fun lumiereA(avancement: Float, ambiance: Ambiance = Ambiance.FEU): Lumiere {
    val lumieres = if (ambiance == Ambiance.FROID) FROIDES else LUMIERES
    val pos = avancement.coerceIn(0f, 1f) * (lumieres.size - 1)
    val i = pos.toInt().coerceAtMost(lumieres.size - 2)
    val a = lumieres[i]
    val b = lumieres[i + 1]
    val f = pos - i
    return Lumiere(lerp(a.ombre, b.ombre, f), lerp(a.mur, b.mur, f), lerp(a.lampe, b.lampe, f), lerp(a.fond, b.fond, f))
}

private val Creme = Color(0xFFFFF8EA)

/** Couleurs de ce qui est posé sur le décor, quel que soit le thème de l'appli. */
fun couleursCuisine(fond: Color) = HeroColors(
    container = fond,
    content = Creme,
    muted = Color(0xFFD9E6D8),
    accent = Color(0xFFFF9A54),
    onAccent = Color(0xFF2B1002),
    raised = lerp(fond, Creme, 0.12f).copy(alpha = 0.92f),
    outline = Creme.copy(alpha = 0.4f),
)

/** Image et hauteur sur l'étagère : un œuf est plus petit qu'une bouteille. */
internal enum class Dessin(@DrawableRes val image: Int, val hauteur: Int) {
    PATATE(R.drawable.img_patate, 46), CONSERVE(R.drawable.img_conserve, 58), OIGNON(R.drawable.img_oignon, 58),
    AIL(R.drawable.img_ail, 52), POIVRON(R.drawable.img_poivron, 58), TOMATE(R.drawable.img_tomate, 50),
    EPICE(R.drawable.img_epice, 58), FEUILLE(R.drawable.img_feuille, 58), CAROTTE(R.drawable.img_carotte, 58),
    CITRON(R.drawable.img_citron, 46), CHAMPIGNON(R.drawable.img_champignon, 46), POISSON(R.drawable.img_poisson, 32),
    VIANDE(R.drawable.img_viande, 46), OEUF(R.drawable.img_oeuf, 42), BEURRE(R.drawable.img_beurre, 38),
    FROMAGE(R.drawable.img_fromage, 46), LAIT(R.drawable.img_lait, 74), HUILE(R.drawable.img_huile, 74),
    SAC(R.drawable.img_sac, 66), BOCAL(R.drawable.img_bocal, 62),
    COURGETTE(R.drawable.img_courgette, 62), AVOCAT(R.drawable.img_avocat, 46), PAIN(R.drawable.img_pain, 48),
    PATES(R.drawable.img_pates, 66), CHOCOLAT(R.drawable.img_chocolat, 44), FRUIT(R.drawable.img_fruit, 46),
    AUBERGINE(R.drawable.img_aubergine, 54), BANANE(R.drawable.img_banane, 46), BROCOLI(R.drawable.img_brocoli, 50),
    CAFE(R.drawable.img_cafe, 46), COURGE(R.drawable.img_courge, 48), CREVETTE(R.drawable.img_crevette, 40),
    FRAISE(R.drawable.img_fraise, 40), GINGEMBRE(R.drawable.img_gingembre, 44), MAIS(R.drawable.img_mais, 54),
    MIEL(R.drawable.img_miel, 54), NOIX(R.drawable.img_noix, 38), OLIVE(R.drawable.img_olive, 38),
    ORANGE(R.drawable.img_orange, 46), POIREAU(R.drawable.img_poireau, 64), POULET(R.drawable.img_poulet, 46),
    RIZ(R.drawable.img_riz, 44), TOFU(R.drawable.img_tofu, 42), VIN(R.drawable.img_vin, 74),
    ANANAS(R.drawable.img_ananas, 66), ARTICHAUT(R.drawable.img_artichaut, 52), ASPERGE(R.drawable.img_asperge, 62),
    AVOINE(R.drawable.img_avoine, 42), BACON(R.drawable.img_bacon, 40), BETTERAVE(R.drawable.img_betterave, 48),
    BOUILLON(R.drawable.img_bouillon, 48), CANNELLE(R.drawable.img_cannelle, 44), CELERI(R.drawable.img_celeri, 60),
    CERISE(R.drawable.img_cerise, 42), CHOU(R.drawable.img_chou, 48), COCO(R.drawable.img_coco, 46),
    CONCOMBRE(R.drawable.img_concombre, 54), CONFITURE(R.drawable.img_confiture, 52), CREME(R.drawable.img_creme, 48),
    FENOUIL(R.drawable.img_fenouil, 52), FIGUE(R.drawable.img_figue, 44), JAMBON(R.drawable.img_jambon, 40),
    KIWI(R.drawable.img_kiwi, 42), LENTILLE(R.drawable.img_lentille, 44), MANGUE(R.drawable.img_mangue, 48),
    MELON(R.drawable.img_melon, 44), MOULE(R.drawable.img_moule, 42), MOUTARDE(R.drawable.img_moutarde, 50),
    MOZZARELLA(R.drawable.img_mozzarella, 42), PATE(R.drawable.img_pate, 44), PECHE(R.drawable.img_peche, 46),
    PESTO(R.drawable.img_pesto, 42), PIMENT(R.drawable.img_piment, 48), POIRE(R.drawable.img_poire, 52),
    POIS(R.drawable.img_pois, 44), RADIS(R.drawable.img_radis, 46), RAISIN(R.drawable.img_raisin, 50),
    SAUMON(R.drawable.img_saumon, 40), SAUCISSE(R.drawable.img_saucisse, 42), SOJA(R.drawable.img_soja, 64),
    SUCRE(R.drawable.img_sucre, 44), VANILLE(R.drawable.img_vanille, 44), VINAIGRE(R.drawable.img_vinaigre, 68),
    YAOURT(R.drawable.img_yaourt, 48), SALADE(R.drawable.img_salade, 48),
    SEL(R.drawable.img_sel, 46), POIVRE(R.drawable.img_poivre, 56), MAYONNAISE(R.drawable.img_mayonnaise, 46),
    KETCHUP(R.drawable.img_ketchup, 64), BEURRE_CACAHUETE(R.drawable.img_beurre_cacahuete, 50), EAU(R.drawable.img_eau, 68),
    ECHALOTE(R.drawable.img_echalote, 44), EPINARD(R.drawable.img_epinard, 48), CHOUFLEUR(R.drawable.img_choufleur, 50),
    HARICOT_VERT(R.drawable.img_haricot_vert, 48), PERSIL(R.drawable.img_persil, 50), BASILIC(R.drawable.img_basilic, 48),
    THYM(R.drawable.img_thym, 48), CAMEMBERT(R.drawable.img_camembert, 42), PARMESAN(R.drawable.img_parmesan, 44),
    CANARD(R.drawable.img_canard, 44), SAINT_JACQUES(R.drawable.img_saint_jacques, 40), CORNICHON(R.drawable.img_cornichon, 50),
    CROISSANT(R.drawable.img_croissant, 42), POMME(R.drawable.img_pomme, 46), MISO(R.drawable.img_miso, 46),
    SESAME(R.drawable.img_sesame, 44), NOUILLES(R.drawable.img_nouilles, 50), NORI(R.drawable.img_nori, 50),
    BOK_CHOY(R.drawable.img_bok_choy, 54), EDAMAME(R.drawable.img_edamame, 42), CITRONNELLE(R.drawable.img_citronnelle, 60),
    SHIITAKE(R.drawable.img_shiitake, 44), MIRIN(R.drawable.img_mirin, 68), MATCHA(R.drawable.img_matcha, 46),
    KIMCHI(R.drawable.img_kimchi, 50), DUMPLING(R.drawable.img_dumpling, 42), POIS_CHICHE(R.drawable.img_pois_chiche, 44),
    QUINOA(R.drawable.img_quinoa, 44), CHIA(R.drawable.img_chia, 44), PATATE_DOUCE(R.drawable.img_patate_douce, 48),
    WHEY(R.drawable.img_whey, 60), SKYR(R.drawable.img_skyr, 48), THON(R.drawable.img_thon, 42),
    DINDE(R.drawable.img_dinde, 44), MYRTILLE(R.drawable.img_myrtille, 40), FRAMBOISE(R.drawable.img_framboise, 40),
    ENDIVE(R.drawable.img_endive, 50), ROQUETTE(R.drawable.img_roquette, 48), OIGNON_ROUGE(R.drawable.img_oignon_rouge, 46),
    CIBOULETTE(R.drawable.img_ciboulette, 52), CORIANDRE(R.drawable.img_coriandre, 48), MENTHE(R.drawable.img_menthe, 48),
    ROMARIN(R.drawable.img_romarin, 50), LAURIER(R.drawable.img_laurier, 46), ANETH(R.drawable.img_aneth, 50),
    NAVET(R.drawable.img_navet, 46), PANAIS(R.drawable.img_panais, 54), CHOU_ROUGE(R.drawable.img_chou_rouge, 48),
    CHOU_BRUXELLES(R.drawable.img_chou_bruxelles, 44), POTIMARRON(R.drawable.img_potimarron, 48), CHEVRE(R.drawable.img_chevre, 44),
    ROQUEFORT(R.drawable.img_roquefort, 44), COMTE(R.drawable.img_comte, 44), FETA(R.drawable.img_feta, 42),
    BURRATA(R.drawable.img_burrata, 44), RICOTTA(R.drawable.img_ricotta, 46), BOEUF(R.drawable.img_boeuf, 44),
    PORC(R.drawable.img_porc, 44), AGNEAU(R.drawable.img_agneau, 44), VEAU(R.drawable.img_veau, 44),
    CHORIZO(R.drawable.img_chorizo, 44), CABILLAUD(R.drawable.img_cabillaud, 42), HUITRE(R.drawable.img_huitre, 40),
    CALAMAR(R.drawable.img_calamar, 44), SRIRACHA(R.drawable.img_sriracha, 64), NUOC_MAM(R.drawable.img_nuoc_mam, 66),
    SAUCE_HUITRE(R.drawable.img_sauce_huitre, 66), GOCHUJANG(R.drawable.img_gochujang, 46), WASABI(R.drawable.img_wasabi, 44),
    CURRY(R.drawable.img_curry, 46), CURCUMA(R.drawable.img_curcuma, 46), CARDAMOME(R.drawable.img_cardamome, 42),
    BADIANE(R.drawable.img_badiane, 42), POIVRE_SICHUAN(R.drawable.img_poivre_sichuan, 44), BAMBOU(R.drawable.img_bambou, 50),
    GERME_SOJA(R.drawable.img_germe_soja, 44), DAIKON(R.drawable.img_daikon, 56), PLEUROTE(R.drawable.img_pleurote, 46),
    LAIT_COCO(R.drawable.img_lait_coco, 54), GALETTE_RIZ(R.drawable.img_galette_riz, 48), VERMICELLE(R.drawable.img_vermicelle, 46),
    TEMPEH(R.drawable.img_tempeh, 44), TAMARIN(R.drawable.img_tamarin, 44), CITRON_VERT(R.drawable.img_citron_vert, 44),
    LITCHI(R.drawable.img_litchi, 44), THE_NOIR(R.drawable.img_the_noir, 48), CACAHUETE(R.drawable.img_cacahuete, 42),
    NOIX_CAJOU(R.drawable.img_noix_cajou, 42), AMANDE(R.drawable.img_amande, 42), NOISETTE(R.drawable.img_noisette, 42),
    PISTACHE(R.drawable.img_pistache, 42), NOIX_PECAN(R.drawable.img_noix_pecan, 42), PIGNON(R.drawable.img_pignon, 42),
    GRAINE_COURGE(R.drawable.img_graine_courge, 42), GRAINE_LIN(R.drawable.img_graine_lin, 42), HARICOT_ROUGE(R.drawable.img_haricot_rouge, 44),
    HARICOT_BLANC(R.drawable.img_haricot_blanc, 44), LENTILLE_CORAIL(R.drawable.img_lentille_corail, 44), SARRASIN(R.drawable.img_sarrasin, 44),
    BOULGOUR(R.drawable.img_boulgour, 44), KALE(R.drawable.img_kale, 50), GRENADE(R.drawable.img_grenade, 46),
    DATTE(R.drawable.img_datte, 42), CRANBERRY(R.drawable.img_cranberry, 42), COTTAGE(R.drawable.img_cottage, 46),
    LAIT_VEGETAL(R.drawable.img_lait_vegetal, 72), HOUMOUS(R.drawable.img_houmous, 44), GUACAMOLE(R.drawable.img_guacamole, 44),
    SPIRULINE(R.drawable.img_spiruline, 44), FLOCON_LEVURE(R.drawable.img_flocon_levure, 44), FARINE(R.drawable.img_farine, 62),
    LEVURE(R.drawable.img_levure, 44), CHAPELURE(R.drawable.img_chapelure, 46), SUCRE_GLACE(R.drawable.img_sucre_glace, 46),
    SIROP_ERABLE(R.drawable.img_sirop_erable, 64), CACAO(R.drawable.img_cacao, 46), PEPITES_CHOCOLAT(R.drawable.img_pepites_chocolat, 42),
    PRALINE(R.drawable.img_praline, 44), BISCUIT(R.drawable.img_biscuit, 44), TORTILLA(R.drawable.img_tortilla, 44),
    GNOCCHI(R.drawable.img_gnocchi, 44), LASAGNE(R.drawable.img_lasagne, 46), CONCENTRE_TOMATE(R.drawable.img_concentre_tomate, 48),
    TOMATE_SECHEE(R.drawable.img_tomate_sechee, 44), PAPRIKA(R.drawable.img_paprika, 46), CUMIN(R.drawable.img_cumin, 44),
    MUSCADE(R.drawable.img_muscade, 42), SAFRAN(R.drawable.img_safran, 42), HARISSA(R.drawable.img_harissa, 48),
    BALSAMIQUE(R.drawable.img_balsamique, 68), BIERE(R.drawable.img_biere, 68), RHUM(R.drawable.img_rhum, 68),
    ABRICOT(R.drawable.img_abricot, 44), PRUNE(R.drawable.img_prune, 44), PAMPLEMOUSSE(R.drawable.img_pamplemousse, 48),
    PASTEQUE(R.drawable.img_pasteque, 46),
}

private data class Recipient(
    @DrawableRes val image: Int,
    val x: Int, val y: Int, val w: Int, val h: Int,
    val sauceY: Float, val sauceRx: Float, val sauceRy: Float,
    val devant: String,
    val chute: Float,
)

private val RECIPIENTS = mapOf(
    Ambiance.FEU to Recipient(
        R.drawable.img_casserole, 669, 356, 262, 160,
        402f, 90f, 28f,
        "M640 396h61a99 37 0 0 0 198 0h61v140H640z",
        130f,
    ),
    Ambiance.FOUR to Recipient(
        R.drawable.img_plat_four, 655, 411, 290, 139,
        468f, 102f, 31f,
        "M640 458h46a114 46 0 0 0 228 0h46v110H640z",
        154f,
    ),
    Ambiance.FROID to Recipient(
        R.drawable.img_saladier, 676, 373, 248, 177,
        444f, 96f, 29f,
        "M640 428h50a110 48 0 0 0 220 0h50v140H640z",
        146f,
    ),
)

private val parNom = Dessin.entries.associateBy { it.name.lowercase() }
private fun dessinDe(nom: String) = parNom[dessin(nom)] ?: Dessin.BOCAL

/** L'image d'un ingrédient, pour les listes. */
@DrawableRes
fun imageIngredient(nom: String): Int = dessinDe(nom).image

// Ce qui reste sur l'étagère, de part et d'autre (tablettes).
private val DECOR = listOf(
    Dessin.HUILE to 290, Dessin.BOCAL to 352, Dessin.CITRON to 420, Dessin.PATATE to 484, Dessin.LAIT to 1110,
    Dessin.SAC to 1176, Dessin.POIVRON to 1246, Dessin.CHAMPIGNON to 1312, Dessin.OEUF to 1366,
)

/** Un ingrédient du décor ; `dedans` : déjà dans le récipient. */
data class SurEtagere(val nom: String, val dedans: Boolean)

/** Va [cote] au-delà des marges de la liste, des deux côtés. */
fun Modifier.bordABord(cote: Dp): Modifier = layout { mesurable, c ->
    val plus = cote.roundToPx()
    val largeur = c.maxWidth + 2 * plus
    val p = mesurable.measure(c.copy(minWidth = largeur, maxWidth = largeur))
    layout(c.maxWidth, p.height) { p.place(-plus, 0) }
}

/** Le repère du décor sur tout le dessin, coupé en haut et sur les côtés s'il le faut. */
private fun DrawScope.scene(dessiner: DrawScope.() -> Unit) {
    val s = max(size.width / L, size.height / H)
    withTransform({
        translate((size.width - L * s) / 2, size.height - H * s)
        scale(s, s, Offset.Zero)
    }, dessiner)
}

private fun DrawScope.image(image: ImageBitmap, x: Int, y: Int, l: Int, h: Int, alpha: Float = 1f) =
    drawImage(image, dstOffset = IntOffset(x, y), dstSize = IntSize(l, h), alpha = alpha, filterQuality = FilterQuality.Medium)

/** Posé sur la ligne y, centré sur x, dans une place de 64 de large. */
private fun DrawScope.pose(image: ImageBitmap, hauteur: Int, x: Int, y: Int, alpha: Float = 1f) {
    val f = min(64f / image.width, hauteur.toFloat() / image.height)
    val l = (image.width * f).roundToInt()
    val h = (image.height * f).roundToInt()
    image(image, x - l / 2, y - h, l, h, alpha)
}

@Composable
fun Cuisine(
    ingredients: List<SurEtagere>,
    feu: Float,
    vapeur: Float,
    avancement: Float,
    /** Ce que le bas du décor rejoint en se fondant. */
    fondu: Color,
    modifier: Modifier = Modifier,
    /** Flammes et vapeur, lueur du four, ou ni l'un ni l'autre. */
    ambiance: Ambiance = Ambiance.FEU,
) {
    val gaz = ambiance == Ambiance.FEU
    val spec = RECIPIENTS.getValue(ambiance)
    val mur = ImageBitmap.imageResource(R.drawable.img_cuisine)
    val bruleur = ImageBitmap.imageResource(R.drawable.img_bruleur)
    val flammes = ImageBitmap.imageResource(R.drawable.img_flammes)
    val recipient = ImageBitmap.imageResource(spec.image)
    val decor = DECOR.map { (d, x) -> Triple(ImageBitmap.imageResource(d.image), d.hauteur, x) }
    val cible = lumiereA(avancement, ambiance)
    val ombre by animateColorAsState(cible.ombre, tween(1400), label = "ombre")
    val teinte by animateColorAsState(cible.mur, tween(1400), label = "teinte")
    val lampe by animateColorAsState(cible.lampe, tween(1400), label = "lampe")
    val force by animateFloatAsState(feu, tween(1000), label = "feu")
    val buee by animateFloatAsState(when (ambiance) { Ambiance.FEU -> vapeur; Ambiance.FOUR -> vapeur / 2; Ambiance.FROID -> 0f }, tween(1400), label = "vapeur")
    val four by animateFloatAsState(if (ambiance == Ambiance.FOUR) feu else 0f, tween(1400), label = "four")
    val dedans = ingredients.filter { it.dedans }.map { it.nom }
    // Une salade ne baigne pas dans la sauce ; une crème ou une mousse, si.
    val remplie = dedans.isNotEmpty() && (ambiance != Ambiance.FROID || teinte(dedans) in setOf("creme", "chocolat"))
    val (centre, milieu, tour) = couleursSauce(dedans)
        .map { animateColorAsState(it, tween(1200, 500), label = "teinte de la sauce").value }
    val sauce by animateFloatAsState(if (remplie) 0.95f else 0f, tween(800, 500), label = "sauce")
    val bord = remember(spec.devant) { PathParser().parsePathString(spec.devant).toPath() }
    val vapeurY = spec.y + 34
    // La vapeur et le frémissement des flammes ne s'arrêtent jamais : lus seulement au dessin.
    val temps = rememberInfiniteTransition(label = "vapeur")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "vapeur")

    Box(modifier.clipToBounds()) {
        // Le mur dans son propre calque : inutile de le redessiner avec la vapeur.
        Canvas(Modifier.fillMaxSize().graphicsLayer {}) {
            scene {
                drawRect(ombre, Offset(-400f, -400f), Size(L + 800, H + 400))
                image(mur, 0, -35, 1600, 663)
                drawRect(teinte, Offset(0f, -35f), Size(L, 675f), alpha = 0.15f)
                drawRect(
                    Brush.verticalGradient(
                        0f to ombre, .08f to ombre, .45f to ombre.copy(alpha = .5f), 1f to ombre.copy(alpha = 0f),
                        startY = 0f, endY = 540f,
                    ),
                    Offset(-400f, -400f), Size(L + 800, 940f),
                )
                withTransform({ scale(1f, 260f / 460f, Offset(800f, 440f)) }) {
                    drawCircle(
                        Brush.radialGradient(listOf(lampe.copy(alpha = .5f), lampe.copy(alpha = 0f)), Offset(800f, 440f), 460f),
                        460f, Offset(800f, 440f),
                    )
                }
                decor.forEach { (image, h, x) -> pose(image, h, x, PLANCHE) }
            }
            drawRect(Brush.verticalGradient(listOf(fondu.copy(alpha = 0f), fondu), startY = size.height * .9f, endY = size.height))
        }
        Canvas(Modifier.fillMaxSize()) {
            scene {
                if (four > 0f) withTransform({ scale(1f, 120f / 330f, Offset(800f, 545f)) }) {
                    drawCircle(
                        Brush.radialGradient(0f to Color(0xD9FF9A3D), .5f to Color(0x59FF7A2A), 1f to Color(0x00FF7A2A),
                            center = Offset(800f, 545f), radius = 330f),
                        330f, Offset(800f, 545f), alpha = four,
                    )
                }
                if (gaz && force > 0f) withTransform({ scale(1f, 56f / 185f, Offset(800f, 516f)) }) {
                    drawCircle(
                        Brush.radialGradient(0f to Color(0xB8FF9434), .55f to Color(0x47FF6E20), 1f to Color(0x00FF6E20),
                            center = Offset(800f, 516f), radius = 185f),
                        185f, Offset(800f, 516f), alpha = force,
                    )
                }
                if (gaz) image(bruleur, 654, 381, 292, 179)
                if (gaz && force > 0f) {
                    val pulse = sin(temps.value * 2 * PI * 3).toFloat()
                    val sx = 1f + 0.015f * pulse
                    val sy = (force * (1f + 0.045f * pulse)).coerceAtLeast(0.01f)
                    withTransform({ scale(sx, sy, Offset(800f, 536f)) }) {
                        image(flammes, 700, 442, 200, 94)
                    }
                }
                image(recipient, spec.x, spec.y, spec.w, spec.h)
                if (sauce > 0f) withTransform({ scale(1f, spec.sauceRy / spec.sauceRx, Offset(800f, spec.sauceY)) }) {
                    drawCircle(
                        Brush.radialGradient(0f to centre, .7f to milieu, 1f to tour,
                            center = Offset(800f, spec.sauceY), radius = spec.sauceRx),
                        spec.sauceRx, Offset(800f, spec.sauceY), alpha = sauce,
                    )
                }
            }
        }
        // Au-delà de six, les suivants arrivent quand l'étagère est vide.
        ingredients.forEachIndexed { i, ing ->
            val attend = ingredients.take(i / PLACES * PLACES).any { !it.dedans }
            Ingredient(ing, i % PLACES, attend, spec.chute)
        }
        Canvas(Modifier.fillMaxSize()) {
            scene {
                clipPath(bord) { image(recipient, spec.x, spec.y, spec.w, spec.h) }
                if (buee > 0f) BOUFFEES.forEachIndexed { i, (x, dy, r) ->
                    val f = (temps.value + i / 6f) % 1f
                    val a = buee * if (f < .25f) f * 4 else (1f - f) / .75f
                    val centre = Offset(x.toFloat(), (vapeurY + dy) - 170f * f)
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0xFFFFF6E4).copy(alpha = .75f * a), Color(0x00FFF6E4)), centre, r.toFloat()),
                        r.toFloat(), centre,
                    )
                }
            }
        }
    }
}

private val BOUFFEES = listOf(
    Triple(752, 0, 46), Triple(808, -6, 60), Triple(856, 2, 48),
    Triple(776, -4, 56), Triple(834, -2, 54), Triple(796, 2, 50),
)

@Composable
private fun Ingredient(ing: SurEtagere, place: Int, attend: Boolean, chuteMax: Float) {
    val d = dessinDe(ing.nom)
    val image = ImageBitmap.imageResource(d.image)
    val chute = remember { Animatable(if (ing.dedans) 1f else 0f) }
    LaunchedEffect(ing.dedans) {
        chute.animateTo(if (ing.dedans) 1f else 0f, tween(900, easing = CubicBezierEasing(.5f, -.3f, .8f, .6f)))
    }
    if (attend) return
    Canvas(Modifier.fillMaxSize()) {
        val f = chute.value
        if (f >= 1f) return@Canvas
        val x = 635 + place * 66
        scene {
            withTransform({
                translate((165f - place * 66f) * f, chuteMax * f)
                rotate((if (place % 2 == 1) 50f else -50f) * f, Offset(x.toFloat(), PLANCHE.toFloat()))
            }) { pose(image, d.hauteur, x, PLANCHE, alpha = 1f - ((f - .8f) / .2f).coerceIn(0f, 1f)) }
        }
    }
}

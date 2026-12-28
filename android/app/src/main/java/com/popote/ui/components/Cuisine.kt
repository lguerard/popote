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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * La cuisine du site (frontend/src/components/Cuisine.jsx), dessinée par
 * l'appli : mur, étagère et casserole en cuivre, dans le même repère de
 * 1600 × 600. Les ingrédients tombent dans la casserole quand l'étape les demande.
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
}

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

/** Un ingrédient du décor ; `dedans` : déjà dans la casserole. */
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

private const val FLAMMES =
    "M716 548c-8-20 8-26 8-40 14 14 16 28 8 40z" +
        "M752 548c-10-24 8-30 8-48 16 18 20 34 10 48z" +
        "M790 548c-10-26 10-34 10-52 16 20 20 38 10 52z" +
        "M830 548c-10-24 8-30 8-48 16 18 20 34 10 48z" +
        "M868 548c-8-20 8-26 8-40 14 14 16 28 8 40z"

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
    // Sans brûleur, la casserole est posée sur le plan de travail.
    val bas = if (gaz) 0f else 30f
    val mur = ImageBitmap.imageResource(R.drawable.img_cuisine)
    val casserole = ImageBitmap.imageResource(R.drawable.img_casserole)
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
    val bord = remember { PathParser().parsePathString("M640 396h61a99 37 0 0 0 198 0h61v140H640z").toPath() }
    val pied = remember { PathParser().parsePathString("M694 515h212M708 516v30M892 516v30").toPath() }
    val flammes = remember { PathParser().parsePathString(FLAMMES).toPath() }
    // La vapeur ne s'arrête jamais : elle n'est lue qu'au moment de dessiner.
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
                if (gaz && force > 0f) withTransform({ scale(1f, force, Offset(800f, 548f)) }) {
                    drawPath(flammes, Brush.verticalGradient(
                        0f to Color(0xFFFFB84D), .6f to Color(0xFFFF7A2A), 1f to Color(0xFF4AA8FF), startY = 496f, endY = 548f))
                }
                if (gaz) drawPath(pied, Color(0xFF14110F), style = Stroke(7f, cap = StrokeCap.Round))
                image(casserole, 669, 356 + bas.toInt(), 262, 160)
                if (sauce > 0f) withTransform({ translate(0f, bas); scale(1f, 28f / 90f, Offset(800f, 402f)) }) {
                    drawCircle(
                        Brush.radialGradient(0f to centre, .7f to milieu, 1f to tour,
                            center = Offset(800f, 402f), radius = 90f),
                        90f, Offset(800f, 402f), alpha = sauce,
                    )
                }
            }
        }
        // Au-delà de six, les suivants arrivent quand l'étagère est vide.
        ingredients.forEachIndexed { i, ing ->
            val attend = ingredients.take(i / PLACES * PLACES).any { !it.dedans }
            Ingredient(ing, i % PLACES, attend)
        }
        Canvas(Modifier.fillMaxSize()) {
            scene {
                withTransform({ translate(0f, bas) }) { clipPath(bord) { image(casserole, 669, 356, 262, 160) } }
                if (buee > 0f) BOUFFEES.forEachIndexed { i, (x, y, r) ->
                    val f = (temps.value + i / 6f) % 1f
                    val a = buee * if (f < .25f) f * 4 else (1f - f) / .75f
                    val centre = Offset(x.toFloat(), y - 170f * f)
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
    Triple(752, 390, 46), Triple(808, 384, 60), Triple(856, 392, 48),
    Triple(776, 386, 56), Triple(834, 388, 54), Triple(796, 392, 50),
)

@Composable
private fun Ingredient(ing: SurEtagere, place: Int, attend: Boolean) {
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
                translate((165f - place * 66f) * f, 130f * f)
                rotate((if (place % 2 == 1) 50f else -50f) * f, Offset(x.toFloat(), PLANCHE.toFloat()))
            }) { pose(image, d.hauteur, x, PLANCHE, alpha = 1f - ((f - .8f) / .2f).coerceIn(0f, 1f)) }
        }
    }
}

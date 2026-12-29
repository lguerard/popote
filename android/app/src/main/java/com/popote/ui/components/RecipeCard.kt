package com.popote.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.popote.R
import com.popote.data.Recipe
import com.popote.data.tr
import com.popote.ui.screens.sourceLabel

/** Retourne jusqu'à `max` ingrédients distincts (par dessin), en privilégiant les plus spécifiques. */
private fun ingredientsApercu(recipe: Recipe, max: Int = 4): Pair<List<String>, Int> {
    val ingredients = recipe.affichee().ingredients
    if (ingredients.isEmpty()) return emptyList<String>() to 0
    val vus = HashSet<String>()
    val specifiques = mutableListOf<String>()
    val generiques = mutableListOf<String>()
    for (ing in ingredients) {
        val nom = ing.name.trim()
        if (nom.isEmpty()) continue
        val key = dessin(nom)
        if (!vus.add(key)) continue
        if (key == "bocal") generiques.add(nom) else specifiques.add(nom)
    }
    val ordered = specifiques + generiques
    return ordered.take(max) to (ordered.size - max).coerceAtLeast(0)
}

@Composable
private fun IngredientMiniStrip(recipe: Recipe, chipSize: Dp = 24.dp, iconSize: Dp = 18.dp, max: Int = 4) {
    val (noms, reste) = ingredientsApercu(recipe, max)
    if (noms.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        noms.forEach { nom ->
            Surface(
                shape = CircleShape,
                color = cs.surfaceContainerHigh,
                border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.size(chipSize),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(imageIngredient(nom)),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
        }
        if (reste > 0) {
            Surface(shape = CircleShape, color = cs.surfaceContainerHigh) {
                Text(
                    "+$reste",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun FavoriteHeartButton(
    isFavorite: Boolean,
    onToggle: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onImage: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    val container = when {
        isFavorite -> cs.surface.copy(alpha = 0.95f)
        onImage -> Color.Black.copy(alpha = 0.42f)
        else -> cs.surfaceContainerHigh
    }
    val tint = when {
        isFavorite -> cs.primary
        onImage -> Color.White
        else -> cs.onSurfaceVariant
    }
    val label = tr(if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris")
    Surface(
        shape = CircleShape,
        color = container,
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Carte d'une recette en grille : photo/catégorie peinte, favori interactif,
 * titre, durée/note et aperçu d'ingrédients peints.
 */
@Composable
fun RecipeCard(
    recipe: Recipe,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
) {
    val titre = recipe.affichee().title
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val image = imageUrl(recipe.thumbnail_url, LocalServerUrl.current)
                if (image != null) {
                    SubcomposeAsyncImage(
                        model = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        error = { RecipePlaceholder(recipe.category) },
                        loading = { RecipePlaceholder(recipe.category) },
                    )
                } else {
                    RecipePlaceholder(recipe.category)
                }
                if (recipe.shared_by_name != null) {
                    Pill(
                        tr("De {0}", recipe.shared_by_name),
                        cs.inverseSurface,
                        cs.inverseOnSurface,
                        Modifier.align(Alignment.TopStart).padding(8.dp),
                    )
                }
                if (onToggleFavorite != null || recipe.is_favorite) {
                    FavoriteHeartButton(
                        isFavorite = recipe.is_favorite,
                        onToggle = onToggleFavorite,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                        onImage = true,
                    )
                }
                sourceLabel(recipe.source_type)?.let {
                    Pill(
                        it,
                        cs.surface.copy(alpha = 0.92f),
                        cs.onSurface,
                        Modifier.align(Alignment.BottomStart).padding(8.dp),
                    )
                }
            }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    titre,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val meta = listOfNotNull(
                        recipe.totalTime.takeIf { it > 0 }?.let { "$it min" },
                        recipe.category?.let { tr(it) }?.replaceFirstChar { it.uppercase() },
                    ).joinToString(" · ")
                    if (recipe.totalTime > 0) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                    }
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if ((recipe.rating ?: 0) > 0) {
                        Icon(Icons.Default.Star, null, Modifier.size(14.dp), tint = cs.primary)
                        Text(
                            "${recipe.rating}",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (recipe.cook_again == true) {
                        Icon(
                            Icons.Default.Repeat,
                            contentDescription = tr("À refaire"),
                            modifier = Modifier.size(14.dp),
                            tint = cs.tertiary,
                        )
                    }
                }
                IngredientMiniStrip(recipe)
            }
        }
    }
}

/**
 * Ligne compacte d'une recette en vue liste : vignette carrée, titre,
 * métadonnées, ingrédients peints et bouton favori.
 */
@Composable
fun RecipeListRow(
    recipe: Recipe,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
) {
    val titre = recipe.affichee().title
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(84.dp).clip(RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val image = imageUrl(recipe.thumbnail_url, LocalServerUrl.current)
                if (image != null) {
                    SubcomposeAsyncImage(
                        model = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        error = { RecipePlaceholder(recipe.category) },
                        loading = { RecipePlaceholder(recipe.category) },
                    )
                } else {
                    RecipePlaceholder(recipe.category)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    titre,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (recipe.totalTime > 0) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(13.dp), tint = cs.onSurfaceVariant)
                        Text(
                            "${recipe.totalTime} min",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    recipe.category?.let { cat ->
                        Text(
                            tr(cat).replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if ((recipe.rating ?: 0) > 0) {
                        Icon(Icons.Default.Star, null, Modifier.size(13.dp), tint = cs.primary)
                        Text(
                            "${recipe.rating}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (recipe.cook_again == true) {
                        Icon(
                            Icons.Default.Repeat,
                            contentDescription = tr("À refaire"),
                            modifier = Modifier.size(13.dp),
                            tint = cs.tertiary,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IngredientMiniStrip(recipe, chipSize = 20.dp, iconSize = 15.dp, max = 3)
                    sourceLabel(recipe.source_type)?.let { src ->
                        Surface(shape = CircleShape, color = cs.surfaceContainerHigh) {
                            Text(
                                src,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            if (onToggleFavorite != null || recipe.is_favorite) {
                FavoriteHeartButton(
                    isFavorite = recipe.is_favorite,
                    onToggle = onToggleFavorite,
                    onImage = false,
                )
            }
        }
    }
}

@DrawableRes
fun categoryDrawable(category: String?): Int = when (category) {
    "petit-déjeuner" -> R.drawable.cat_petit_dej
    "entrée" -> R.drawable.cat_entree
    "plat" -> R.drawable.cat_plat
    "dessert" -> R.drawable.cat_dessert
    "snack" -> R.drawable.cat_snack
    "soupe" -> R.drawable.cat_soupe
    "apéritif" -> R.drawable.cat_aperitif
    "boisson" -> R.drawable.cat_boisson
    "sauce" -> R.drawable.cat_sauce
    else -> R.drawable.cat_plat
}

@Composable
fun RecipePlaceholder(category: String?) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(categoryDrawable(category)),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(0.62f),
            )
        }
    }
}

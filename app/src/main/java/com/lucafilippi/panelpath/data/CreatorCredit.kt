package com.lucafilippi.panelpath.data

import com.google.gson.JsonObject

data class CreatorCredit(val name: String, val role: String) {
    // Never infer a cover credit from pencils, inks or a generic artist credit.
    fun category(): RatingCategory? = when (role.trim().lowercase()) {
        "cover", "cover artist", "cover art", "cover pencils", "cover inks" -> RatingCategory.COVER
        "pencils", "penciller", "penciler", "interior artist", "interior art", "inks", "inker" -> RatingCategory.INTERIOR
        "writer", "script", "story" -> RatingCategory.STORY
        else -> null
    }
}

internal fun SavedIssue.differentVariant(other: String?) =
    !coverVariant.isNullOrBlank() && !other.isNullOrBlank() && !coverVariant.equals(other, ignoreCase = true)

internal fun SavedIssue?.displayedCover(remote: CatalogIssue?) =
    this?.image ?: remote?.image?.takeUnless { this?.differentVariant(remote.variant) == true }

internal fun SavedIssue.mergeCredits(other: List<CreatorCredit>?, variant: String?) =
    combineCredits(credits, if (differentVariant(variant)) other?.filter { it.category() != RatingCategory.COVER } else other)

internal fun combineCredits(first: List<CreatorCredit>?, second: List<CreatorCredit>?) =
    (first.orEmpty() + second.orEmpty()).distinct().ifEmpty { null }

internal fun List<JsonObject>.creatorCredits(): List<CreatorCredit>? = flatMap { entry ->
    val name = entry.text("name") ?: entry.obj("creator")?.text("name") ?: return@flatMap emptyList()
    val roles = entry.array("role").mapNotNull {
        when {
            it.isJsonObject -> it.asJsonObject.text("name")
            it.isJsonPrimitive -> it.asString
            else -> null
        }
    } + entry.text("role").orEmpty().split(',')
    roles.map(String::trim).filter(String::isNotEmpty).map { CreatorCredit(name, it) }
}.distinct().ifEmpty { null }

internal fun JsonObject.storyCredits(): List<CreatorCredit>? = objects("story_set").flatMap { story ->
    val type = (story.obj("type")?.text("name") ?: story.text("type"))?.lowercase()
    buildList {
        fun credit(field: String, role: String) {
            story.text(field)?.trim()?.takeUnless { it == "?" || it == "-" }?.let { add(CreatorCredit(it, role)) }
        }
        when (type) {
            "cover" -> {
                credit("pencils", "Cover pencils")
                credit("inks", "Cover inks")
            }
            "comic story", "story" -> {
                credit("script", "Script")
                credit("pencils", "Pencils")
                credit("inks", "Inks")
            }
        }
    }
}.distinct().ifEmpty { null }

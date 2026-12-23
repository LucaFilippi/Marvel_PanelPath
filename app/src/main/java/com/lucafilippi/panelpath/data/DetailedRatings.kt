package com.lucafilippi.panelpath.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val RATINGS_MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (column in listOf("storyRating", "artworkRating", "coverRating")) {
            db.execSQL("ALTER TABLE issues ADD COLUMN $column INTEGER")
            db.execSQL("ALTER TABLE issues ADD COLUMN ${column}UpdatedAt INTEGER")
        }
        db.execSQL("ALTER TABLE issues ADD COLUMN credits TEXT")
    }
}

enum class RatingCategory { OVERALL, STORY, INTERIOR, COVER }

fun SavedIssue.score(category: RatingCategory): Int? = when (category) {
    RatingCategory.OVERALL -> rating
    RatingCategory.STORY -> storyRating
    RatingCategory.INTERIOR -> artworkRating
    RatingCategory.COVER -> coverRating
}

fun SavedIssue.scoredAt(category: RatingCategory): Long? = when (category) {
    RatingCategory.OVERALL -> ratingUpdatedAt
    RatingCategory.STORY -> storyRatingUpdatedAt
    RatingCategory.INTERIOR -> artworkRatingUpdatedAt
    RatingCategory.COVER -> coverRatingUpdatedAt
}

val SavedIssue.hasRating get() = RatingCategory.entries.any { score(it) != null }

// A timestamp with no value is an explicit clear. Absent fields in old backups have neither.
internal fun SavedIssue.mergeRatings(other: SavedIssue): SavedIssue {
    fun newest(category: RatingCategory): SavedIssue {
        val incoming = other.scoredAt(category)
        val local = scoredAt(category)
        return if ((incoming != null && (local == null || incoming > local)) ||
            (local == null && score(category) == null)) other else this
    }
    val overall = newest(RatingCategory.OVERALL)
    val story = newest(RatingCategory.STORY)
    val art = newest(RatingCategory.INTERIOR)
    val cover = if (differentVariant(other.coverVariant)) this else newest(RatingCategory.COVER)
    return copy(rating = overall.rating, ratingUpdatedAt = overall.ratingUpdatedAt,
        storyRating = story.storyRating, storyRatingUpdatedAt = story.storyRatingUpdatedAt,
        artworkRating = art.artworkRating, artworkRatingUpdatedAt = art.artworkRatingUpdatedAt,
        coverRating = cover.coverRating, coverRatingUpdatedAt = cover.coverRatingUpdatedAt)
}

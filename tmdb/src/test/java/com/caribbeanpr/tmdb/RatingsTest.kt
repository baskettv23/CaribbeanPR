package com.caribbeanpr.tmdb

import org.junit.Assert.assertEquals
import org.junit.Test

class RatingsTest {
    @Test
    fun readsRottenTomatoesAndMetacritic() {
        val r = RatingsRepository.toRatings(
            OmdbResponse(
                response = "True",
                imdbRating = "9.3",
                metascore = "N/A",
                ratings = listOf(OmdbRating("Internet Movie Database", "9.3/10"), OmdbRating("Rotten Tomatoes", "89%"), OmdbRating("Metacritic", "82/100")),
            )
        )
        assertEquals(9.3, r.imdb!!, 0.001)
        assertEquals(89, r.rottenTomatoes)
        assertEquals(82, r.metacritic)
    }

    @Test
    fun rpdbUrl() {
        assertEquals(
            "https://api.ratingposterdb.com/k/tmdb/poster-default/series-1396.jpg?fallback=true",
            RatingsRepository.rpdbPoster("k", "tv", 1396),
        )
    }

    @Test
    fun allCatalogsHaveUniqueKeys() {
        listOf("movie", "tv").forEach { t ->
            val keys = TmdbCatalogs.base(t).map { it.key }
            assertEquals(keys.size, keys.toSet().size)
        }
    }
}

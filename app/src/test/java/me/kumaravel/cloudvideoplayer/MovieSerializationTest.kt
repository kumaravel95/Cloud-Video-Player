package me.kumaravel.cloudvideoplayer

import kotlinx.serialization.json.Json
import me.kumaravel.cloudvideoplayer.data.model.MovieListResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MovieSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesMovieListWithOptionalAndUnknownFields() {
        val payload = """
            {
              "version": 2,
              "movies": [
                {
                  "title": "Big Buck Bunny",
                  "url": "https://example.com/bbb.mp4?sig=a+b%2Fc",
                  "poster": "https://example.com/bbb.jpg",
                  "description": "Short animated film",
                  "extraField": 123
                },
                {
                  "title": "Minimal Entry",
                  "url": "https://example.com/minimal.mp4"
                }
              ]
            }
        """.trimIndent()

        val response = json.decodeFromString<MovieListResponse>(payload)
        assertEquals(2, response.movies.size)
        assertEquals("Big Buck Bunny", response.movies[0].title)
        assertEquals("https://example.com/bbb.mp4?sig=a+b%2Fc", response.movies[0].url)
        assertEquals("Short animated film", response.movies[0].description)
        assertNull(response.movies[1].poster)
        assertNull(response.movies[1].description)
    }
}

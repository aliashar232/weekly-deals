package ca.weeklydeals.app.data.deals

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmazonImageUrlTest {
    private val hosts = listOf(
        "m.media-amazon.com",
        "images-na.ssl-images-amazon.com",
        "images-eu.ssl-images-amazon.com",
    )

    @Test
    fun `accepts every allowed host and image extension`() {
        for (host in hosts) {
            for (extension in listOf("jpg", "jpeg", "png", "webp")) {
                val url = "https://$host/images/I/A+_.,%20~-z.$extension"
                assertTrue(url, isAmazonImageUrl(url))
            }
        }
    }

    @Test
    fun `accepts default and https ports but rejects other ports`() {
        assertTrue(isAmazonImageUrl("https://m.media-amazon.com/images/I/a.jpg"))
        assertTrue(isAmazonImageUrl("https://m.media-amazon.com:443/images/I/a.jpg"))
        for (port in listOf(0, 80, 442, 444, 65_535)) {
            assertFalse(isAmazonImageUrl("https://m.media-amazon.com:$port/images/I/a.jpg"))
        }
    }

    @Test
    fun `rejects empty malformed non-https and misleading hosts`() {
        val urls = listOf(
            "", "   ", "not a url", "https://[", "//m.media-amazon.com/images/I/a.jpg",
            "http://m.media-amazon.com/images/I/a.jpg",
            "https://example.com/images/I/a.jpg",
            "https://m.media-amazon.com.example.com/images/I/a.jpg",
            "https://example.com@m.media-amazon.com/images/I/a.jpg",
            "https://user:password@m.media-amazon.com/images/I/a.jpg",
        )
        for (url in urls) assertFalse(url, isAmazonImageUrl(url))
    }

    @Test
    fun `rejects queries fragments credentials and paths outside the image contract`() {
        val paths = listOf(
            "/images/I/a.gif", "/images/I/a.JPG", "/images/I/", "/images/a.jpg",
            "/other/I/a.jpg", "/images/I/café-🍁.png", "/images/I/a.jpg?size=large",
            "/images/I/a.jpg#preview", "/images/I/bad%zz.jpg",
        )
        for (path in paths) {
            assertFalse(path, isAmazonImageUrl("https://m.media-amazon.com$path"))
        }
    }

    @Test
    fun `very long paths follow the same filename rules`() {
        val name = "a".repeat(8_192)
        assertTrue(isAmazonImageUrl("https://m.media-amazon.com/images/I/$name.webp"))
        assertFalse(isAmazonImageUrl("https://m.media-amazon.com/images/I/$name.gif"))
        assertFalse(isAmazonImageUrl("https://m.media-amazon.com/images/I/$name.jpg/extra"))
    }
}

package io.rns.evalauncher;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Plain JVM tests for online wallpaper parsing, HTML-gate detection, and caption merging. */
public class WallpaperFetcherTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void detectsHtmlLoginGateResponses() {
        assertTrue(WallpaperFetcher.isHtmlResponse("<!DOCTYPE html><html><title>Welcome to Reddit</title></html>"));
        assertTrue(WallpaperFetcher.isHtmlResponse("\uFEFF  <html><body>Sign in</body></html>"));
        assertFalse(WallpaperFetcher.isHtmlResponse("<?xml version=\"1.0\"?><feed></feed>"));
        assertFalse(WallpaperFetcher.isHtmlResponse("{\"data\":[]}"));
        assertFalse(WallpaperFetcher.isHtmlResponse(""));
        assertFalse(WallpaperFetcher.isHtmlResponse(null));
    }

    @Test
    public void unescapesHtmlEntitiesAndPreservesQuerySignatures() {
        String escaped = "https://preview.redd.it/abc123.jpg?width=1920&amp;format=pjpg&amp;s=deadbeef";
        assertEquals(
                "https://preview.redd.it/abc123.jpg?width=1920&format=pjpg&s=deadbeef",
                WallpaperFetcher.unescapeHtmlEntities(escaped)
        );
    }

    @Test
    public void normalizesImageExtensionsAcrossQueryStrings() {
        assertEquals(".jpg", WallpaperFetcher.imageExtensionFromUrl("https://example.com/a.jpg"));
        assertEquals(".jpg", WallpaperFetcher.imageExtensionFromUrl("https://example.com/a.JPEG?w=1080"));
        assertEquals(".png", WallpaperFetcher.imageExtensionFromUrl("https://w.wallhaven.cc/full/x1/wallhaven-x123.png"));
        assertEquals(".webp", WallpaperFetcher.imageExtensionFromUrl("https://example.com/a.webp#preview"));
        assertEquals(".jpg", WallpaperFetcher.imageExtensionFromUrl("https://example.com/noext"));
    }

    @Test
    public void parsesRedditRssPreservingPreviewSignaturesAndCaptions() {
        String rss = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<feed xmlns=\"http://www.w3.org/2005/Atom\">"
                + "<entry><title>Alpine Dusk\t4K</title><content type=\"html\">"
                + "&lt;img src=\"https://preview.redd.it/sunset-01.jpg?width=1920&amp;auto=webp&amp;s=999\" /&gt;"
                + "</content></entry>"
                + "<entry><title>Forest Fog</title><content type=\"html\">"
                + "https://i.redd.it/forest_2.png"
                + "</content></entry>"
                + "</feed>";

        List<WallpaperFetcher.RemoteWallpaper> items = WallpaperFetcher.parseRedditRss(rss);
        assertEquals(2, items.size());
        assertEquals("https://preview.redd.it/sunset-01.jpg?width=1920&auto=webp&s=999", items.get(0).url);
        assertEquals("Alpine Dusk 4K", items.get(0).caption);
        assertTrue(items.get(0).fileName.startsWith("reddit_"));
        assertTrue(items.get(0).fileName.endsWith(".jpg"));

        assertEquals("https://i.redd.it/forest_2.png", items.get(1).url);
        assertEquals("Forest Fog", items.get(1).caption);
        assertTrue(items.get(1).fileName.endsWith(".png"));
    }

    @Test
    public void rejectsHtmlGateFromRedditRssParser() {
        String loginHtml = "\n<!DOCTYPE html><html><head><title>Welcome to Reddit</title></head>"
                + "<body><img src=\"https://www.redditstatic.com/favicon.png\"/></body></html>";
        assertTrue(WallpaperFetcher.parseRedditRss(loginHtml).isEmpty());
    }

    @Test
    public void mergesAndRemovesCaptionsCleanly() throws Exception {
        File folder = temp.newFolder("wallpapers");
        File captionsFile = new File(folder, WallpaperCaptions.FILE_NAME);
        Files.write(
                captionsFile.toPath(),
                Collections.singletonList("existing.jpg\tExisting Title"),
                StandardCharsets.UTF_8
        );

        Map<String, String> incoming = new LinkedHashMap<>();
        incoming.put("bing_20261204.jpg", "Cheetah\tLove\nKenya");
        WallpaperFetcher.mergeCaptions(captionsFile, incoming);

        Map<String, String> loaded = WallpaperCaptions.read(folder);
        assertEquals("Existing Title", loaded.get("existing.jpg"));
        assertEquals("Cheetah Love Kenya", loaded.get("bing_20261204.jpg"));

        WallpaperFetcher.removeCaption(captionsFile, "existing.jpg");
        Map<String, String> afterFirstRemove = WallpaperCaptions.read(folder);
        assertNull(afterFirstRemove.get("existing.jpg"));
        assertEquals("Cheetah Love Kenya", afterFirstRemove.get("bing_20261204.jpg"));

        WallpaperFetcher.removeCaption(captionsFile, "bing_20261204.jpg");
        assertFalse(captionsFile.exists());
    }
}

package io.rns.evalauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fetches landscape wallpapers from online sources (Reddit r/wallpapers, Wallhaven, Bing Daily),
 * validates image integrity and 4K bounds, and writes captions into wallpapers/captions.txt.
 */
public final class WallpaperFetcher {
    private static final String TAG = "TvHome.WallpaperFetcher";
    private static final String REDDIT_USER_AGENT = "android:io.rns.evalauncher:v5.5 (by /u/therajatshahare)";
    private static final String CLIENT_USER_AGENT = "EVA-TV-Launcher/5.5 (Android TV)";

    private static final String REDDIT_JSON_URL = "https://www.reddit.com/r/wallpapers/hot.json?limit=25&raw_json=1";
    private static final String REDDIT_RSS_URL = "https://www.reddit.com/r/wallpapers/.rss";
    private static final String WALLHAVEN_SEARCH_URL = "https://wallhaven.cc/api/v1/search?categories=100&purity=100&sorting=toplist&topRange=1M&atleast=1920x1080&ratios=16x9,16x10&page=";
    private static final String BING_ARCHIVE_URL = "https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=en-US";

    private static final String PREFS_NAME = "wallpaper_fetcher";
    private static final String KEY_WALLHAVEN_PAGE = "wallhaven_page";
    private static final int MAX_WALLHAVEN_PAGES = 5;
    private static final int BATCH_DOWNLOAD_LIMIT = 6;
    private static final long MIN_IMAGE_BYTES = 10 * 1024L;
    private static final long MAX_IMAGE_BYTES = 10 * 1024 * 1024L;
    private static final int MAX_REDIRECTS = 5;

    private static final Pattern RSS_ENTRY_PATTERN = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL);
    private static final Pattern RSS_TITLE_PATTERN = Pattern.compile("<title[^>]*>(.*?)</title>", Pattern.DOTALL);
    private static final Pattern REDDIT_IMAGE_URL_PATTERN = Pattern.compile(
            "https://(?:i|preview)\\.redd\\.it/[A-Za-z0-9_.-]+\\.(?:jpg|jpeg|png|webp)(?:\\?[^\"'\\s<>]*)?",
            Pattern.CASE_INSENSITIVE
    );

    private static final AtomicBoolean FETCH_IN_PROGRESS = new AtomicBoolean(false);

    public interface Callback {
        void onComplete(boolean success, String message);
    }

    static final class RemoteWallpaper {
        final String fileName;
        final String url;
        final String caption;

        RemoteWallpaper(String fileName, String url, String caption) {
            this.fileName = fileName;
            this.url = url;
            this.caption = caption;
        }
    }

    public static void fetchFromReddit(Context context, Callback callback) {
        fetchOnlineWallpapers(context, false, callback);
    }

    public static void fetchOnlineWallpapers(Context context, boolean forceRefresh, Callback callback) {
        if (context == null) {
            notifyCallback(callback, false, "Context unavailable.");
            return;
        }
        final Context appContext = context.getApplicationContext();
        if (!FETCH_IN_PROGRESS.compareAndSet(false, true)) {
            notifyCallback(callback, false, "Already fetching wallpapers...");
            return;
        }

        new Thread(() -> {
            try {
                File dir = Config.dir(appContext);
                if (dir == null) {
                    notifyCallback(callback, false, "Storage unavailable.");
                    return;
                }
                File wallpapersDir = new File(dir, "wallpapers");
                if (!wallpapersDir.exists() && !wallpapersDir.mkdirs()) {
                    notifyCallback(callback, false, "Could not create wallpapers folder.");
                    return;
                }

                SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                int page = prefs.getInt(KEY_WALLHAVEN_PAGE, 1);
                if (page < 1 || page > MAX_WALLHAVEN_PAGES) page = 1;

                Map<String, RemoteWallpaper> uniqueCandidates = new LinkedHashMap<>();
                List<String> activeSources = new ArrayList<>();

                List<RemoteWallpaper> redditItems = fetchRedditCandidates();
                if (!redditItems.isEmpty()) {
                    activeSources.add("Reddit");
                    addAllUnique(uniqueCandidates, redditItems);
                }

                List<RemoteWallpaper> wallhavenItems = fetchWallhavenCandidates(page);
                if (forceRefresh && wallhavenItems.isEmpty() && page != 1) {
                    wallhavenItems = fetchWallhavenCandidates(1);
                }
                if (!wallhavenItems.isEmpty()) {
                    activeSources.add("Wallhaven");
                    addAllUnique(uniqueCandidates, wallhavenItems);
                }

                List<RemoteWallpaper> bingItems = fetchBingCandidates();
                if (!bingItems.isEmpty()) {
                    activeSources.add("Bing");
                    addAllUnique(uniqueCandidates, bingItems);
                }

                if (forceRefresh) {
                    int nextPage = (page % MAX_WALLHAVEN_PAGES) + 1;
                    List<RemoteWallpaper> extraWallhaven = fetchWallhavenCandidates(nextPage);
                    if (!extraWallhaven.isEmpty()) {
                        if (!activeSources.contains("Wallhaven")) activeSources.add("Wallhaven");
                        addAllUnique(uniqueCandidates, extraWallhaven);
                    }
                }

                if (uniqueCandidates.isEmpty()) {
                    notifyCallback(callback, false, "Could not reach online wallpaper sources. Check your connection.");
                    return;
                }

                int downloaded = 0;
                int alreadyCached = 0;
                Map<String, String> newCaptions = new LinkedHashMap<>();

                for (RemoteWallpaper item : uniqueCandidates.values()) {
                    File outFile = new File(wallpapersDir, item.fileName);
                    if (outFile.exists() && outFile.length() > MIN_IMAGE_BYTES) {
                        alreadyCached++;
                        continue;
                    }
                    if (downloadAndValidateImage(item.url, outFile)) {
                        downloaded++;
                        if (item.caption != null && !item.caption.isEmpty()) {
                            newCaptions.put(item.fileName, item.caption);
                        }
                        if (downloaded >= BATCH_DOWNLOAD_LIMIT) break;
                    }
                }

                if (!newCaptions.isEmpty()) {
                    mergeCaptions(new File(wallpapersDir, WallpaperCaptions.FILE_NAME), newCaptions);
                }

                if (downloaded > 0) {
                    if (forceRefresh) {
                        prefs.edit().putInt(KEY_WALLHAVEN_PAGE, (page % MAX_WALLHAVEN_PAGES) + 1).apply();
                    }
                    String sourceLabel = activeSources.isEmpty() ? "" : " (" + String.join(", ", activeSources) + ")";
                    String plural = downloaded == 1 ? "wallpaper" : "wallpapers";
                    notifyCallback(callback, true, "Added " + downloaded + " " + plural + sourceLabel);
                } else if (alreadyCached > 0) {
                    if (forceRefresh) {
                        prefs.edit().putInt(KEY_WALLHAVEN_PAGE, (page % MAX_WALLHAVEN_PAGES) + 1).apply();
                    }
                    notifyCallback(callback, false, "Wallpapers are already up to date.");
                } else {
                    notifyCallback(callback, false, "Could not download wallpapers. Try Refresh again.");
                }
            } catch (Exception e) {
                Log.e(TAG, "Fetch failed", e);
                notifyCallback(callback, false, "Fetch failed: " + e.getMessage());
            } finally {
                FETCH_IN_PROGRESS.set(false);
            }
        }).start();
    }

    private static void notifyCallback(Callback callback, boolean success, String message) {
        if (callback != null) {
            callback.onComplete(success, message);
        }
    }

    private static void addAllUnique(Map<String, RemoteWallpaper> target, List<RemoteWallpaper> items) {
        for (RemoteWallpaper item : items) {
            if (item != null && item.fileName != null && !target.containsKey(item.fileName)) {
                target.put(item.fileName, item);
            }
        }
    }

    private static List<RemoteWallpaper> fetchRedditCandidates() {
        try {
            String jsonStr = fetchStringWithRedirects(REDDIT_JSON_URL, REDDIT_USER_AGENT, "application/json");
            List<RemoteWallpaper> fromJson = parseRedditJson(jsonStr);
            if (!fromJson.isEmpty()) return fromJson;
        } catch (Exception e) {
            Log.w(TAG, "Reddit JSON unavailable: " + e.getMessage());
        }

        try {
            String rssXml = fetchStringWithRedirects(REDDIT_RSS_URL, REDDIT_USER_AGENT, "application/atom+xml,application/xml,text/xml");
            return parseRedditRss(rssXml);
        } catch (Exception e) {
            Log.w(TAG, "Reddit RSS unavailable: " + e.getMessage());
        }
        return new ArrayList<>();
    }

    private static List<RemoteWallpaper> fetchWallhavenCandidates(int page) {
        try {
            String jsonStr = fetchStringWithRedirects(WALLHAVEN_SEARCH_URL + page, CLIENT_USER_AGENT, "application/json");
            return parseWallhavenJson(jsonStr);
        } catch (Exception e) {
            Log.w(TAG, "Wallhaven fetch unavailable: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    private static List<RemoteWallpaper> fetchBingCandidates() {
        try {
            String jsonStr = fetchStringWithRedirects(BING_ARCHIVE_URL, CLIENT_USER_AGENT, "application/json");
            return parseBingJson(jsonStr);
        } catch (Exception e) {
            Log.w(TAG, "Bing wallpaper fetch unavailable: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    static boolean isHtmlResponse(String body) {
        if (body == null) return false;
        String trimmed = body.trim();
        if (trimmed.startsWith("\uFEFF")) trimmed = trimmed.substring(1).trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return lower.startsWith("<!doctype html") || lower.startsWith("<html");
    }

    static String unescapeHtmlEntities(String text) {
        if (text == null || text.isEmpty()) return "";
        return text.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'");
    }

    static String imageExtensionFromUrl(String url) {
        if (url == null) return ".jpg";
        String path = url;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        int hash = path.indexOf('#');
        if (hash >= 0) path = path.substring(0, hash);
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) return ".png";
        if (lower.endsWith(".webp")) return ".webp";
        return ".jpg";
    }

    static String sanitizeCaption(String raw) {
        if (raw == null) return "";
        String cleaned = unescapeHtmlEntities(raw)
                .replace('\t', ' ')
                .replace('\r', ' ')
                .replace('\n', ' ')
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.length() > WallpaperCaptions.MAX_LENGTH) {
            cleaned = cleaned.substring(0, WallpaperCaptions.MAX_LENGTH).trim();
        }
        return cleaned;
    }

    private static boolean hasImageExtension(String url) {
        if (url == null) return false;
        String path = url;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        int hash = path.indexOf('#');
        if (hash >= 0) path = path.substring(0, hash);
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp");
    }

    static List<RemoteWallpaper> parseRedditRss(String xmlContent) {
        List<RemoteWallpaper> items = new ArrayList<>();
        if (xmlContent == null || xmlContent.isEmpty() || isHtmlResponse(xmlContent)) {
            return items;
        }
        List<String> seenUrls = new ArrayList<>();
        Matcher entryMatcher = RSS_ENTRY_PATTERN.matcher(xmlContent);
        boolean foundEntries = false;
        while (entryMatcher.find()) {
            foundEntries = true;
            String entry = entryMatcher.group(1);
            String caption = "";
            Matcher titleMatcher = RSS_TITLE_PATTERN.matcher(entry);
            if (titleMatcher.find()) {
                caption = sanitizeCaption(titleMatcher.group(1));
            }
            Matcher imgMatcher = REDDIT_IMAGE_URL_PATTERN.matcher(entry);
            if (imgMatcher.find()) {
                String imgUrl = unescapeHtmlEntities(imgMatcher.group());
                if (!seenUrls.contains(imgUrl)) {
                    seenUrls.add(imgUrl);
                    String fileName = "reddit_" + Integer.toHexString(imgUrl.hashCode()) + imageExtensionFromUrl(imgUrl);
                    items.add(new RemoteWallpaper(fileName, imgUrl, caption));
                }
            }
        }
        if (!foundEntries) {
            Matcher imgMatcher = REDDIT_IMAGE_URL_PATTERN.matcher(xmlContent);
            while (imgMatcher.find()) {
                String imgUrl = unescapeHtmlEntities(imgMatcher.group());
                if (!seenUrls.contains(imgUrl)) {
                    seenUrls.add(imgUrl);
                    String fileName = "reddit_" + Integer.toHexString(imgUrl.hashCode()) + imageExtensionFromUrl(imgUrl);
                    items.add(new RemoteWallpaper(fileName, imgUrl, ""));
                }
            }
        }
        return items;
    }

    static List<RemoteWallpaper> parseRedditJson(String jsonStr) {
        List<RemoteWallpaper> items = new ArrayList<>();
        if (jsonStr == null || isHtmlResponse(jsonStr) || !jsonStr.trim().startsWith("{")) {
            return items;
        }
        try {
            JSONObject root = new JSONObject(jsonStr);
            JSONObject data = root.optJSONObject("data");
            JSONArray children = data == null ? null : data.optJSONArray("children");
            if (children == null) return items;

            List<String> seenUrls = new ArrayList<>();
            for (int i = 0; i < children.length(); i++) {
                JSONObject child = children.optJSONObject(i);
                JSONObject post = child == null ? null : child.optJSONObject("data");
                if (post == null || post.optBoolean("over_18", false)) continue;

                String caption = sanitizeCaption(post.optString("title", ""));
                String directUrl = unescapeHtmlEntities(post.optString("url_overridden_by_dest", post.optString("url", "")));
                String chosenUrl = null;

                if (hasImageExtension(directUrl) && directUrl.startsWith("https://")) {
                    chosenUrl = directUrl;
                }

                if (chosenUrl == null) {
                    JSONObject preview = post.optJSONObject("preview");
                    JSONArray images = preview == null ? null : preview.optJSONArray("images");
                    if (images != null && images.length() > 0) {
                        JSONObject first = images.optJSONObject(0);
                        JSONObject source = first == null ? null : first.optJSONObject("source");
                        if (source != null) {
                            int w = source.optInt("width", 0);
                            int h = source.optInt("height", 0);
                            String previewUrl = unescapeHtmlEntities(source.optString("url", ""));
                            if (previewUrl.startsWith("https://") && (w == 0 || h == 0 || w >= h)) {
                                chosenUrl = previewUrl;
                            }
                        }
                    }
                }

                if (chosenUrl == null && post.optBoolean("is_gallery", false)) {
                    JSONObject mediaMeta = post.optJSONObject("media_metadata");
                    if (mediaMeta != null) {
                        Iterator<String> keys = mediaMeta.keys();
                        while (keys.hasNext()) {
                            JSONObject entry = mediaMeta.optJSONObject(keys.next());
                            JSONObject s = entry == null ? null : entry.optJSONObject("s");
                            if (s != null) {
                                int w = s.optInt("x", 0);
                                int h = s.optInt("y", 0);
                                String u = unescapeHtmlEntities(s.optString("u", ""));
                                if (u.startsWith("https://") && (w == 0 || h == 0 || w >= h)) {
                                    chosenUrl = u;
                                    break;
                                }
                            }
                        }
                    }
                }

                if (chosenUrl != null && !seenUrls.contains(chosenUrl)) {
                    seenUrls.add(chosenUrl);
                    String fileName = "reddit_" + Integer.toHexString(chosenUrl.hashCode()) + imageExtensionFromUrl(chosenUrl);
                    items.add(new RemoteWallpaper(fileName, chosenUrl, caption));
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Reddit JSON parse error: " + e.getMessage());
        }
        return items;
    }

    static List<RemoteWallpaper> parseWallhavenJson(String jsonStr) {
        List<RemoteWallpaper> items = new ArrayList<>();
        if (jsonStr == null || isHtmlResponse(jsonStr) || !jsonStr.trim().startsWith("{")) {
            return items;
        }
        try {
            JSONObject root = new JSONObject(jsonStr);
            JSONArray data = root.optJSONArray("data");
            if (data == null) return items;

            for (int i = 0; i < data.length(); i++) {
                JSONObject entry = data.optJSONObject(i);
                if (entry == null) continue;
                String path = entry.optString("path", "");
                if (!path.startsWith("https://")) continue;

                int w = entry.optInt("dimension_x", 0);
                int h = entry.optInt("dimension_y", 0);
                if (w > 0 && h > 0 && w < h) continue;

                String id = entry.optString("id", "").replaceAll("[^A-Za-z0-9_-]", "");
                if (id.isEmpty()) id = Integer.toHexString(path.hashCode());
                String resolution = entry.optString("resolution", "").trim();
                String caption = sanitizeCaption(resolution.isEmpty() ? "Wallhaven " + id : "Wallhaven " + id + " (" + resolution + ")");
                String fileName = "wh_" + id + imageExtensionFromUrl(path);
                items.add(new RemoteWallpaper(fileName, path, caption));
            }
        } catch (Exception e) {
            Log.w(TAG, "Wallhaven JSON parse error: " + e.getMessage());
        }
        return items;
    }

    static List<RemoteWallpaper> parseBingJson(String jsonStr) {
        List<RemoteWallpaper> items = new ArrayList<>();
        if (jsonStr == null || isHtmlResponse(jsonStr) || !jsonStr.trim().startsWith("{")) {
            return items;
        }
        try {
            JSONObject root = new JSONObject(jsonStr);
            JSONArray images = root.optJSONArray("images");
            if (images == null) return items;

            for (int i = 0; i < images.length(); i++) {
                JSONObject entry = images.optJSONObject(i);
                if (entry == null) continue;

                String urlbase = entry.optString("urlbase", "").trim();
                String rawUrl = entry.optString("url", "").trim();
                String imgUrl;
                if (!urlbase.isEmpty() && urlbase.startsWith("/")) {
                    imgUrl = "https://www.bing.com" + urlbase + "_1920x1080.jpg";
                } else if (rawUrl.startsWith("/")) {
                    imgUrl = "https://www.bing.com" + rawUrl;
                } else if (rawUrl.startsWith("https://")) {
                    imgUrl = rawUrl;
                } else {
                    continue;
                }

                String startDate = entry.optString("startdate", "").replaceAll("[^A-Za-z0-9_-]", "");
                String key = startDate.isEmpty() ? Integer.toHexString(imgUrl.hashCode()) : startDate;
                String title = entry.optString("title", "").trim();
                if (title.isEmpty()) {
                    String copyright = entry.optString("copyright", "").trim();
                    int paren = copyright.indexOf(" (");
                    title = paren > 0 ? copyright.substring(0, paren) : copyright;
                }
                String caption = sanitizeCaption(title.isEmpty() ? "Bing Daily " + key : title);
                items.add(new RemoteWallpaper("bing_" + key + ".jpg", imgUrl, caption));
            }
        } catch (Exception e) {
            Log.w(TAG, "Bing JSON parse error: " + e.getMessage());
        }
        return items;
    }

    static void mergeCaptions(File captionsFile, Map<String, String> newEntries) {
        if (captionsFile == null || newEntries == null || newEntries.isEmpty()) return;
        File folder = captionsFile.getParentFile();
        if (folder != null && !folder.exists() && !folder.mkdirs()) return;

        Map<String, String> merged = new LinkedHashMap<>(WallpaperCaptions.read(folder));
        for (Map.Entry<String, String> entry : newEntries.entrySet()) {
            String key = entry.getKey();
            String val = sanitizeCaption(entry.getValue());
            if (key != null && !key.isEmpty() && !val.isEmpty()) {
                merged.put(key, val);
            }
        }
        if (merged.isEmpty()) return;
        writeCaptionsAtomic(captionsFile, merged);
    }

    static void removeCaption(File captionsFile, String fileName) {
        if (captionsFile == null || fileName == null || fileName.isEmpty() || !captionsFile.isFile()) return;
        File folder = captionsFile.getParentFile();
        Map<String, String> remaining = new LinkedHashMap<>(WallpaperCaptions.read(folder));
        if (remaining.remove(fileName) == null) return;
        if (remaining.isEmpty()) {
            captionsFile.delete();
            return;
        }
        writeCaptionsAtomic(captionsFile, remaining);
    }

    private static void writeCaptionsAtomic(File captionsFile, Map<String, String> entries) {
        File folder = captionsFile.getParentFile();
        File tmpFile = new File(folder, captionsFile.getName() + ".tmp");
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(tmpFile), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                writer.write(entry.getKey());
                writer.write('\t');
                writer.write(entry.getValue());
                writer.write('\n');
            }
        } catch (IOException e) {
            Log.w(TAG, "Failed writing captions: " + e.getMessage());
            tmpFile.delete();
            return;
        }
        if (captionsFile.exists()) {
            captionsFile.delete();
        }
        if (!tmpFile.renameTo(captionsFile)) {
            tmpFile.delete();
        }
    }

    private static HttpURLConnection openConnectionWithRedirects(String initialUrl, String userAgent, String accept) throws IOException {
        String currentUrl = initialUrl;
        for (int redirects = 0; redirects < MAX_REDIRECTS; redirects++) {
            URL url = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", userAgent);
            if (accept != null && !accept.isEmpty()) {
                conn.setRequestProperty("Accept", accept);
            }
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);

            int status = conn.getResponseCode();
            if (status == HttpURLConnection.HTTP_MOVED_TEMP
                    || status == HttpURLConnection.HTTP_MOVED_PERM
                    || status == HttpURLConnection.HTTP_SEE_OTHER
                    || status == 307
                    || status == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isEmpty()) {
                    throw new IOException("Redirect without Location header");
                }
                currentUrl = new URL(url, location).toString();
                continue;
            }
            if (status == HttpURLConnection.HTTP_OK) {
                return conn;
            }
            conn.disconnect();
            throw new IOException("HTTP " + status);
        }
        throw new IOException("Too many redirects");
    }

    private static String fetchStringWithRedirects(String initialUrl, String userAgent, String accept) throws IOException {
        HttpURLConnection conn = openConnectionWithRedirects(initialUrl, userAgent, accept);
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        } finally {
            conn.disconnect();
        }
    }

    private static boolean downloadAndValidateImage(String urlStr, File outFile) {
        File parent = outFile.getParentFile();
        File tmpFile = new File(parent, outFile.getName() + ".tmp");
        if (tmpFile.exists()) tmpFile.delete();

        HttpURLConnection conn = null;
        try {
            conn = openConnectionWithRedirects(urlStr, CLIENT_USER_AGENT, "image/*,*/*;q=0.8");
            String contentType = conn.getContentType();
            if (contentType != null && !contentType.trim().isEmpty()
                    && !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
                return false;
            }

            long total = 0;
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream out = new FileOutputStream(tmpFile)) {
                byte[] buf = new byte[16 * 1024];
                int len;
                while ((len = in.read(buf)) != -1) {
                    total += len;
                    if (total > MAX_IMAGE_BYTES) {
                        return false;
                    }
                    out.write(buf, 0, len);
                }
            }

            if (total <= MIN_IMAGE_BYTES) return false;

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(tmpFile.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;
            if (bounds.outWidth < bounds.outHeight) return false;
            if (!WallpaperSize.accepted(bounds.outWidth, bounds.outHeight)) return false;

            if (outFile.exists() && !outFile.delete()) return false;
            return tmpFile.renameTo(outFile);
        } catch (Exception e) {
            Log.w(TAG, "Image download failed for " + urlStr + ": " + e.getMessage());
            return false;
        } finally {
            if (conn != null) conn.disconnect();
            if (tmpFile.exists()) tmpFile.delete();
        }
    }
}

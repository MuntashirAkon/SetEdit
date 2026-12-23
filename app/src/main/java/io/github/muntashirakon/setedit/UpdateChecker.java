package io.github.muntashirakon.setedit;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public final class UpdateChecker {
    private static final String RELEASE_API =
            "https://api.github.com/repos/Albaniel7th/SetEdit-Next/releases/latest";
    private static final String RELEASE_PATH_PREFIX = "/Albaniel7th/SetEdit-Next/releases/";
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 5000;

    @Nullable
    public static Release checkForUpdate() throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASE_API).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "SetEdit-Next");
        try {
            int responseCode = connection.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_NOT_FOUND) return null;
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub returned HTTP " + responseCode);
            }
            JSONObject release;
            try (InputStream input = connection.getInputStream()) {
                release = new JSONObject(readResponse(input));
            }
            String tag = release.optString("tag_name", "");
            String url = release.optString("html_url", "");
            if (tag.isEmpty() || url.isEmpty()) throw new IOException("Release metadata is incomplete.");
            if (compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) return null;
            validateReleaseUrl(url);
            return new Release(tag, url);
        } finally {
            connection.disconnect();
        }
    }

    private static String readResponse(@NonNull InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = input.read(buffer)) != -1) {
            output.write(buffer, 0, count);
            if (output.size() > 1024 * 1024) throw new IOException("Release response is too large.");
        }
        return new String(output.toByteArray(), "UTF-8");
    }

    private static int compareVersions(@NonNull String candidate, @NonNull String current) throws IOException {
        String[] candidateParts = numericParts(candidate);
        String[] currentParts = numericParts(current);
        if (candidateParts.length == 0 || currentParts.length == 0) {
            throw new IOException("Could not compare release versions.");
        }
        int partCount = Math.max(candidateParts.length, currentParts.length);
        try {
            for (int i = 0; i < partCount; i++) {
                long candidatePart = i < candidateParts.length ? Long.parseLong(candidateParts[i]) : 0;
                long currentPart = i < currentParts.length ? Long.parseLong(currentParts[i]) : 0;
                if (candidatePart != currentPart) return Long.compare(candidatePart, currentPart);
            }
        } catch (NumberFormatException e) {
            throw new IOException("Release version is invalid.", e);
        }
        return 0;
    }

    @NonNull
    private static String[] numericParts(@NonNull String version) {
        String normalized = version.replaceFirst("^[vV]", "");
        return normalized.split("[^0-9]+");
    }

    private static void validateReleaseUrl(@NonNull String url) throws IOException {
        Uri uri = Uri.parse(url);
        String path = uri.getPath();
        if (!"https".equals(uri.getScheme()) || !"github.com".equals(uri.getHost())
                || path == null || !path.startsWith(RELEASE_PATH_PREFIX)) {
            throw new IOException("Release URL is not a trusted GitHub release.");
        }
    }

    public static final class Release {
        @NonNull
        public final String tag;
        @NonNull
        public final String url;

        private Release(@NonNull String tag, @NonNull String url) {
            this.tag = tag;
            this.url = url;
        }
    }

    private UpdateChecker() {
    }
}

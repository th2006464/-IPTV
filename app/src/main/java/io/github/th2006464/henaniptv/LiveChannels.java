package io.github.th2006464.henaniptv;

import java.io.IOException;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Properties;

final class LiveChannels {
    static final String ASSET = "live-sources.properties";

    static final class Channel {
        final String name;
        final URI url;
        final URI backup;

        Channel(String name, URI url, URI backup) {
            this.name = name;
            this.url = url;
            this.backup = backup;
        }

        URI resolve() throws IOException {
            try {
                return resolve(url);
            } catch (IOException error) {
                if (backup == null) throw error;
                return resolve(backup);
            }
        }

        private static URI resolve(URI current) throws IOException {
            for (int redirects = 0; redirects < 4; redirects++) {
                if (isPlaylist(current)) return current;
                HttpURLConnection connection = (HttpURLConnection) current.toURL().openConnection(Proxy.NO_PROXY);
                try {
                    connection.setInstanceFollowRedirects(false);
                    connection.setConnectTimeout(3500);
                    connection.setReadTimeout(3500);
                    int status = connection.getResponseCode();
                    String location = connection.getHeaderField("Location");
                    if (status < 300 || status >= 400 || location == null) {
                        throw new IOException("Channel did not redirect to HLS");
                    }
                    current = current.resolve(location);
                    if (!isHttpSource(current)) throw new IOException("Invalid live-source redirect");
                } catch (IllegalArgumentException error) {
                    throw new IOException("Malformed live-source redirect", error);
                } finally {
                    connection.disconnect();
                }
            }
            throw new IOException("Too many live-source redirects");
        }
    }

    final Channel city;
    final Channel civil;

    private LiveChannels(Channel city, Channel civil) {
        this.city = city;
        this.civil = civil;
    }

    static LiveChannels read(Reader reader) throws IOException {
        Properties values = new Properties();
        try {
            values.load(reader);
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid channel source configuration", error);
        }
        Channel city = readChannel(values, "city", "河南都市");
        Channel civil = readChannel(values, "civil", "河南民生");
        if (city.url.equals(civil.url)) throw new IOException("Each channel needs its own HLS URL");
        return new LiveChannels(city, civil);
    }

    private static Channel readChannel(Properties values, String key, String name) throws IOException {
        URI primary = readSource(values, key);
        String backupKey = key + ".backup";
        URI backup = values.containsKey(backupKey) ? readSource(values, backupKey) : null;
        return new Channel(name, primary, backup);
    }

    private static URI readSource(Properties values, String key) throws IOException {
        String value = values.getProperty(key, "").trim();
        try {
            URI uri = new URI(value);
            if (isHttpSource(uri) && (isPlaylist(uri) || uri.getPath().toLowerCase(Locale.ROOT).endsWith(".php"))) {
                return uri;
            }
        } catch (URISyntaxException ignored) {
            // Report the setting name without exposing the supplied value.
        }
        throw new IOException("Invalid live-source URL for " + key);
    }

    private static boolean isHttpSource(URI uri) {
        return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                && uri.getHost() != null && uri.getUserInfo() == null && uri.getRawFragment() == null;
    }

    private static boolean isPlaylist(URI uri) {
        return uri.getPath().toLowerCase(Locale.ROOT).endsWith(".m3u8");
    }
}

package io.github.th2006464.henaniptv;

import java.io.IOException;
import java.io.StringReader;
import java.net.InetSocketAddress;
import java.net.URI;
import com.sun.net.httpserver.HttpServer;

public final class LiveChannelsTest {
    public static void main(String[] args) throws Exception {
        String city = "city=https://media.example/city.m3u8?profile=sd";
        String civil = "civil=https://media.example/civil.m3u8";
        LiveChannels channels = LiveChannels.read(new StringReader(city + "\n" + civil));
        assert channels.city.name.equals("河南都市");
        assert channels.city.url.toString().equals("https://media.example/city.m3u8?profile=sd");
        assert channels.civil.name.equals("河南民生");
        assert channels.civil.url.toString().equals("https://media.example/civil.m3u8");
        rejects(city);
        rejects(city + "\ncivil=rtsp://media.example/civil.m3u8");
        rejects(city + "\ncivil=https://user@media.example/civil.m3u8");
        rejects(city + "\ncivil=https://media.example/civil.m3u8#clip");
        rejects(city + "\ncivil=https://media.example/watch.html");
        rejects(city + "\ncivil=https://media.example/city.m3u8?profile=sd");
        testsRedirects(city);
    }

    private static void testsRedirects(String city) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/channel.php", exchange -> {
            exchange.getResponseHeaders().set("Location", "/civil.m3u8?profile=sd");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/loop.php", exchange -> {
            exchange.getResponseHeaders().set("Location", "/loop.php");
            exchange.sendResponseHeaders(301, -1);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            LiveChannels channels = LiveChannels.read(new StringReader(city + "\ncivil=" + base + "/channel.php"));
            assert channels.civil.resolve().equals(URI.create(base + "/civil.m3u8?profile=sd"));
            LiveChannels backup = LiveChannels.read(new StringReader(city + "\ncivil=" + base + "/unavailable.php"
                    + "\ncivil.backup=" + base + "/channel.php"));
            assert backup.civil.resolve().equals(URI.create(base + "/civil.m3u8?profile=sd"));
            LiveChannels loop = LiveChannels.read(new StringReader(city + "\ncivil=" + base + "/loop.php"));
            try {
                loop.civil.resolve();
                throw new AssertionError("Redirect loop accepted");
            } catch (IOException expected) {
                // A source that redirects indefinitely fails without blocking the UI.
            }
        } finally {
            server.stop(0);
        }
    }

    private static void rejects(String input) throws Exception {
        try {
            LiveChannels.read(new StringReader(input));
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("Invalid source configuration accepted");
    }
}

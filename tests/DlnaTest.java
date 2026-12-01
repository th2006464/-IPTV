package io.github.th2006464.henaniptv;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class DlnaTest {
    public static void main(String[] args) throws Exception {
        InetAddress loopback = InetAddress.getByName("127.0.0.1");
        HttpServer server = HttpServer.create(new InetSocketAddress(loopback, 0), 0);
        List<String> actions = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        server.createContext("/description", exchange -> {
            String description = "<root><device><deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>"
                    + "<friendlyName>客厅电视</friendlyName><serviceList><service>"
                    + "<serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>"
                    + "<controlURL>/transport</controlURL></service></serviceList></device></root>";
            byte[] body = description.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/transport", exchange -> {
            actions.add(exchange.getRequestHeaders().getFirst("SOAPAction"));
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            URI location = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/description");
            Dlna.Device device = Dlna.describe(location, loopback);
            assert device != null && device.name.equals("客厅电视");
            device.play("https://example.org/live.m3u8?one=1&two=2", "直播");
            device.play("https://example.org/replay.mp4", "回放");
            device.stop();
            assert actions.size() == 5;
            assert actions.get(0).endsWith("#SetAVTransportURI\"") && actions.get(1).endsWith("#Play\"");
            assert actions.get(2).endsWith("#SetAVTransportURI\"") && actions.get(3).endsWith("#Play\"");
            assert actions.get(4).endsWith("#Stop\"");
            assert bodies.get(0).contains("live.m3u8?one=1&amp;two=2");
            assert bodies.get(0).contains("application/vnd.apple.mpegurl");
            assert bodies.get(2).contains("replay.mp4") && bodies.get(2).contains("video/mp4");
            assert Dlna.describe(location, InetAddress.getByName("127.0.0.2")) == null;
        } finally {
            server.stop(0);
        }
    }
}

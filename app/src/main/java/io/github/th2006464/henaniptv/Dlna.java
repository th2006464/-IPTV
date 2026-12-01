package io.github.th2006464.henaniptv;

import java.io.StringReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

final class Dlna {
    private static final String TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:";
    private static final String RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:";

    static final class Device {
        final String name;
        final URI control;
        final String service;

        Device(String name, URI control, String service) {
            this.name = name;
            this.control = control;
            this.service = service;
        }

        void play(String url, String title) throws IOException {
            String path = URI.create(url).getPath().toLowerCase(Locale.ROOT);
            String type = path.endsWith(".m3u8") ? "application/vnd.apple.mpegurl"
                    : path.endsWith(".mp4") ? "video/mp4" : "video/x-flv";
            String metadata = "<DIDL-Lite xmlns='urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/'"
                    + " xmlns:dc='http://purl.org/dc/elements/1.1/'"
                    + " xmlns:upnp='urn:schemas-upnp-org:metadata-1-0/upnp/'>"
                    + "<item id='0' parentID='-1' restricted='1'><dc:title>" + xml(title)
                    + "</dc:title><upnp:class>object.item.videoItem</upnp:class>"
                    + "<res protocolInfo='http-get:*:" + type + ":*'>" + xml(url)
                    + "</res></item></DIDL-Lite>";
            action("SetAVTransportURI", "<CurrentURI>" + xml(url)
                    + "</CurrentURI><CurrentURIMetaData>" + xml(metadata) + "</CurrentURIMetaData>");
            action("Play", "<Speed>1</Speed>");
        }

        void stop() throws IOException {
            action("Stop", "");
        }

        private void action(String action, String arguments) throws IOException {
            byte[] body = ("<?xml version='1.0' encoding='UTF-8'?>"
                    + "<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'"
                    + " s:encodingStyle='http://schemas.xmlsoap.org/soap/encoding/'>"
                    + "<s:Body><u:" + action + " xmlns:u='" + service + "'><InstanceID>0</InstanceID>"
                    + arguments + "</u:" + action + "></s:Body></s:Envelope>").getBytes(StandardCharsets.UTF_8);
            HttpURLConnection connection = connect(control);
            try {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                connection.setRequestProperty("Content-Type", "text/xml; charset=utf-8");
                connection.setRequestProperty("SOAPACTION", "\"" + service + "#" + action + "\"");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body);
                }
                if (connection.getResponseCode() != 200) throw new IOException("AVTransport " + action);
            } finally {
                connection.disconnect();
            }
        }
    }

    static List<Device> discover() throws IOException {
        Map<URI, InetAddress> locations = new LinkedHashMap<>();
        try (DatagramSocket socket = new DatagramSocket()) {
            byte[] query = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n"
                    + "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + RENDERER + "1\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII);
            DatagramPacket request = new DatagramPacket(query, query.length, InetAddress.getByName("239.255.255.250"), 1900);
            socket.send(request);
            socket.send(request);
            long deadline = System.nanoTime() + 2_500_000_000L;
            byte[] buffer = new byte[8192];
            while (System.nanoTime() < deadline && locations.size() < 8) {
                socket.setSoTimeout((int) Math.max(1, (deadline - System.nanoTime()) / 1_000_000));
                DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(response);
                } catch (SocketTimeoutException finished) {
                    break;
                }
                if (!response.getAddress().isSiteLocalAddress() && !response.getAddress().isLinkLocalAddress()) continue;
                String headers = new String(buffer, 0, response.getLength(), StandardCharsets.US_ASCII);
                for (String line : headers.split("\\r?\\n")) {
                    if (!line.regionMatches(true, 0, "location:", 0, 9)) continue;
                    try {
                        URI location = URI.create(line.substring(9).trim());
                        if (sameHost(location, response.getAddress())) locations.put(location, response.getAddress());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        }
        List<Device> devices = new ArrayList<>();
        for (Map.Entry<URI, InetAddress> location : locations.entrySet()) {
            try {
                Device device = describe(location.getKey(), location.getValue());
                if (device != null) devices.add(device);
            } catch (Exception ignored) {
                // A stale or incompatible receiver should not hide other TVs.
            }
        }
        return devices;
    }

    static Device describe(URI location, InetAddress sender) throws Exception {
        if (!sameHost(location, sender)) return null;
        HttpURLConnection connection = connect(location);
        byte[] bytes;
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int count; (count = in.read(buffer)) != -1; ) {
                if (out.size() + count > 131072) throw new IOException("UPnP description too large");
                out.write(buffer, 0, count);
            }
            bytes = out.toByteArray();
        } finally {
            connection.disconnect();
        }

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        String description = new String(bytes, StandardCharsets.UTF_8);
        if (description.contains("<!DOCTYPE") || description.indexOf(0) >= 0) return null;
        factory.setExpandEntityReferences(false);
        Element root = factory.newDocumentBuilder().parse(new InputSource(new StringReader(description))).getDocumentElement();
        String urlBase = value(root, "URLBase");
        URI base = urlBase.isEmpty() ? location : location.resolve(urlBase);
        NodeList devices = root.getElementsByTagName("device");
        for (int deviceIndex = 0; deviceIndex < devices.getLength(); deviceIndex++) {
            Element device = (Element) devices.item(deviceIndex);
            if (!value(device, "deviceType").startsWith(RENDERER)) continue;
            NodeList services = device.getElementsByTagName("service");
            for (int serviceIndex = 0; serviceIndex < services.getLength(); serviceIndex++) {
                Element service = (Element) services.item(serviceIndex);
                String type = value(service, "serviceType");
                String path = value(service, "controlURL");
                if (!type.matches(TRANSPORT + "[0-9]+") || path.isEmpty()) continue;
                URI control = base.resolve(path);
                if (sameHost(control, sender)) return new Device(value(device, "friendlyName"), control, type);
            }
        }
        return null;
    }

    private static boolean sameHost(URI url, InetAddress sender) {
        return ("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))
                && url.getUserInfo() == null && sender.getHostAddress().equals(url.getHost());
    }

    private static HttpURLConnection connect(URI url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.toURL().openConnection(java.net.Proxy.NO_PROXY);
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(2500);
        connection.setReadTimeout(2500);
        return connection;
    }

    private static String value(Element element, String tag) {
        NodeList nodes = element.getElementsByTagName(tag);
        return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent().trim();
    }

    private static String xml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}

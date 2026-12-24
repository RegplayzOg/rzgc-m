package com.limelight.nvstream.http;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;

public final class AddressRoutes {
    public enum Kind {
        HOME, TAILSCALE, INTERNET
    }

    public enum Choice {
        AUTO(null), HOME(Kind.HOME), TAILSCALE(Kind.TAILSCALE), INTERNET(Kind.INTERNET);

        public final Kind kind;

        Choice(Kind kind) {
            this.kind = kind;
        }
    }

    public enum Family {
        IPV4, NAME, IPV6
    }

    private AddressRoutes() {}

    public static boolean allows(Choice choice, String host) {
        return choice.kind == null || classify(host) == choice.kind;
    }

    public static Family family(String host) {
        if (host.indexOf(':') >= 0) {
            return Family.IPV6;
        }
        return parseIpv4(host) != null ? Family.IPV4 : Family.NAME;
    }

    public static Kind classify(String host) {
        if (host == null) {
            return null;
        }

        String value = host.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length() - 1);
        }

        if (value.indexOf(':') >= 0) {
            return classifyIpv6(value);
        }

        int[] ipv4 = parseIpv4(value);
        if (ipv4 != null) {
            return classifyIpv4(ipv4);
        }

        while (value.endsWith(".")) {
            value = value.substring(0, value.length() - 1);
        }

        if (value.isEmpty() || value.equals("localhost") || value.endsWith(".localhost")) {
            return null;
        }
        else if (value.endsWith(".ts.net")) {
            return Kind.TAILSCALE;
        }
        else if (value.endsWith(".local") || value.indexOf('.') < 0) {
            return Kind.HOME;
        }
        else {
            return Kind.INTERNET;
        }
    }

    private static int[] parseIpv4(String value) {
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }

        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            if (!parts[i].matches("[0-9]{1,3}")) {
                return null;
            }
            octets[i] = Integer.parseInt(parts[i]);
            if (octets[i] > 255) {
                return null;
            }
        }
        return octets;
    }

    private static Kind classifyIpv4(int[] o) {
        if (o[0] == 127 || o[0] == 0) {
            return null;
        }
        else if (o[0] == 100 && o[1] >= 64 && o[1] <= 127) {
            return Kind.TAILSCALE;
        }
        else if (o[0] == 10 ||
                (o[0] == 172 && o[1] >= 16 && o[1] <= 31) ||
                (o[0] == 192 && o[1] == 168) ||
                (o[0] == 169 && o[1] == 254)) {
            return Kind.HOME;
        }
        else {
            return Kind.INTERNET;
        }
    }

    private static Kind classifyIpv6(String value) {
        int zone = value.indexOf('%');
        if (zone >= 0) {
            value = value.substring(0, zone);
        }

        byte[] bytes;
        try {
            bytes = InetAddress.getByName(value).getAddress();
        } catch (UnknownHostException e) {
            return Kind.INTERNET;
        }

        if (bytes.length == 4) {
            return classifyIpv4(new int[] {bytes[0] & 0xFF, bytes[1] & 0xFF, bytes[2] & 0xFF, bytes[3] & 0xFF});
        }

        boolean leadingZeros = true;
        for (int i = 0; i < 15; i++) {
            leadingZeros &= bytes[i] == 0;
        }

        int first = bytes[0] & 0xFF;
        int second = bytes[1] & 0xFF;
        if (leadingZeros && (bytes[15] == 0 || bytes[15] == 1)) {
            return null;
        }
        else if (first == 0xFD && second == 0x7A && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0x5C &&
                (bytes[4] & 0xFF) == 0xA1 && (bytes[5] & 0xFF) == 0xE0) {
            return Kind.TAILSCALE;
        }
        else if ((first & 0xFE) == 0xFC || (first == 0xFE && (second & 0xC0) == 0x80)) {
            return Kind.HOME;
        }
        else {
            return Kind.INTERNET;
        }
    }
}

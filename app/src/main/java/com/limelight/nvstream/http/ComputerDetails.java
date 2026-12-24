package com.limelight.nvstream.http;

import java.security.cert.X509Certificate;
import java.util.Objects;


public class ComputerDetails {
    public enum State {
        ONLINE, OFFLINE, UNKNOWN
    }

    public static class AddressTuple {
        public String address;
        public int port;

        public AddressTuple(String address, int port) {
            if (address == null) {
                throw new IllegalArgumentException("Address cannot be null");
            }
            if (port <= 0) {
                throw new IllegalArgumentException("Invalid port");
            }

            // If this was an escaped IPv6 address, remove the brackets
            if (address.startsWith("[") && address.endsWith("]")) {
                address = address.substring(1, address.length() - 1);
            }

            this.address = address;
            this.port = port;
        }

        @Override
        public int hashCode() {
            return Objects.hash(address, port);
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof AddressTuple)) {
                return false;
            }

            AddressTuple that = (AddressTuple) obj;
            return address.equals(that.address) && port == that.port;
        }

        public String toString() {
            if (address.contains(":")) {
                // IPv6
                return "[" + address + "]:" + port;
            }
            else {
                // IPv4 and hostnames
                return address + ":" + port;
            }
        }
    }

    // Persistent attributes
    public String uuid;
    public String name;
    public AddressTuple localAddress;
    public AddressTuple remoteAddress;
    public AddressTuple manualAddress;
    public AddressTuple ipv6Address;
    public String macAddress;
    public X509Certificate serverCert;
    public final AddressBook addresses = new AddressBook();
    public volatile AddressRoutes.Choice routeChoice = AddressRoutes.Choice.AUTO;

    // Transient attributes
    public State state;
    public AddressTuple activeAddress;
    public int httpsPort;
    public int externalPort;
    public PairingManager.PairState pairState;
    public int runningGameId;
    public String rawAppList;
    public boolean nvidiaServer;
    private volatile int routeGeneration;

    public ComputerDetails() {
        // Use defaults
        state = State.UNKNOWN;
    }

    public ComputerDetails(ComputerDetails details) {
        // Copy details from the other computer
        routeChoice = details.routeChoice;
        update(details);
    }

    public int guessExternalPort() {
        if (externalPort != 0) {
            return externalPort;
        }
        else if (remoteAddress != null) {
            return remoteAddress.port;
        }
        else if (activeAddress != null) {
            return activeAddress.port;
        }
        else if (ipv6Address != null) {
            return ipv6Address.port;
        }
        else if (localAddress != null) {
            return localAddress.port;
        }
        else {
            return NvHTTP.DEFAULT_HTTP_PORT;
        }
    }

    public void collectAddresses() {
        if (addresses.isEmpty()) {
            addresses.add(localAddress, false, true);
            addresses.add(remoteAddress, false, true);
            addresses.add(ipv6Address, false, true);
            addresses.add(manualAddress, true, false);
        }
    }

    private AddressTuple reportedLocalAddress(ComputerDetails details) {
        if (details.localAddress != null && details.getActiveRoute() == AddressRoutes.Kind.INTERNET &&
                !details.localAddress.address.equals(details.activeAddress.address)) {
            AddressTuple typed = addresses.findUserAddedHost(details.localAddress.address);
            if (typed != null) {
                return typed;
            }
        }
        return details.localAddress;
    }

    private boolean isOnBetterRouteThan(ComputerDetails details) {
        AddressRoutes.Kind current = getActiveRoute();
        AddressRoutes.Kind offered = details.getActiveRoute();
        return state == State.ONLINE && current != null && offered != null && current.compareTo(offered) < 0;
    }

    public synchronized void updateKeepingBetterRoute(ComputerDetails details) {
        update(details, !isOnBetterRouteThan(details));
    }

    public synchronized void update(ComputerDetails details) {
        update(details, true);
    }

    private void update(ComputerDetails details, boolean takeRoute) {
        boolean usableRoute = takeRoute && (details.activeAddress == null ||
                AddressRoutes.allows(routeChoice, details.activeAddress.address));

        collectAddresses();
        details.collectAddresses();

        AddressTuple reportedAddress = reportedLocalAddress(details);
        AddressBook report = new AddressBook();
        for (AddressBook.Entry entry : details.addresses.entries()) {
            boolean guessed = !entry.userAdded && entry.address.equals(details.localAddress);
            report.add(guessed ? reportedAddress : entry.address, entry.userAdded, entry.learned);
        }
        addresses.merge(report.entries());

        this.name = details.name;
        this.uuid = details.uuid;
        if (details.localAddress != null &&
                AddressRoutes.classify(details.localAddress.address) == AddressRoutes.Kind.HOME) {
            this.localAddress = reportedAddress;
        }
        if (isStorable(details.remoteAddress)) {
            this.remoteAddress = details.remoteAddress;
        }
        else if (this.remoteAddress != null && details.externalPort != 0 &&
                this.remoteAddress.port != details.externalPort) {
            // If we have a remote address already (perhaps via STUN) but our updated details
            // don't have a new one (because GFE doesn't send one), propagate the external
            // port to the current remote address. We may have tried to guess it previously.
            this.remoteAddress = new AddressTuple(this.remoteAddress.address, details.externalPort);
            addresses.learn(this.remoteAddress);
        }
        if (isStorable(details.manualAddress)) {
            this.manualAddress = details.manualAddress;
        }
        if (isStorable(details.ipv6Address)) {
            this.ipv6Address = details.ipv6Address;
        }
        if (details.macAddress != null && !details.macAddress.equals("00:00:00:00:00:00")) {
            this.macAddress = details.macAddress;
        }
        if (details.serverCert != null) {
            this.serverCert = details.serverCert;
        }
        this.externalPort = details.externalPort;
        if (usableRoute) {
            this.state = details.state;
            if (details.activeAddress != null) {
                this.activeAddress = details.activeAddress;
            }
            this.httpsPort = details.httpsPort;
            this.pairState = details.pairState;
            this.runningGameId = details.runningGameId;
            this.nvidiaServer = details.nvidiaServer;
            this.rawAppList = details.rawAppList;
        }
    }

    private static boolean isStorable(AddressTuple address) {
        return address != null && AddressRoutes.classify(address.address) != null;
    }

    public int getRouteGeneration() {
        return routeGeneration;
    }

    public AddressRoutes.Kind getActiveRoute() {
        AddressTuple address = activeAddress;
        return address == null ? null : AddressRoutes.classify(address.address);
    }

    public synchronized boolean setRouteChoice(AddressRoutes.Choice choice) {
        if (choice == routeChoice) {
            return false;
        }

        routeChoice = choice;
        dropActiveAddress();
        return true;
    }

    public synchronized boolean addUserAddress(AddressTuple address) {
        if (!isStorable(address)) {
            return false;
        }

        collectAddresses();
        addresses.add(address, true, false);
        manualAddress = address;
        return true;
    }

    public synchronized boolean removeAddress(AddressTuple address) {
        collectAddresses();
        if (!addresses.remove(address)) {
            return false;
        }

        if (address.equals(localAddress)) {
            localAddress = null;
        }
        if (address.equals(remoteAddress)) {
            remoteAddress = null;
        }
        if (address.equals(manualAddress)) {
            manualAddress = null;
        }
        if (address.equals(ipv6Address)) {
            ipv6Address = null;
        }

        if (address.equals(activeAddress)) {
            dropActiveAddress();
        }
        else {
            routeGeneration++;
        }
        return true;
    }

    private void dropActiveAddress() {
        routeGeneration++;
        activeAddress = null;
        httpsPort = 0;
        state = State.UNKNOWN;
    }

    @Override
    public String toString() {
        StringBuilder str = new StringBuilder();
        str.append("Name: ").append(name).append("\n");
        str.append("State: ").append(state).append("\n");
        str.append("Active Address: ").append(activeAddress).append("\n");
        str.append("Route: ").append(routeChoice).append("\n");
        str.append("UUID: ").append(uuid).append("\n");
        str.append("Local Address: ").append(localAddress).append("\n");
        str.append("Remote Address: ").append(remoteAddress).append("\n");
        str.append("IPv6 Address: ").append(ipv6Address).append("\n");
        str.append("Manual Address: ").append(manualAddress).append("\n");
        str.append("MAC Address: ").append(macAddress).append("\n");
        str.append("Pair State: ").append(pairState).append("\n");
        str.append("Running Game ID: ").append(runningGameId).append("\n");
        str.append("HTTPS Port: ").append(httpsPort).append("\n");
        return str.toString();
    }
}

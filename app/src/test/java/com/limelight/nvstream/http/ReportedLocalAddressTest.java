package com.limelight.nvstream.http;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ReportedLocalAddressTest {
    private static final String LAN = "192.168.1.5";
    private static final String WAN = "8.8.4.4";

    private static ComputerDetails saved(int port, boolean userAdded) {
        ComputerDetails details = new ComputerDetails();
        details.uuid = "pc";
        details.name = "pc";
        details.addresses.add(new ComputerDetails.AddressTuple(LAN, port), userAdded, !userAdded);
        details.addresses.add(new ComputerDetails.AddressTuple(WAN, 50989), true, false);
        return details;
    }

    private static ComputerDetails internetReport(int port) {
        ComputerDetails details = new ComputerDetails();
        details.uuid = "pc";
        details.name = "pc";
        details.state = ComputerDetails.State.ONLINE;
        details.localAddress = new ComputerDetails.AddressTuple(LAN, port);
        details.activeAddress = new ComputerDetails.AddressTuple(WAN, 50989);
        return details;
    }

    private static String homes(ComputerDetails details) {
        StringBuilder result = new StringBuilder();
        for (AddressBook.Entry entry : details.addresses.entries()) {
            if (entry.kind == AddressRoutes.Kind.HOME) {
                result.append(entry.address.address).append(':').append(entry.address.port).append(' ');
            }
        }
        return result.toString().trim();
    }

    @Test
    public void staleLearnedPortIsReplaced() {
        ComputerDetails details = saved(50989, false);
        details.update(internetReport(47989));
        assertEquals(LAN + ":47989", homes(details));
        assertEquals(47989, details.localAddress.port);
    }

    @Test
    public void typedPortIsKept() {
        ComputerDetails details = saved(48100, true);
        details.update(internetReport(47989));
        assertEquals(LAN + ":48100", homes(details));
    }

    @Test
    public void matchingPortStays() {
        ComputerDetails details = saved(47989, false);
        details.update(internetReport(47989));
        assertEquals(LAN + ":47989", homes(details));
    }
}

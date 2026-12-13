package org.fream.features.multiplayer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of Ipv4Subnet
 */
class Ipv4SubnetTest {

    /**
     * Parses default lobby subnet
     */
    @Test
    void parsesDefaultLobbySubnet() {
        Ipv4Subnet s = Ipv4Subnet.parse("10.0.0.0/24");
        assertEquals("10.0.0.0", s.networkAddress());
        assertEquals("255.255.255.0", s.netmask());
        assertEquals("10.0.0.255", Ipv4Subnet.format(s.broadcast()));
        assertEquals("10.0.0.2", Ipv4Subnet.format(s.firstMemberAddress()));
        assertEquals("10.0.0.254", Ipv4Subnet.format(s.lastMemberAddress()));
        assertEquals(253, s.memberCapacity());
    }

    /**
     * Other prefixes
     */
    @Test
    void otherPrefixes() {
        Ipv4Subnet s = Ipv4Subnet.parse("172.20.0.0/16");
        assertEquals("255.255.0.0", s.netmask());
        assertEquals(65533, s.memberCapacity());
        assertTrue(s.contains(Ipv4Subnet.parseAddress("172.20.5.9")));
        assertFalse(s.contains(Ipv4Subnet.parseAddress("172.21.0.1")));
        assertEquals(5, Ipv4Subnet.parse("192.168.7.8/29").memberCapacity());
    }

    /**
     * Rejects invalid input
     */
    @Test
    void rejectsInvalidInput() {
        assertThrows(IllegalArgumentException.class, () -> Ipv4Subnet.parse("10.0.0.5/24"));
        assertThrows(IllegalArgumentException.class, () -> Ipv4Subnet.parse("10.0.0.0"));
        assertThrows(IllegalArgumentException.class, () -> Ipv4Subnet.parse("10.0.300.0/24"));
        assertThrows(IllegalArgumentException.class, () -> Ipv4Subnet.parse("10.0.0.0/33"));
    }

    /**
     * Parses list
     */
    @Test
    void parsesList() {
        assertEquals(2, Ipv4Subnet.parseList(" 100.64.0.0/10 , 192.168.50.0/24").size());
        assertTrue(Ipv4Subnet.parseList("").isEmpty());
    }
}

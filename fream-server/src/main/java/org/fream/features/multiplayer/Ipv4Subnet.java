package org.fream.features.multiplayer;

import java.util.ArrayList;
import java.util.List;

/**
 * An IPv4 subnet in CIDR notation, e.g. 10.0.0.0/24
 *
 * @param network: long network address, host bits cleared, as unsigned 32-bit value in a long
 * @param prefix: int prefix length, 0-32
 */
public record Ipv4Subnet(long network, int prefix) {

    /**
     * Parses a.b.c.d/n, host bits that are set are an error, ambiguous input like 10.0.0.5/24
     *
     * @throws IllegalArgumentException with a readable reason
     */
    public static Ipv4Subnet parse(String cidr) {
        if (cidr == null || cidr.isBlank()) {
            throw new IllegalArgumentException("Subnet is empty");
        }
        String[] parts = cidr.trim().split("/");
        if (parts.length != 2) {
            throw new IllegalArgumentException("'" + cidr.trim() + "' is not in CIDR notation (e.g. 10.0.0.0/24)");
        }
        long address = parseAddress(parts[0]);
        int prefix;
        try {
            prefix = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid prefix length in '" + cidr.trim() + "'");
        }
        if (prefix < 0 || prefix > 32) {
            throw new IllegalArgumentException("Prefix length must be between 0 and 32 in '" + cidr.trim() + "'");
        }
        long mask = maskOf(prefix);
        if ((address & ~mask & 0xFFFFFFFFL) != 0) {
            throw new IllegalArgumentException("'" + cidr.trim() + "' has host bits set; did you mean "
                    + format(address & mask) + "/" + prefix + "?");
        }
        return new Ipv4Subnet(address, prefix);
    }

    /**
     * Parses a comma-separated list of CIDR subnets, blank = empty list
     */
    public static List<Ipv4Subnet> parseList(String value) {
        List<Ipv4Subnet> out = new ArrayList<>();
        if (value == null || value.isBlank()) {
            return out;
        }
        for (String part : value.split(",")) {
            if (!part.isBlank()) {
                out.add(parse(part));
            }
        }
        return out;
    }

    /**
     * Dotted IPv4 address as number
     * @param ip: String a.b.c.d
     * @return long unsigned 32 bit value
     * @throws IllegalArgumentException no IPv4 address
     */
    public static long parseAddress(String ip) {
        String[] octets = ip.trim().split("\\.");
        if (octets.length != 4) {
            throw new IllegalArgumentException("'" + ip.trim() + "' is not an IPv4 address");
        }
        long value = 0;
        for (String octet : octets) {
            int n;
            try {
                n = Integer.parseInt(octet);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("'" + ip.trim() + "' is not an IPv4 address");
            }
            if (n < 0 || n > 255) {
                throw new IllegalArgumentException("'" + ip.trim() + "' is not an IPv4 address");
            }
            value = (value << 8) | n;
        }
        return value;
    }

    /**
     * Number as dotted IPv4 address
     * @param address: long unsigned 32 bit value
     * @return String a.b.c.d
     */
    public static String format(long address) {
        return ((address >> 24) & 0xFF) + "." + ((address >> 16) & 0xFF) + "." + ((address >> 8) & 0xFF) + "." + (address & 0xFF);
    }

    /**
     * Helper Method: Netmask of a prefix length
     * @param prefix: int 0 to 32
     * @return long mask as unsigned 32 bit value
     */
    private static long maskOf(int prefix) {
        return prefix == 0 ? 0 : (0xFFFFFFFFL << (32 - prefix)) & 0xFFFFFFFFL;
    }

    /**
     * Network address dotted
     * @return String a.b.c.d
     */
    public String networkAddress() {
        return format(network);
    }

    /**
     * Dotted netmask, e.g. 255.255.255.0
     */
    public String netmask() {
        return format(maskOf(prefix));
    }

    /**
     * Broadcast address of the subnet
     * @return long unsigned 32 bit value
     */
    public long broadcast() {
        return network | (~maskOf(prefix) & 0xFFFFFFFFL);
    }

    /**
     * Addresses handed to lobby members, all host addresses except the first one and the broadcast address
     * First one kept free like .1 before
     */
    public long firstMemberAddress() {
        return network + 2;
    }

    /**
     * Last address handed to members, before the broadcast
     * @return long unsigned 32 bit value
     */
    public long lastMemberAddress() {
        return broadcast() - 1;
    }

    /**
     * How many members a lobby in this subnet can have
     */
    public long memberCapacity() {
        return Math.max(0, lastMemberAddress() - firstMemberAddress() + 1);
    }

    /**
     * Address lies in the subnet
     * @param address: long unsigned 32 bit value
     * @return true if inside
     */
    public boolean contains(long address) {
        return (address & maskOf(prefix)) == network;
    }

    /**
     * CIDR notation
     * @return String network/prefix
     */
    @Override
    public String toString() {
        return networkAddress() + "/" + prefix;
    }
}

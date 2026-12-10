package app.liferecord.common.web;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;

/** IPv4/IPv6 CIDR 匹配。 */
final class Cidr {

    private final byte[] network;
    private final int prefix;

    private Cidr(byte[] network, int prefix) {
        this.network = network;
        this.prefix = prefix;
    }

    static Cidr parse(String text) {
        try {
            String[] parts = text.trim().split("/", 2);
            byte[] addr = InetAddress.getByName(parts[0]).getAddress();
            int prefix = parts.length == 2 ? Integer.parseInt(parts[1]) : addr.length * 8;
            if (prefix < 0 || prefix > addr.length * 8) {
                throw new IllegalArgumentException("invalid CIDR prefix");
            }
            return new Cidr(addr, prefix);
        } catch (UnknownHostException | NumberFormatException e) {
            throw new IllegalArgumentException("invalid CIDR", e);
        }
    }

    boolean contains(String ip) {
        byte[] other;
        try {
            other = InetAddress.getByName(ip).getAddress();
        } catch (UnknownHostException e) {
            return false;
        }
        if (other.length != network.length) {
            return false;
        }
        int fullBytes = prefix / 8;
        if (!Arrays.equals(Arrays.copyOf(network, fullBytes), Arrays.copyOf(other, fullBytes))) {
            return false;
        }
        int rest = prefix % 8;
        if (rest == 0) {
            return true;
        }
        int mask = (0xFF << (8 - rest)) & 0xFF;
        return (network[fullBytes] & mask) == (other[fullBytes] & mask);
    }
}

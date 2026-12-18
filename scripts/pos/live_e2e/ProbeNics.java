import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ProbeNics {
    public static void main(String[] args) throws Exception {
        String targetIp = args.length > 0 ? args[0] : "";
        List<NetworkInterface> all = Collections.list(NetworkInterface.getNetworkInterfaces());
        System.out.println("JAVA_NIC_TOTAL=" + all.size());
        Set<String> names = new HashSet<>();
        int dupNames = 0;
        int strictThrows = 0;
        int upNonLo = 0;
        String targetName = null;
        for (NetworkInterface ni : all) {
            String name = ni.getName();
            if (!names.add(name)) {
                dupNames++;
                System.out.println("JAVA_NIC_DUP_NAME: name=" + name + " idx=" + ni.getIndex() + " display=" + ni.getDisplayName());
            }
            try {
                boolean up = ni.isUp();
                boolean lo = ni.isLoopback();
                boolean p2p = ni.isPointToPoint();
                boolean virt = ni.isVirtual();
                boolean mcast = ni.supportsMulticast();
                List<InterfaceAddress> addrs = ni.getInterfaceAddresses();
                for (InterfaceAddress ia : addrs) {
                    if (ia.getAddress() == null) {
                        throw new NullPointerException("InterfaceAddress.getAddress() == null on " + name);
                    }
                    if (!targetIp.isEmpty() && targetIp.equals(ia.getAddress().getHostAddress())) {
                        targetName = name;
                    }
                }
                if (up && !lo) {
                    upNonLo++;
                    System.out.println(
                        "JAVA_NIC_UP: name=" + name
                            + " idx=" + ni.getIndex()
                            + " display=" + ni.getDisplayName()
                            + " virtual=" + virt
                            + " p2p=" + p2p
                            + " mcast=" + mcast
                            + " addrs=" + addrs
                    );
                }
            } catch (Throwable t) {
                strictThrows++;
                System.out.println("JAVA_NIC_STRICT_THROW: name=" + name + " display=" + ni.getDisplayName() + " err=" + t);
            }
        }
        System.out.println(
            "JAVA_NIC_SUMMARY: total=" + all.size()
                + " upNonLo=" + upNonLo
                + " dupNames=" + dupNames
                + " strictThrows=" + strictThrows
                + " targetIp=" + targetIp
                + " targetName=" + targetName
        );
    }
}

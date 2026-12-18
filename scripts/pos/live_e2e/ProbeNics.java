import java.net.NetworkInterface;
import java.util.Collections;

public class ProbeNics {
    public static void main(String[] args) throws Exception {
        int upNonLo = 0;
        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (ni.isUp() && !ni.isLoopback()) {
                upNonLo++;
                System.out.println(
                    "JAVA_NIC_UP: name=" + ni.getName()
                        + " display=" + ni.getDisplayName()
                        + " virtual=" + ni.isVirtual()
                        + " p2p=" + ni.isPointToPoint()
                        + " addrs=" + ni.getInterfaceAddresses()
                );
            }
        }
        System.out.println("JAVA_NIC_UP_NON_LOOPBACK_COUNT=" + upNonLo);
    }
}

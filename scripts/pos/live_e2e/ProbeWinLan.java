import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.util.Collections;
import java.util.List;

public class ProbeWinLan {
    public static void main(String[] args) throws Exception {
        String targetIp = args.length > 0 ? args[0] : "192.168.137.31";
        System.out.println("=== ProbeWinLan java=" + Runtime.version() + " os=" + System.getProperty("os.name") + " ===");
        List<NetworkInterface> all = Collections.list(NetworkInterface.getNetworkInterfaces());
        String targetName = null;
        for (NetworkInterface ni : all) {
            boolean up = ni.isUp();
            boolean lo = ni.isLoopback();
            for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                if (ia.getAddress() != null && targetIp.equals(ia.getAddress().getHostAddress())) {
                    targetName = ni.getName();
                }
            }
            System.out.println(
                "NIC: name=" + ni.getName() + " idx=" + ni.getIndex()
                    + " up=" + up + " lo=" + lo + " p2p=" + ni.isPointToPoint()
                    + " virt=" + ni.isVirtual() + " mcast=" + ni.supportsMulticast()
                    + " addrs=" + ni.getInterfaceAddresses()
                    + " display=" + ni.getDisplayName()
            );
        }
        System.out.println("TARGET_NAME=" + targetName);

        // 1. Test raw ServerSocket bind to targetIp
        try (ServerSocket ss = new ServerSocket()) {
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(targetIp, 0));
            System.out.println("RAW_SERVER_SOCKET_BIND=OK port=" + ss.getLocalPort());
        } catch (Throwable t) {
            System.out.println("RAW_SERVER_SOCKET_BIND=FAIL " + t);
            t.printStackTrace(System.out);
        }

        // 2. Test P2pKit OrganizationLan + organizationJvmSelection + readJvmLanSocketSnapshot
        Class<?> orgLanCls = Class.forName("dev.p2pkit.transport.lan.OrganizationLan");
        Object policy = orgLanCls.getConstructor(List.class, String.class, String.class, int.class)
            .newInstance(List.of("192.168.137.0/24"), targetName, targetIp, 0);
        System.out.println("POLICY=" + policy);

        Class<?> jvmOrgKt = Class.forName("dev.p2pkit.transport.lan.JvmOrganizationLanKt");
        Method readStrict = jvmOrgKt.getDeclaredMethod("readStrictJvmLanInterfaces");
        readStrict.setAccessible(true);
        Object strictSnaps = readStrict.invoke(null);
        System.out.println("STRICT_SNAPS=" + (strictSnaps == null ? "NULL" : "count=" + ((List<?>) strictSnaps).size()));

        Method selMethod = jvmOrgKt.getDeclaredMethod("organizationJvmSelection", orgLanCls, List.class);
        selMethod.setAccessible(true);
        Object sel = selMethod.invoke(null, policy, strictSnaps);
        System.out.println("ORG_LAN_SELECTION=" + sel);

        Method readSock = jvmOrgKt.getDeclaredMethod("readJvmLanSocketSnapshot");
        readSock.setAccessible(true);
        Object sockSnap = readSock.invoke(null);
        System.out.println("SOCK_SNAPSHOT=" + (sockSnap == null ? "NULL" : "OK"));

        // 3. Test JvmLanDataTransport.start() for BOTH Host and DialOnly via Kotlin runBlocking
        try {
            Class<?> diagCls = Class.forName("dev.p2pkit.transport.lan.JvmLanDiag");
            Object diagInst = diagCls.getField("INSTANCE").get(null);
            diagCls.getMethod("setEnabled", boolean.class).invoke(diagInst, true);

            Class<?> winIdCls = Class.forName("com.ukkera.pos.security.WindowsDpapiSecureIdentityStore");
            Object comp = winIdCls.getField("Companion").get(null);
            Object store = comp.getClass().getMethod("open").invoke(comp);
            System.out.println("WIN_DPAPI_STORE=" + store);

            Class<?> rpcPlatCls = Class.forName("dev.p2pkit.rpc.RpcPlatform");
            Class<?> rpcPlatJvmKt = Class.forName("dev.p2pkit.rpc.RpcPlatformJvmKt");
            Object rpcComp = rpcPlatCls.getField("Companion").get(null);
            Class<?> jvmSecCls = Class.forName("dev.p2pkit.core.security.JvmSecureIdentityStore");
            Object rpcPlat = rpcPlatJvmKt.getMethod("jvm", rpcComp.getClass(), jvmSecCls).invoke(null, rpcComp, store);
            System.out.println("RPC_PLATFORM=" + rpcPlat);
        } catch (Throwable t) {
            System.out.println("P2PKIT_INIT_ERR=" + t);
            t.printStackTrace(System.out);
        }
    }
}

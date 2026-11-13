package io.github.wificalling.simcontrol;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

public final class CountrySnapshotTest {
    static int checks;
    static final String CLEAN = "DCI_RELEASE status=1001\nLSM_DEINIT status=1\n";
    static void yes(boolean value) { checks++; if (!value) throw new AssertionError(checks); }
    static void bad(Runnable action) {
        checks++;
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("accepted invalid snapshot " + checks);
    }
    public static void main(String[] args) throws Exception {
        String ram = "MEM label=stored_country_string address=cd3465c8 bytes=47420000000000000000000000000000\n"
            + "MEM label=dynamic_country_string address=ab123401 bytes=434e000000000000\n"
            + "OEM_READ_SUMMARY complete=1 aborted=0 stopped=0\n" + CLEAN;
        yes(CountrySnapshot.memory(ram).equals("动态：CN\n持久缓存（RAM）：GB"));
        bad(() -> CountrySnapshot.memory(ram.replace("complete=1", "complete=0")));
        bad(() -> CountrySnapshot.memory(ram.replace("DCI_RELEASE status=1001", "DCI_RELEASE status=0")));
        bad(() -> CountrySnapshot.memory(ram.replace("47420000000000000000000000000000", "47")));
        yes(CountrySnapshot.memory("SINGO_INSTANCE_NULL\nOEM_READ_SUMMARY complete=0 aborted=0 stopped=0\n" + CLEAN).contains("无 IMS 实例"));
        bad(() -> CountrySnapshot.memory("SINGO_INSTANCE_NULL\nOEM_READ_SUMMARY complete=0 aborted=1 stopped=0\n" + CLEAN));
        yes(CountrySnapshot.memory(ram.replace("MEM label=dynamic_country_string address=ab123401 bytes=434e000000000000", "DYNAMIC_COUNTRY_NULL")).contains("动态对象尚未建立"));
        byte[] bytes = new byte[1024]; bytes[62] = 'G'; bytes[63] = 'B';
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) hex.append(String.format("%02x", b));
        String efs = "FILE_BEGIN /nv/item_files/ims/ims_sip_config\nFILE_DATA 0 0 " + hex
            + "\nFILE_DATA 0 1024 \nCLOSE_ERROR 0\nFILE_END 0 complete=1\nREAD_SUMMARY complete=2 aborted=0 stopped=0\n" + CLEAN;
        yes(CountrySnapshot.efs(efs, 0).equals("GB"));
        bad(() -> CountrySnapshot.efs(efs.replace("CLOSE_ERROR 0", "CLOSE_ERROR 5"), 0));
        bad(() -> CountrySnapshot.efs(efs.replace("FILE_DATA 0 1024", "FILE_DATA 0 1023"), 0));
        bad(() -> CountrySnapshot.efs(efs.replace("FILE_DATA 0 1024 \n", ""), 0));
        bad(() -> CountrySnapshot.efs(efs, 1));
        bad(() -> CountrySnapshot.country(new byte[]{'C','N'}, 0, 2));
        yes(CountrySnapshot.country(new byte[]{'n','u','l','l',0}, 0, 5).contains("未设置"));
        if (args.length == 3) {
            String r0 = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8).replace("\r\n", "\n");
            String r1 = new String(Files.readAllBytes(Paths.get(args[1])), StandardCharsets.UTF_8).replace("\r\n", "\n");
            String ef = new String(Files.readAllBytes(Paths.get(args[2])), StandardCharsets.UTF_8).replace("\r\n", "\n");
            yes(CountrySnapshot.memory(r0).contains("无 IMS 实例"));
            yes(CountrySnapshot.memory(r1).equals("动态：GB\n持久缓存（RAM）：GB"));
            yes(CountrySnapshot.efs(ef, 0).contains("未设置"));
            yes(CountrySnapshot.efs(ef, 1).equals("GB"));
        }
        System.out.println("CountrySnapshotTest: " + checks + " checks passed");
    }
}

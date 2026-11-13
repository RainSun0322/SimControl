package io.github.wificalling.simcontrol;

import java.io.ByteArrayOutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Strict decoding of completed diagnostic snapshots; never uses the update target. */
final class CountrySnapshot {
    static String country(byte[] bytes, int offset, int length) {
        int end = offset;
        while (end < offset + length && bytes[end] != 0) end++;
        if (end == offset + length) throw new IllegalArgumentException("国家字段缺少结束符");
        String value = new String(bytes, offset, end - offset, java.nio.charset.StandardCharsets.US_ASCII);
        if (value.isEmpty()) return "空字符串";
        if (value.equals("null")) return "未设置（原值 null）";
        if (!value.matches("[A-Z]{2}")) throw new IllegalArgumentException("未知国家字段格式");
        return value;
    }
    static byte[] hex(String value) {
        if (!value.matches("(?:[0-9a-fA-F]{2})*")) throw new IllegalArgumentException("无效十六进制");
        byte[] b = new byte[value.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(value.substring(i*2, i*2+2), 16);
        return b;
    }
    static void cleaned(String raw) {
        if (!raw.contains("DCI_RELEASE status=1001") || !raw.contains("LSM_DEINIT status=1"))
            throw new IllegalArgumentException("诊断客户端未确认释放：查看读取日志");
    }
    static String memory(String raw) {
        raw = raw.replace("\r", "");
        cleaned(raw);
        if (raw.contains("SINGO_INSTANCE_NULL") && raw.contains("complete=0 aborted=0 stopped=0"))
            return "动态：无 IMS 实例\n持久缓存（RAM）：无 IMS 实例";
        if (!raw.contains("OEM_READ_SUMMARY complete=1 aborted=0 stopped=0"))
            throw new IllegalArgumentException("RAM 快照未完成或读取期间发生变化");
        String dynamic = raw.contains("DYNAMIC_COUNTRY_NULL") ? "动态对象尚未建立" : field(raw, "dynamic_country_string", 8);
        return "动态：" + dynamic + "\n持久缓存（RAM）：" + field(raw, "stored_country_string", 16);
    }
    static String field(String raw, String label, int size) {
        Matcher m = Pattern.compile("(?m)^MEM label=" + label + " address=[0-9a-f]+ bytes=([0-9a-f]+)\\r?$").matcher(raw);
        if (!m.find()) throw new IllegalArgumentException("缺少字段 " + label);
        byte[] value = hex(m.group(1));
        if (value.length != size) throw new IllegalArgumentException("字段长度错误");
        return country(value, 0, size);
    }
    static String efs(String raw, int slot) {
        raw = raw.replace("\r", "");
        cleaned(raw);
        if (!raw.contains("READ_SUMMARY complete=2 aborted=0 stopped=0"))
            throw new IllegalArgumentException("EFS 读取未完成");
        int start = raw.indexOf("FILE_BEGIN /nv/item_files/ims/ims_sip_config" + (slot == 0 ? "\n" : "_Subscription01\n"));
        int end = raw.indexOf("FILE_END " + slot + " complete=1", start);
        if (start < 0 || end < 0 || !raw.substring(start, end).contains("CLOSE_ERROR 0"))
            throw new IllegalArgumentException("EFS 文件读取/关闭未确认");
        Matcher m = Pattern.compile("(?m)^FILE_DATA " + slot + " (\\d+) ([0-9a-f]*)$").matcher(raw.substring(start, end));
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        boolean eof = false;
        while (m.find()) {
            if (eof || Integer.parseInt(m.group(1)) != data.size()) throw new IllegalArgumentException("EFS 数据不连续");
            byte[] b = hex(m.group(2)); data.write(b, 0, b.length); eof = b.length < 1024;
        }
        if (!eof || data.size() != 1024) throw new IllegalArgumentException("EFS 格式与当前固件不符");
        return country(data.toByteArray(), 0x3e, 10);
    }
}

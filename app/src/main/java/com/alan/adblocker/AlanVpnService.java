package com.alan.adblocker;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class AlanVpnService extends VpnService implements Runnable {
    public static final String ACTION_START = "com.alan.adblocker.START";
    public static final String ACTION_STOP = "com.alan.adblocker.STOP";

    private static final String TAG = "AlanVpnService";
    private static final String CHANNEL_ID = "alan_adblocker_channel";
    private static final int NOTIFICATION_ID = 55;
    private static volatile boolean running = false;

    private Thread worker;
    private ParcelFileDescriptor vpnInterface;
    private final Set<String> blockedSuffixes = new HashSet<>();

    public static boolean isRunning() {
        return running;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopVpn();
            return START_NOT_STICKY;
        }
        startVpn();
        return START_STICKY;
    }

    private synchronized void startVpn() {
        if (running) return;
        loadBlockList();
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());

        try {
            Builder builder = new Builder();
            builder.setSession("Alan AdBlocker v5 DNS Only");
            builder.addAddress("10.111.0.2", 32);

            // v5 DNS-only: usa DNS reais e roteia SOMENTE os IPs dos DNS.
            // Não usa rota 0.0.0.0/0, então não prende a internet inteira do celular.
            builder.addDnsServer("1.1.1.1");
            builder.addDnsServer("8.8.8.8");
            builder.addRoute("1.1.1.1", 32);
            builder.addRoute("8.8.8.8", 32);
            
            // Modo seguro: leitura bloqueante evita o túnel ficar ativo sem responder DNS.
            builder.setBlocking(true);

            // Bypass de emergência: deixa ChatGPT, Termux e Chrome fora da VPN.
            // Assim, se o bloqueador falhar, você ainda consegue falar comigo e baixar correções.
            addBypassApp(builder, "com.openai.chatgpt");
            addBypassApp(builder, "com.termux");
            addBypassApp(builder, "com.android.chrome");
            addBypassApp(builder, "com.sec.android.app.sbrowser");


            vpnInterface = builder.establish();
            if (vpnInterface == null) {
                stopSelf();
                return;
            }

            running = true;
            worker = new Thread(this, "AlanAdBlockerThread");
            worker.start();
        } catch (Exception e) {
            Log.e(TAG, "Erro ao iniciar VPN", e);
            stopVpn();
        }
    }


    private void addBypassApp(Builder builder, String packageName) {
        try {
            builder.addDisallowedApplication(packageName);
        } catch (Exception ignored) {
            // App não instalado ou não disponível neste aparelho.
        }
    }

    private void loadBlockList() {
        blockedSuffixes.clear();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(getAssets().open("blocked_domains.txt")))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim().toLowerCase(Locale.US);
                if (line.isEmpty() || line.startsWith("#")) continue;
                blockedSuffixes.add(line);
            }
        } catch (Exception e) {
            Log.e(TAG, "Falha ao carregar lista de bloqueio", e);
            blockedSuffixes.add("doubleclick.net");
            blockedSuffixes.add("googlesyndication.com");
            blockedSuffixes.add("googleadservices.com");
            blockedSuffixes.add("admob.com");
            blockedSuffixes.add("unityads.unity3d.com");
        }
    }

    private synchronized void stopVpn() {
        running = false;
        try {
            if (vpnInterface != null) vpnInterface.close();
        } catch (Exception ignored) {}
        vpnInterface = null;
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        stopVpn();
        super.onDestroy();
    }

    @Override
    public void run() {
        if (vpnInterface == null) return;
        try (FileInputStream input = new FileInputStream(vpnInterface.getFileDescriptor());
             FileOutputStream output = new FileOutputStream(vpnInterface.getFileDescriptor())) {

            ByteBuffer packet = ByteBuffer.allocate(32767);
            while (running) {
                packet.clear();
                int length = input.read(packet.array());
                if (length <= 0) {
                    Thread.sleep(12);
                    continue;
                }

                byte[] data = Arrays.copyOf(packet.array(), length);
                DnsRequest dns = parseDnsRequest(data, length);
                if (dns == null) continue;

                byte[] dnsResponse;
                if (shouldBlock(dns.domain)) {
                    dnsResponse = buildBlockedResponse(dns.dnsPayload);
                    Log.i(TAG, "Bloqueado: " + dns.domain);
                } else {
                    dnsResponse = forwardDns(dns.dnsPayload, dns.dstIp);
                }

                if (dnsResponse != null && dnsResponse.length > 0) {
                    byte[] responsePacket = buildUdpIpResponse(dns, dnsResponse);
                    output.write(responsePacket);
                }
            }
        } catch (Exception e) {
            if (running) Log.e(TAG, "Erro no loop VPN", e);
        } finally {
            running = false;
        }
    }

    private boolean shouldBlock(String domain) {
        if (domain == null || domain.isEmpty()) return false;
        String d = domain.toLowerCase(Locale.US);
        for (String suffix : blockedSuffixes) {
            if (d.equals(suffix) || d.endsWith("." + suffix)) return true;
        }
        return false;
    }

    private DnsRequest parseDnsRequest(byte[] packet, int length) {
        try {
            if (length < 28) return null;
            int version = (packet[0] >> 4) & 0x0F;
            if (version != 4) return null;

            int ihl = (packet[0] & 0x0F) * 4;
            if (ihl < 20 || length < ihl + 8) return null;

            int protocol = packet[9] & 0xFF;
            if (protocol != 17) return null; // UDP

            int udpStart = ihl;
            int srcPort = readU16(packet, udpStart);
            int dstPort = readU16(packet, udpStart + 2);
            if (dstPort != 53) return null;

            int udpLength = readU16(packet, udpStart + 4);
            int dnsStart = udpStart + 8;
            int dnsLength = Math.min(udpLength - 8, length - dnsStart);
            if (dnsLength < 12) return null;

            byte[] srcIp = Arrays.copyOfRange(packet, 12, 16);
            byte[] dstIp = Arrays.copyOfRange(packet, 16, 20);
            byte[] dnsPayload = Arrays.copyOfRange(packet, dnsStart, dnsStart + dnsLength);
            String domain = parseDomain(dnsPayload);

            return new DnsRequest(srcIp, dstIp, srcPort, dstPort, dnsPayload, domain);
        } catch (Exception e) {
            return null;
        }
    }

    private String parseDomain(byte[] dns) {
        StringBuilder sb = new StringBuilder();
        int pos = 12;
        while (pos < dns.length) {
            int len = dns[pos] & 0xFF;
            if (len == 0) break;
            if ((len & 0xC0) != 0) break;
            pos++;
            if (pos + len > dns.length) break;
            if (sb.length() > 0) sb.append('.');
            for (int i = 0; i < len; i++) sb.append((char) (dns[pos + i] & 0xFF));
            pos += len;
        }
        return sb.toString();
    }

    private byte[] buildBlockedResponse(byte[] query) {
        // Resposta DNS válida sem registros. Isso costuma ser mais estável que NXDOMAIN
        // em alguns apps, porque não quebra tanto o carregamento do restante do app.
        byte[] response = Arrays.copyOf(query, query.length);
        response[2] = (byte) 0x81; // response + recursion desired
        response[3] = (byte) 0x80; // no error
        response[6] = 0; response[7] = 0;   // ANCOUNT = 0
        response[8] = 0; response[9] = 0;   // NSCOUNT = 0
        response[10] = 0; response[11] = 0; // ARCOUNT = 0
        return response;
    }

    private byte[] forwardDns(byte[] dnsPayload, byte[] preferredServerIp) {
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            protect(socket);
            socket.setSoTimeout(2500);

            String preferred = ipToString(preferredServerIp);
            String[] upstreams = new String[]{preferred, "1.1.1.1", "8.8.8.8", "9.9.9.9"};
            for (String server : upstreams) {
                if (server == null || server.isEmpty()) continue;
                try {
                    InetAddress upstream = InetAddress.getByName(server);
                    DatagramPacket request = new DatagramPacket(dnsPayload, dnsPayload.length, upstream, 53);
                    socket.send(request);

                    byte[] buffer = new byte[4096];
                    DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                    socket.receive(response);
                    return Arrays.copyOf(response.getData(), response.getLength());
                } catch (Exception ignored) {
                    // tenta o próximo DNS
                }
            }
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (socket != null) socket.close();
        }
    }

    private String ipToString(byte[] ip) {
        if (ip == null || ip.length != 4) return null;
        return (ip[0] & 0xFF) + "." + (ip[1] & 0xFF) + "." + (ip[2] & 0xFF) + "." + (ip[3] & 0xFF);
    }

    private byte[] buildUdpIpResponse(DnsRequest dns, byte[] dnsResponse) {
        int totalLength = 20 + 8 + dnsResponse.length;
        byte[] packet = new byte[totalLength];

        packet[0] = 0x45;
        packet[1] = 0;
        writeU16(packet, 2, totalLength);
        writeU16(packet, 4, 0);
        writeU16(packet, 6, 0);
        packet[8] = 64;
        packet[9] = 17;
        System.arraycopy(dns.dstIp, 0, packet, 12, 4);
        System.arraycopy(dns.srcIp, 0, packet, 16, 4);
        writeU16(packet, 10, 0);
        writeU16(packet, 10, ipChecksum(packet, 0, 20));

        int udp = 20;
        writeU16(packet, udp, dns.dstPort);
        writeU16(packet, udp + 2, dns.srcPort);
        writeU16(packet, udp + 4, 8 + dnsResponse.length);
        writeU16(packet, udp + 6, 0);
        System.arraycopy(dnsResponse, 0, packet, udp + 8, dnsResponse.length);

        int udpChecksum = udpChecksum(packet, 20, 8 + dnsResponse.length, dns.dstIp, dns.srcIp);
        if (udpChecksum == 0) udpChecksum = 0xFFFF;
        writeU16(packet, udp + 6, udpChecksum);
        return packet;
    }

    private int udpChecksum(byte[] packet, int udpStart, int udpLength, byte[] srcIp, byte[] dstIp) {
        long sum = 0;
        // pseudo-header IPv4
        for (int i = 0; i < 4; i += 2) {
            sum += ((srcIp[i] & 0xFF) << 8) | (srcIp[i + 1] & 0xFF);
            sum += ((dstIp[i] & 0xFF) << 8) | (dstIp[i + 1] & 0xFF);
        }
        sum += 17;
        sum += udpLength;

        for (int i = udpStart; i < udpStart + udpLength; i += 2) {
            int word = (packet[i] & 0xFF) << 8;
            if (i + 1 < udpStart + udpLength) word |= (packet[i + 1] & 0xFF);
            sum += word;
            while ((sum & 0xFFFF0000L) != 0) sum = (sum & 0xFFFFL) + (sum >> 16);
        }
        return (int) (~sum) & 0xFFFF;
    }

    private int readU16(byte[] data, int pos) {
        return ((data[pos] & 0xFF) << 8) | (data[pos + 1] & 0xFF);
    }

    private void writeU16(byte[] data, int pos, int value) {
        data[pos] = (byte) ((value >> 8) & 0xFF);
        data[pos + 1] = (byte) (value & 0xFF);
    }

    private int ipChecksum(byte[] data, int start, int length) {
        long sum = 0;
        for (int i = start; i < start + length; i += 2) {
            int word = ((data[i] & 0xFF) << 8) + (data[i + 1] & 0xFF);
            sum += word;
            while ((sum & 0xFFFF0000L) != 0) sum = (sum & 0xFFFFL) + (sum >> 16);
        }
        return (int) (~sum) & 0xFFFF;
    }

    private Notification buildNotification() {
        Intent intent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        return builder
                .setContentTitle("Alan AdBlocker ativo")
                .setContentText("v5 DNS-only: não prende a internet inteira.")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Alan AdBlocker", NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private static class DnsRequest {
        final byte[] srcIp;
        final byte[] dstIp;
        final int srcPort;
        final int dstPort;
        final byte[] dnsPayload;
        final String domain;

        DnsRequest(byte[] srcIp, byte[] dstIp, int srcPort, int dstPort, byte[] dnsPayload, String domain) {
            this.srcIp = srcIp;
            this.dstIp = dstIp;
            this.srcPort = srcPort;
            this.dstPort = dstPort;
            this.dnsPayload = dnsPayload;
            this.domain = domain;
        }
    }
}

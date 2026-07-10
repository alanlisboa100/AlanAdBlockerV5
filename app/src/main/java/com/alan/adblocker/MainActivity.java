package com.alan.adblocker;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int VPN_REQUEST_CODE = 717;
    private TextView statusText;
    private Button mainButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildInterface();
        askNotificationPermissionIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void buildInterface() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(11, 16, 32));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(30), dp(22), dp(24));
        scroll.addView(root);

        TextView icon = new TextView(this);
        icon.setText("🛡️");
        icon.setTextSize(46);
        icon.setGravity(Gravity.CENTER);
        root.addView(icon, matchWrap());

        TextView title = new TextView(this);
        title.setText("Alan AdBlocker");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(null, 1);
        root.addView(title, matchWrap());

        TextView subtitle = new TextView(this);
        subtitle.setText("Bloqueador de anúncios para apps usando VPN local e filtro DNS. Não precisa de root.");
        subtitle.setTextColor(Color.rgb(203, 213, 225));
        subtitle.setTextSize(16);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subParams = matchWrap();
        subParams.setMargins(0, dp(10), 0, dp(22));
        root.addView(subtitle, subParams);

        statusText = new TextView(this);
        statusText.setTextSize(18);
        statusText.setGravity(Gravity.CENTER);
        statusText.setTypeface(null, 1);
        statusText.setPadding(dp(16), dp(16), dp(16), dp(16));
        root.addView(statusText, matchWrap());

        mainButton = new Button(this);
        mainButton.setTextSize(18);
        mainButton.setAllCaps(false);
        LinearLayout.LayoutParams btnParams = matchWrap();
        btnParams.setMargins(0, dp(22), 0, dp(12));
        root.addView(mainButton, btnParams);

        mainButton.setOnClickListener(v -> {
            if (AlanVpnService.isRunning()) stopVpn();
            else prepareAndStartVpn();
        });

        Button openVpnSettings = new Button(this);
        openVpnSettings.setText("Abrir configurações de VPN");
        openVpnSettings.setAllCaps(false);
        openVpnSettings.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_VPN_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "Não consegui abrir as configurações de VPN.", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams vpnParams = matchWrap();
        vpnParams.setMargins(0, dp(6), 0, dp(10));
        root.addView(openVpnSettings, vpnParams);

        Button openDnsSettings = new Button(this);
        openDnsSettings.setText("Abrir DNS privado do Android");
        openDnsSettings.setAllCaps(false);
        openDnsSettings.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "Não consegui abrir as configurações.", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(openDnsSettings, matchWrap());

        TextView info = new TextView(this);
        info.setText(
                "Como usar:\n" +
                "1. Toque em Ligar bloqueador.\n" +
                "2. Aceite a permissão de VPN do Android.\n" +
                "3. Deixe o app ativo enquanto usa seus aplicativos.\n\n" +
                "O que ele bloqueia:\n" +
                "• Domínios de anúncios e rastreadores conhecidos.\n" +
                "• Muitos anúncios carregados por SDKs externos.\n\n" +
                "Limite importante:\n" +
                "Não remove anúncios que vêm do mesmo servidor do conteúdo, como alguns anúncios de YouTube, TikTok, Instagram, Facebook e jogos grandes."
        );
        info.setTextColor(Color.rgb(226, 232, 240));
        info.setTextSize(15);
        info.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams infoParams = matchWrap();
        infoParams.setMargins(0, dp(20), 0, 0);
        root.addView(info, infoParams);

        TextView tip = new TextView(this);
        tip.setText("Dica: se o Android estiver com DNS privado configurado, deixe em Automático ou Desativado enquanto usa este bloqueador.");
        tip.setTextColor(Color.rgb(250, 204, 21));
        tip.setTextSize(14);
        LinearLayout.LayoutParams tipParams = matchWrap();
        tipParams.setMargins(0, dp(20), 0, 0);
        root.addView(tip, tipParams);

        setContentView(scroll);
        updateStatus();
    }

    private void prepareAndStartVpn() {
        Intent prepareIntent = VpnService.prepare(this);
        if (prepareIntent != null) {
            startActivityForResult(prepareIntent, VPN_REQUEST_CODE);
        } else {
            startVpn();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_REQUEST_CODE && resultCode == RESULT_OK) {
            startVpn();
        } else if (requestCode == VPN_REQUEST_CODE) {
            Toast.makeText(this, "Permissão da VPN negada.", Toast.LENGTH_SHORT).show();
        }
    }

    private void startVpn() {
        Intent intent = new Intent(this, AlanVpnService.class);
        intent.setAction(AlanVpnService.ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent);
        else startService(intent);
        Toast.makeText(this, "Bloqueador ativando...", Toast.LENGTH_SHORT).show();
        statusText.postDelayed(this::updateStatus, 900);
    }

    private void stopVpn() {
        Intent intent = new Intent(this, AlanVpnService.class);
        intent.setAction(AlanVpnService.ACTION_STOP);
        startService(intent);
        Toast.makeText(this, "Bloqueador desligado.", Toast.LENGTH_SHORT).show();
        statusText.postDelayed(this::updateStatus, 700);
    }

    private void updateStatus() {
        boolean running = AlanVpnService.isRunning();
        if (running) {
            statusText.setText("STATUS: ATIVO");
            statusText.setTextColor(Color.rgb(34, 197, 94));
            mainButton.setText("Desligar bloqueador");
        } else {
            statusText.setText("STATUS: DESLIGADO");
            statusText.setTextColor(Color.rgb(248, 113, 113));
            mainButton.setText("Ligar bloqueador");
        }
    }

    private void askNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 99);
        }
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

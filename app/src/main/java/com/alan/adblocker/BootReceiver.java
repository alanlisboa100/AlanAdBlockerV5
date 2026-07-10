package com.alan.adblocker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        // O Android exige nova permissão do usuário para VPN em alguns aparelhos.
        // Por segurança, não inicia automaticamente. O usuário liga pelo botão.
    }
}

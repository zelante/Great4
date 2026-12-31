package ua.pp.great4.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Отримує від Android хід встановлення і за потреби показує системне підтвердження. */
public final class InstallReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        String text;
        switch (status) {
            case PackageInstaller.STATUS_SUCCESS:
                text = "Great4 оновлено";
                break;
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                text = "Оновлення скасовано";
                break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                text = "Оновлення не підходить: інший підпис або пристрій";
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                text = "Для оновлення бракує місця";
                break;
            default:
                text = "Android не встановив оновлення";
                break;
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }
}

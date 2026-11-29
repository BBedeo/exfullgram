package app.exteraless.updater;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

import org.telegram.messenger.FileLog;

/**
 * Обновление прошло: системный установщик заменил пакет и убил наш процесс. Android
 * присылает ACTION_MY_PACKAGE_REPLACED только самому пакету, поэтому по нему возвращаем
 * пользователя в приложение — иначе после «Установить» он остаётся на рабочем столе.
 *
 * <p>Перезапускаем только если установку начал наш апдейтер ({@link
 * GitHubUpdater#consumeRelaunchRequest(Context)}): при ручной установке APK из файлового
 * менеджера пользователь занят другим делом, и выдёргивать его из чужого приложения нельзя.
 *
 * <p>С Android 10 запуск активности из фона может быть заблокирован
 * ({@code Background activity launch blocked}); исключения при этом не будет, а след
 * останется только в logcat. Тогда пользователь открывает приложение кнопкой «Открыть»
 * в системном установщике.
 */
public class AppUpdateReceiver extends BroadcastReceiver {

    static final String ACTION_INSTALL_RESULT = "app.exteraless.updater.INSTALL_RESULT";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (ACTION_INSTALL_RESULT.equals(action)) {
            handleInstallResult(context, intent);
            return;
        }
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        if (!GitHubUpdater.consumeRelaunchRequest(context)) {
            return;
        }
        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
            if (launch == null) {
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            FileLog.d("AppUpdateReceiver: relaunch after update");
            context.startActivity(launch);
        } catch (Exception e) {
            FileLog.e("AppUpdateReceiver: relaunch failed", e);
        }
    }

    private static void handleInstallResult(Context context, Intent intent) {
        GitHubUpdater.onInstallSessionFinished();
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirm);
                } catch (Exception e) {
                    FileLog.e("AppUpdateReceiver: failed to launch confirm intent", e);
                    GitHubUpdater.clearRelaunchRequest(context);
                    GitHubUpdater.notifyInstallFailed();
                }
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            FileLog.d("AppUpdateReceiver: PackageInstaller STATUS_SUCCESS");
        } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            FileLog.d("AppUpdateReceiver: PackageInstaller aborted by user");
            GitHubUpdater.clearRelaunchRequest(context);
        } else {
            FileLog.e("AppUpdateReceiver: PackageInstaller failed status=" + status + " msg=" + message);
            GitHubUpdater.clearRelaunchRequest(context);
            GitHubUpdater.notifyInstallFailed();
        }
    }
}

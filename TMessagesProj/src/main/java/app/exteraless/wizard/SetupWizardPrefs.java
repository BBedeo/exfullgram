package app.exteraless.wizard;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import app.exteraless.demo.DemoBackend;
import app.exteraless.settings.AccountSettingsProfiles;

/**
 * Per-account Setup Wizard state stored outside {@code nkmrcfg} and excluded from
 * {@link app.exteraless.backup.MigrationBackup}.
 *
 * Key invariants:
 * - Upgrade grandfathering marks already-activated accounts seen once so app updates never
 *   trigger onboarding on existing accounts, while preserving any already-pending account.
 * - Uses synchronous {@code commit()} + an in-process fallback set so SharedPreferences IO
 *   failures can never trap the user in an infinite re-open loop.
 */
public final class SetupWizardPrefs {

    public static final String PREFS_NAME = "exfullgram_setup_wizard";

    private static final String KEY_BOOTSTRAPPED_V1 = "bootstrapped_v1";
    private static final String KEY_MIGRATION_RESTORED = "migration_restored";
    private static final String KEY_DONE_PREFIX = "done_";
    private static final String KEY_PENDING_PREFIX = "pending_";

    private static final Set<String> dismissedInProcess = Collections.synchronizedSet(new HashSet<>());

    private SetupWizardPrefs() {
    }

    private static SharedPreferences prefs() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return null;
        }
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static String safeAccountId(int slot) {
        if (slot < 0 || slot >= UserConfig.MAX_ACCOUNT_COUNT) {
            return "";
        }
        try {
            return AccountSettingsProfiles.idFor(slot);
        } catch (Throwable e) {
            FileLog.e(e);
            return "";
        }
    }

    /**
     * Runs once on cold launch after updating to a build that ships Setup Wizard:
     * marks all already-activated / Test accounts done so existing users are never interrupted
     * on update, while skipping any account that was already marked pending (e.g. cold login
     * via ExternalActionActivity before LaunchActivity.onCreate).
     */
    public static void bootstrapExistingAccountsOnUpgrade() {
        try {
            SharedPreferences p = prefs();
            if (p == null || p.getBoolean(KEY_BOOTSTRAPPED_V1, false)) {
                return;
            }
            SharedPreferences.Editor editor = p.edit();
            for (int slot = 0; slot < UserConfig.MAX_ACCOUNT_COUNT; slot++) {
                boolean active = UserConfig.getInstance(slot).isClientActivated()
                        || DemoBackend.isTestAccount(slot);
                if (!active) {
                    continue;
                }
                String id = safeAccountId(slot);
                if (!id.isEmpty() && !p.getBoolean(KEY_PENDING_PREFIX + id, false)) {
                    editor.putBoolean(KEY_DONE_PREFIX + id, true);
                }
            }
            editor.putBoolean(KEY_BOOTSTRAPPED_V1, true).commit();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Marks that settings were restored via MigrationBackup so migrated users skip first-run onboarding. */
    public static void markMigrationRestored() {
        try {
            SharedPreferences p = prefs();
            if (p != null) {
                p.edit().putBoolean(KEY_MIGRATION_RESTORED, true)
                        .putBoolean(KEY_BOOTSTRAPPED_V1, true)
                        .commit();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static boolean isMigrationRestored() {
        try {
            SharedPreferences p = prefs();
            return p != null && p.getBoolean(KEY_MIGRATION_RESTORED, false);
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    /** Called immediately after a real login or new Test account creation commits UserConfig. */
    public static void markAccountPendingAfterLogin(int account) {
        String id = safeAccountId(account);
        if (id.isEmpty()) {
            return;
        }
        try {
            SharedPreferences p = prefs();
            if (p == null) {
                return;
            }
            SharedPreferences.Editor editor = p.edit().putBoolean(KEY_BOOTSTRAPPED_V1, true);
            if (!p.getBoolean(KEY_DONE_PREFIX + id, false)
                    && !p.getBoolean(KEY_MIGRATION_RESTORED, false)) {
                dismissedInProcess.remove(id);
                editor.putBoolean(KEY_PENDING_PREFIX + id, true);
            }
            editor.commit();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static boolean isPending(int account) {
        String id = safeAccountId(account);
        if (id.isEmpty() || dismissedInProcess.contains(id)) {
            return false;
        }
        try {
            SharedPreferences p = prefs();
            return p != null && p.getBoolean(KEY_PENDING_PREFIX + id, false);
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    public static boolean isDone(int account) {
        String id = safeAccountId(account);
        if (id.isEmpty()) {
            return true;
        }
        if (dismissedInProcess.contains(id)) {
            return true;
        }
        try {
            SharedPreferences p = prefs();
            return p != null && p.getBoolean(KEY_DONE_PREFIX + id, false);
        } catch (Throwable e) {
            FileLog.e(e);
            return true;
        }
    }

    public static void markCompleted(int account) {
        markTerminal(account);
    }

    public static void markSkipped(int account) {
        markTerminal(account);
    }

    private static void markTerminal(int account) {
        String id = safeAccountId(account);
        if (id.isEmpty()) {
            return;
        }
        dismissedInProcess.add(id);
        try {
            SharedPreferences p = prefs();
            if (p != null) {
                p.edit()
                        .putBoolean(KEY_BOOTSTRAPPED_V1, true)
                        .putBoolean(KEY_DONE_PREFIX + id, true)
                        .remove(KEY_PENDING_PREFIX + id)
                        .commit();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Clears state for a logged-out local Test account so recreating a fresh Test slot re-triggers cleanly. */
    public static void forgetAccount(String accountId) {
        if (accountId == null || accountId.isEmpty()) {
            return;
        }
        dismissedInProcess.remove(accountId);
        try {
            SharedPreferences p = prefs();
            if (p != null) {
                p.edit()
                        .remove(KEY_DONE_PREFIX + accountId)
                        .remove(KEY_PENDING_PREFIX + accountId)
                        .commit();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }
}

package org.telegram.messenger;

import android.app.backup.BackupAgentHelper;
import android.app.backup.BackupDataOutput;
import android.app.backup.BackupManager;
import android.app.backup.FileBackupHelper;
import android.app.backup.SharedPreferencesBackupHelper;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import app.exteraless.backup.CloudBackupFilter;

public class BackupAgent extends BackupAgentHelper {

    private static BackupManager backupManager;

    @Override
    public void onCreate() {
        final String[] files = {
                "saved_tokens",
                "saved_tokens_login",
                "nkmrcfg",
                "mainconfig",
                "exteraconfig",
                "pillstackconfig",
                "exfullgram_account_profiles_meta",
                "exfullgram_account_profiles_template"
        };
        addHelper("prefs", new SharedPreferencesBackupHelper(this, files) {
            @Override
            public void performBackup(ParcelFileDescriptor oldState, BackupDataOutput data, ParcelFileDescriptor newState) {
                if (getSharedPreferences("nkmrcfg", MODE_PRIVATE).getBoolean(CloudBackupFilter.SAVE_API_KEYS, true)) {
                    super.performBackup(oldState, data, newState);
                } else {
                    backupWithoutApiKeys(files, oldState, data, newState);
                }
            }
        });
    }

    /** The same entries as the stock helper writes, so restore stays the stock one. */
    private void backupWithoutApiKeys(String[] files, ParcelFileDescriptor oldState, BackupDataOutput data, ParcelFileDescriptor newState) {
        final File copies = new File(getNoBackupFilesDir(), "cloud_backup");
        try {
            Files.createDirectories(copies.toPath());
            for (String name : files) {
                // an empty commit waits for the pending writes of this file
                getSharedPreferences(name, MODE_PRIVATE).edit().commit();
                final File source = new File(getApplicationInfo().dataDir, "shared_prefs/" + name + ".xml");
                final File copy = new File(copies, name);
                if (source.exists()) {
                    final String xml = new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8);
                    Files.write(copy.toPath(), CloudBackupFilter.withoutApiKeys(xml).getBytes(StandardCharsets.UTF_8));
                } else {
                    Files.deleteIfExists(copy.toPath());
                }
            }
        } catch (IOException e) {
            // fails this backup pass: the previous cloud copy stays
            throw new IllegalStateException(e);
        }
        final Context copiesContext = new ContextWrapper(this) {
            @Override
            public File getFilesDir() {
                return copies;
            }
        };
        new FileBackupHelper(copiesContext, files).performBackup(oldState, data, newState);
    }

    public static void requestBackup() {
        if (backupManager == null) {
            backupManager = new BackupManager(ApplicationLoader.applicationContext);
        }
        backupManager.dataChanged();
    }
}

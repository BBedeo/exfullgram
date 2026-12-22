package app.exteraless.backup;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CloudBackupFilter {

    public static final String SAVE_API_KEYS = "OEBackupSaveApiKeys";

    private static final Pattern STRING_ENTRY = Pattern.compile("\\s*<string name=\"([^\"]*)\"(?:\\s*/>|>[^<]*</string>)");

    private CloudBackupFilter() {
    }

    public static boolean isSecretKey(String key) {
        return key.endsWith("Key") || key.contains("Token") || key.contains("AccountID");
    }

    /** Drops the API keys from the text of a SharedPreferences file. */
    public static String withoutApiKeys(String xml) {
        final Matcher matcher = STRING_ENTRY.matcher(xml);
        final StringBuffer out = new StringBuffer(xml.length());
        while (matcher.find()) {
            matcher.appendReplacement(out, isSecretKey(matcher.group(1)) ? "" : Matcher.quoteReplacement(matcher.group()));
        }
        return matcher.appendTail(out).toString();
    }
}

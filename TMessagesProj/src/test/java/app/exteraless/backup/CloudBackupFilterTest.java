package app.exteraless.backup;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CloudBackupFilterTest {

    @Test
    public void dropsOnlyTheApiKeys() {
        final String head = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>";
        final String kept = "\n    <string name=\"llmModel\">a$1\\b &lt;x&gt;</string>\n    <boolean name=\"OEBackupSaveApiKeys\" value=\"false\" />"
                + "\n    <set name=\"list\">\n        <string>one</string>\n    </set>";
        final String secrets = "\n    <string name=\"llmProviderOpenAIKey\">sk-1&#10;2</string>\n    <string name=\"cfApiToken\">t</string>"
                + "\n    <string name=\"cfAccountID\">id</string>\n    <string name=\"deepLTranslateKey\"></string>\n    <string name=\"groqKey\" />";
        assertEquals(head + kept + "\n</map>\n", CloudBackupFilter.withoutApiKeys(head + secrets + kept + "\n</map>\n"));
    }
}

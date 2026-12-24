package app.exteraless.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LocalSummaryTest {

    private static final String DIGEST = "Всем доброе утро, это еженедельный дайджест нашего клуба. "
            + "На прошлой неделе прошли три тренировки, пришло больше сорока человек. "
            + "Спасибо всем, кто помогал с инвентарём. "
            + "Главная новость: нам одобрили аренду зала на Парковой, 8, переезжаем с 1 февраля. "
            + "Зал в два раза больше, есть душ и раздевалки. "
            + "Старый зал работает до 30 января включительно. "
            + "Абонементы переносятся автоматически, ничего делать не нужно. "
            + "Стоимость не меняется до конца сезона. "
            + "Нам нужны волонтёры, чтобы перевезти маты и снаряды 31 января. "
            + "Машина уже есть, нужны шесть человек на три часа. "
            + "Берегите себя, на улице гололёд. "
            + "Хорошей недели и до встречи!";

    @Test
    public void picksTheMainNewsAndSkipsGreetings() {
        String summary = LocalSummary.summarize(DIGEST);
        assertTrue(summary, summary.contains("Главная новость: нам одобрили аренду зала на Парковой, 8, переезжаем с 1 февраля."));
        assertFalse(summary, summary.contains("доброе утро"));
        assertFalse(summary, summary.contains("до встречи"));
        assertTrue(summary, summary.length() < DIGEST.length() / 2);
    }

    @Test
    public void everySentenceIsCopiedFromTheTextInOrder() {
        String summary = LocalSummary.summarize(DIGEST);
        int from = 0;
        for (String sentence : summary.split("(?<=[.!?]) ")) {
            int at = DIGEST.indexOf(sentence, from);
            assertTrue(sentence, at >= 0);
            from = at + sentence.length();
        }
    }

    @Test
    public void linesWithoutFullStopsStaySeparate() {
        String text = "народ кто был на собрании вчера расскажу коротко\n"
                + "управляющая хочет поднять тариф на содержание на 18 процентов с марта\n"
                + "мы проголосовали против но кворума не было\n"
                + "поэтому соберут ещё раз 28 января в школе в 19 часов\n"
                + "иначе тариф примут автоматически через администрацию\n"
                + "бланк доверенности лежит у консьержа";
        String summary = LocalSummary.summarize(text);
        assertEquals(summary, 2, summary.split("\n").length);
        assertTrue(summary, summary.contains("поднять тариф на содержание на 18 процентов"));
    }

    @Test
    public void oneEndlessSentenceIsCut() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            text.append("слово").append(i).append(' ');
        }
        String summary = LocalSummary.summarize(text.toString());
        assertTrue(summary, summary.length() <= 241);
        assertTrue(summary, summary.endsWith("…"));
    }

    @Test
    public void longWordAfterAnEarlySpaceIsNotLost() {
        StringBuilder link = new StringBuilder("Links: https://example.com/");
        while (link.length() < 320) {
            link.append("abcdefgh");
        }
        String summary = LocalSummary.summarize(link.toString());
        assertTrue(summary, summary.startsWith("Links: https://example.com/abc"));
        assertEquals(summary, 241, summary.length());
    }

    @Test
    public void emptyAndSymbolOnlyTextIsSafe() {
        assertEquals("", LocalSummary.summarize(null));
        assertEquals("", LocalSummary.summarize("  \n "));
        assertEquals("🔥🔥🔥", LocalSummary.summarize("🔥🔥🔥"));
    }
}

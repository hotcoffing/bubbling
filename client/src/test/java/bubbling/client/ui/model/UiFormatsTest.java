package bubbling.client.ui.model;

import bubbling.common.enums.BubbleStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class UiFormatsTest {

    @Test
    void parsesAndFormatsDatesAndTimestampsSafely() {
        assertNull(UiFormats.parseInstant(null, ZoneOffset.UTC));
        assertNull(UiFormats.parseInstant(" ", ZoneOffset.UTC));
        assertNull(UiFormats.parseInstant("not-a-date", ZoneOffset.UTC));
        assertEquals(Instant.parse("2026-11-30T14:05:00Z"),
                UiFormats.parseInstant("2026-11-30T14:05:00", ZoneOffset.UTC));

        assertEquals("2026.11.30 14:05",
                UiFormats.formatDateTime("2026-11-30T14:05:00", UiFormats.DATE_TIME));
        assertEquals("11/30 14:05 기준",
                UiFormats.formatDateTime("2026-11-30T14:05:00", UiFormats.SHORT_DATE_TIME, " 기준"));
        assertEquals("raw-time 기준",
                UiFormats.formatDateTime("raw-time", UiFormats.SHORT_DATE_TIME, " 기준"));
        assertEquals("", UiFormats.formatDateTime("", UiFormats.DATE_TIME));

        assertEquals("—", UiFormats.formatKoreanDate(null));
        assertEquals("2026년 11월 30일", UiFormats.formatKoreanDate("2026-11-30T14:05:00"));
        assertEquals("2026년 11월 5일", UiFormats.formatKoreanDate("2026-11-05"));
        assertEquals("invalid", UiFormats.formatKoreanDate("invalid"));
    }

    @Test
    void formatsAverageScoresAndStatuses() {
        assertEquals("120점", UiFormats.formatAverageScore(120.0));
        assertEquals("120.5점", UiFormats.formatAverageScore(120.5));

        assertEquals("종료됨", UiFormats.roomStatus(true, false));
        assertEquals("진행 중 (만료됨)", UiFormats.roomStatus(false, true));
        assertEquals("진행 중", UiFormats.roomStatus(false, false));

        assertEquals("종료됨", UiFormats.bubbleStatus(BubbleStatus.ALIVE, true, false));
        assertEquals("진행 중 (만료됨)", UiFormats.bubbleStatus(BubbleStatus.EXPIRED, false, true));
        assertEquals("진행 중", UiFormats.bubbleStatus(BubbleStatus.ALIVE, false, false));
        assertEquals("만료됨", UiFormats.bubbleStatus(BubbleStatus.EXPIRED, false, false));
    }
}

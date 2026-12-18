package bubbling.client.ui.model;

import bubbling.common.enums.BubbleStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

// 날짜 / 시간, 평균 점수, 방 / 비눗방울 상태 문구 공통 포맷터
public final class UiFormats {
    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");
    public static final DateTimeFormatter SHORT_DATE_TIME = DateTimeFormatter.ofPattern("MM/dd HH:mm");

    private UiFormats() {
    }

    public static Instant parseInstant(String raw, ZoneId zone) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw).atZone(zone).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    public static String formatDateTime(String raw, DateTimeFormatter formatter) {
        return formatDateTime(raw, formatter, "");
    }

    public static String formatDateTime(String raw, DateTimeFormatter formatter, String suffix) {
        String tail = suffix == null ? "" : suffix;
        if (raw == null || raw.isBlank()) {
            return "";
        }
        try {
            return LocalDateTime.parse(raw).format(formatter) + tail;
        } catch (DateTimeParseException e) {
            return raw + tail;
        }
    }

    public static String formatKoreanDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return "—";
        }
        try {
            LocalDate date = raw.contains("T") ? LocalDateTime.parse(raw).toLocalDate() : LocalDate.parse(raw);
            return "%d년 %d월 %d일".formatted(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
        } catch (DateTimeParseException e) {
            return raw;
        }
    }

    public static String formatAverageScore(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-6) {
            return Math.round(value) + "점";
        }
        return String.format("%.1f점", value);
    }

    public static String roomStatus(boolean ended, boolean expired) {
        return ended ? "종료됨" : expired ? "진행 중 (만료됨)" : "진행 중";
    }

    public static String bubbleStatus(BubbleStatus status, boolean ended, boolean activeExpired) {
        if (ended) {
            return "종료됨";
        }
        if (activeExpired) {
            return "진행 중 (만료됨)";
        }
        return status == BubbleStatus.ALIVE ? "진행 중" : "만료됨";
    }
}

package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Problem;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

public final class GrowthTime {
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private GrowthTime() {}

    public static LocalDate today() {
        return LocalDate.now(BUSINESS_ZONE);
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    }

    public static LocalDateTime start(LocalDate date) {
        return date.atStartOfDay(BUSINESS_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    public static LocalDateTime utc(String dateTime) {
        try {
            return OffsetDateTime.parse(dateTime).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime().truncatedTo(ChronoUnit.MICROS);
        } catch (DateTimeParseException | NullPointerException e) {
            throw Problem.invalid("请输入包含时区的日期和时间");
        }
    }

    public static Range dates(LocalDate first, LocalDate last) {
        if (first == null && last == null) return null;
        if (first == null || last == null || last.isBefore(first)) throw Problem.invalid("请填写有效的起止日期");
        return new Range(start(first), start(last.plusDays(1)));
    }

    public record Range(LocalDateTime start, LocalDateTime end) {}
}

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

record MovieShowing(long id, String title, String description, LocalDate date, LocalTime time, LocalDateTime endAt,
                    String room, String coverPath, boolean archived) {
    boolean isAvailableNow() {
        return endAt != null && endAt.isAfter(LocalDateTime.now());
    }
}

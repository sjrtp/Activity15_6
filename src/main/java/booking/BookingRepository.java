import java.util.List;

// booking storage
interface BookingRepository extends Repository<Booking> {
    Booking at(int row, int col);
    Booking at(long showingId, int row, int col);
    List<Booking> forShowing(long showingId);
    void setShowing(long showingId);
}

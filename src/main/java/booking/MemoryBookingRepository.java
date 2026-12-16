import java.util.ArrayList;
import java.util.List;

// keeps bookings in memory
class MemoryBookingRepository implements BookingRepository {
    final List<Booking> all = new ArrayList<>();
    int next = 1;
    long showingId = -1;

    public synchronized void add(Booking b) {
        if (b.id == 0) b.id = next++;
        else next = Math.max(next, b.id + 1);
        all.add(b);
    }
    public synchronized void save(Booking b) { for (int i = 0; i < all.size(); i++) if (all.get(i).id == b.id) all.set(i, b); }
    public synchronized void remove(int id) {
        for (Booking booking : all) {
            if (booking.id == id) {
                booking.cancelled = true;
                booking.cancelledAt = java.time.LocalDateTime.now();
                booking.recordPayment("REFUND", booking.total());
                break;
            }
        }
    }

    public synchronized Booking at(int r, int c) { return at(showingId, r, c); }

    public synchronized Booking at(long movieId, int r, int c) {
        for (Booking b : all) if (!b.cancelled && b.showingId == movieId && b.hasSeat(r, c)) return b;
        return null;
    }

    public synchronized List<Booking> forShowing(long movieId) {
        List<Booking> list = new ArrayList<>();
        for (Booking b : all) if (b.showingId == movieId) list.add(b);
        list.sort((a, b) -> a.row != b.row ? a.row - b.row : a.col - b.col);
        return list;
    }

    public synchronized List<Booking> forAllBookings() {
        return new ArrayList<>(all);
    }

    public synchronized void setShowing(long movieId) { showingId = movieId; }

    synchronized void replaceAll(List<Booking> bookings) {
        all.clear();
        all.addAll(bookings);
        next = 1;
        for (Booking b : bookings) next = Math.max(next, b.id + 1);
    }

    public synchronized List<Booking> search(String q) {
        String s = q.toLowerCase();
        List<Booking> list = new ArrayList<>();
        for (Booking b : all) {
            if (b.showingId == showingId
                    && (s.isEmpty() || b.reference().toLowerCase().contains(s) || b.seat().toLowerCase().contains(s))) {
                list.add(b);
            }
        }
        list.sort((a, b) -> a.row != b.row ? a.row - b.row : a.col - b.col);
        return list;
    }
}

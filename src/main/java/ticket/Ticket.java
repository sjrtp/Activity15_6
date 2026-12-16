// ticket types: each one decides its own discount
abstract class Ticket {
    static final Ticket[] ALL = {new Regular(), new Senior(), new Pwd(), new Student()};

    abstract String name();
    abstract double rate();

    double discount(double price) { return price * rate(); }
    double total(double price) { return price - discount(price); }
    public String toString() { return name(); }

    static Ticket of(String name) {
        for (Ticket t : ALL) if (t.name().equals(name)) return t;
        return ALL[0];
    }

    static class Regular extends Ticket { String name() { return "Regular"; } double rate() { return 0; } }
    static class Senior extends Ticket { String name() { return "Senior"; } double rate() { return 0.20; } }
    static class Pwd extends Ticket { String name() { return "PWD"; } double rate() { return 0.20; } }
    static class Student extends Ticket { String name() { return "Student"; } double rate() { return 0.20; } }
}

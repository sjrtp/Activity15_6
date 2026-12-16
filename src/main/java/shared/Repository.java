import java.util.List;

// storage contract
interface Repository<T extends Entity> {
    void add(T item);
    void save(T item);
    void remove(int id);
    List<T> search(String text);
}

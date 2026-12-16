import java.awt.*;

class Man extends Person3D {
    final boolean beard;

    Man(Engine3D e, double X, double F, double Z, int id) {
        super(e, X, F, Z, id);
        beard = rnd.nextInt(4) == 0;
    }

    double chest() { return 0.22; }
    double belly() { return 0.17; }
    double hipWidth() { return 0.17; }
    double neck() { return 0.046; }
    Color lips() { return new Color(160, 90, 86); }

    void chin(Graphics2D g) {
        if (beard) e.ball(g, X, hy - 0.095, Z - 0.01, 0.063, 0.055, 0.066, hair, 5, 10, 2);
    }
}

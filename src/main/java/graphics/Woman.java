import java.awt.*;

class Woman extends Person3D {
    Woman(Engine3D e, double X, double F, double Z, int id) { super(e, X, F, Z, id); }

    double chest() { return 0.18; }
    double belly() { return 0.145; }
    double hipWidth() { return 0.185; }
    double neck() { return 0.038; }
    Color lips() { return new Color(190, 66, 84); }

    void backHair(Graphics2D g) {
        e.ball(g, X, hy - 0.08, Z + 0.075, 0.1, 0.13, 0.06, hair, 6, 10, 3);
    }
}

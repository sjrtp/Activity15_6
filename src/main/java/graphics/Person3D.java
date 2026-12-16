import java.awt.*;
import java.util.Random;

// a seated person: subclasses decide the body shape and the hair
abstract class Person3D {
    static final Color[] SHIRT = {new Color(62, 84, 150), new Color(150, 52, 52), new Color(48, 120, 96), new Color(200, 200, 208), new Color(34, 34, 44), new Color(196, 150, 60), new Color(120, 70, 140), new Color(210, 120, 140)};
    static final Color[] PANTS = {new Color(40, 44, 64), new Color(30, 30, 34), new Color(76, 64, 52), new Color(52, 60, 80)};
    static final Color[] SKIN = {new Color(238, 196, 164), new Color(210, 160, 122), new Color(156, 106, 76), new Color(104, 70, 50)};
    static final Color[] HAIR = {new Color(26, 20, 18), new Color(62, 42, 30), new Color(112, 82, 52), new Color(150, 150, 156), new Color(14, 14, 18), new Color(96, 44, 30)};

    final Engine3D e;
    final double X, F, Z, hy;
    final Random rnd;
    final Color skin, hair, shirt, pants, shoe = new Color(24, 22, 24);
    final Prop prop;

    Person3D(Engine3D e, double X, double F, double Z, int id) {
        this.e = e; this.X = X; this.F = F; this.Z = Z;
        hy = F + 1.34;
        rnd = new Random(id * 7919L + 13);
        rnd.nextBoolean();
        skin = SKIN[rnd.nextInt(4)]; hair = HAIR[rnd.nextInt(HAIR.length)]; shirt = SHIRT[rnd.nextInt(SHIRT.length)]; pants = PANTS[rnd.nextInt(4)];
        prop = Prop.pick(rnd);
    }

    // man or woman, chosen by the seat
    static Person3D of(Engine3D e, double X, double F, double Z, int id) {
        return new Random(id * 7919L + 13).nextBoolean() ? new Man(e, X, F, Z, id) : new Woman(e, X, F, Z, id);
    }

    abstract double chest();
    abstract double belly();
    abstract double hipWidth();
    abstract double neck();
    abstract Color lips();

    void chin(Graphics2D g) { }
    void backHair(Graphics2D g) { }

    void draw(Graphics2D g, boolean behind) {
        boolean near = e.depth(X, F + 1, Z) < 9;
        e.detail.get()[0] = near ? 1 : 0.6;
        double[][] pose = prop.pose(X, F, Z, hy);

        Runnable lower = () -> {
            for (int s = -1; s <= 1; s += 2) {
                e.limb(g, X + s * 0.1, F + 0.53, Z - 0.45, X + s * 0.1, F + 0.1, Z - 0.52, 0.058, 0.042, pants);
                e.ball(g, X + s * 0.1, F + 0.05, Z - 0.57, 0.048, 0.04, 0.095, shoe, 6, 10, false);
            }
        };
        Runnable thighs = () -> { for (int s = -1; s <= 1; s += 2) e.limb(g, X + s * 0.09, F + 0.53, Z, X + s * 0.1, F + 0.54, Z - 0.45, 0.08, 0.062, pants); };
        Runnable hips = () -> e.ball(g, X, F + 0.55, Z + 0.04, hipWidth(), 0.1, 0.12, pants, 8, 12, false);
        Runnable torso = () -> {
            e.ball(g, X, F + 0.8, Z + 0.06, belly(), 0.22, 0.105, shirt, 10, 14, false);
            e.ball(g, X, F + 1.0, Z + 0.06, chest() - 0.01, 0.15, 0.115, shirt, 10, 14, false);
        };
        Runnable neckPart = () -> e.limb(g, X, F + 1.08, Z + 0.05, X, hy - 0.08, Z + 0.03, neck(), neck() - 0.004, skin);
        Runnable head = () -> {
            Color eye = new Color(30, 20, 16);
            e.ball(g, X, hy, Z + 0.01, 0.083, 0.108, 0.1, skin, 16, 20, false);
            chin(g);
            if (near) {
                for (int s = -1; s <= 1; s += 2) {
                    e.ball(g, X + s * 0.084, hy, Z + 0.02, 0.011, 0.028, 0.018, skin, 5, 8, false);
                    e.ball(g, X + s * 0.032, hy + 0.015, Z - 0.0835, 0.008, 0.011, 0.004, eye, 3, 6, false);
                    e.ball(g, X + s * 0.032, hy + 0.04, Z - 0.0765, 0.017, 0.004, 0.004, hair, 3, 6, false);
                }
                e.ball(g, X, hy - 0.025, Z - 0.098, 0.012, 0.016, 0.016, skin, 4, 8, false);
                e.ball(g, X, hy - 0.06, Z - 0.075, 0.02, 0.004, 0.004, lips(), 3, 6, false);
            }
            e.ball(g, X, hy + 0.02, Z + 0.03, 0.093, 0.113, 0.108, hair, 14, 18, 1);
            backHair(g);
        };
        Runnable limbs = () -> {
            for (int s = 0; s < 2; s++) {
                double[] elbow = pose[2 * s], hand = pose[2 * s + 1];
                double side = s == 0 ? -1 : 1;
                e.limb(g, X + side * (chest() - 0.005), F + 1.02, Z + 0.05, elbow[0], elbow[1], elbow[2], 0.05, 0.042, shirt);
                e.limb(g, elbow[0], elbow[1], elbow[2], hand[0], hand[1], hand[2], 0.04, 0.03, skin);
                e.ball(g, hand[0], hand[1], hand[2], 0.03, 0.025, 0.045, skin, 6, 10, false);
            }
            prop.draw(e, g, X, F, Z, pose);
        };
        Runnable[] order = behind
                ? new Runnable[]{lower, thighs, hips, limbs, torso, neckPart, head}
                : new Runnable[]{torso, neckPart, head, hips, limbs, thighs, lower};
        for (Runnable r : order) r.run();
        e.detail.get()[0] = 1;
    }
}

import java.awt.*;
import java.util.Random;

// what a person holds; each prop poses the arms its own way
abstract class Prop {
    // {left elbow, left hand, right elbow, right hand}
    double[][] pose(double X, double F, double Z, double hy) {
        return new double[][]{{X - 0.25, F + 0.78, Z}, {X - 0.2, F + 0.645, Z - 0.31}, {X + 0.25, F + 0.78, Z}, {X + 0.2, F + 0.645, Z - 0.31}};
    }

    void draw(Engine3D e, Graphics2D g, double X, double F, double Z, double[][] pose) { }

    static Prop pick(Random r) {
        double s = r.nextDouble();
        boolean eat = r.nextBoolean();
        return s < 0.3 ? new Popcorn(eat) : s < 0.55 ? new Soda() : s < 0.7 ? new Phone() : new Empty();
    }

    static class Empty extends Prop { }

    static class Popcorn extends Prop {
        final boolean eating;

        Popcorn(boolean eating) { this.eating = eating; }

        double[][] pose(double X, double F, double Z, double hy) {
            double[][] p = super.pose(X, F, Z, hy);
            p[1] = new double[]{X - 0.07, F + 0.8, Z - 0.27};
            if (eating) { p[2] = new double[]{X + 0.24, F + 0.92, Z - 0.06}; p[3] = new double[]{X + 0.045, hy - 0.05, Z - 0.115}; }
            else p[3] = new double[]{X + 0.07, F + 0.82, Z - 0.27};
            return p;
        }

        void draw(Engine3D e, Graphics2D g, double X, double F, double Z, double[][] pose) {
            double y = F + 0.62, z = Z - 0.27;
            e.limb(g, X, y + 0.02, z, X, y + 0.2, z, 0.06, 0.085, new Color(205, 40, 40));
            e.limb(g, X, y + 0.08, z, X, y + 0.14, z, 0.07, 0.077, new Color(245, 245, 245));
            e.ball(g, X, y + 0.215, z, 0.085, 0.04, 0.085, new Color(250, 226, 150), 4, 8, false);
            for (int i = 0; i < 6; i++) e.ball(g, X + 0.05 * Math.cos(i * 1.1), y + 0.245, z + 0.05 * Math.sin(i * 1.1), 0.022, 0.02, 0.022, new Color(252, 240, 200), 3, 5, false);
        }
    }

    static class Soda extends Prop {
        double[][] pose(double X, double F, double Z, double hy) {
            double[][] p = super.pose(X, F, Z, hy);
            p[2] = new double[]{X + 0.25, F + 0.82, Z - 0.02};
            p[3] = new double[]{X + 0.17, F + 0.9, Z - 0.24};
            return p;
        }

        void draw(Engine3D e, Graphics2D g, double X, double F, double Z, double[][] pose) {
            double x = pose[3][0], y = pose[3][1], z = pose[3][2];
            e.limb(g, x, y - 0.03, z, x, y + 0.12, z, 0.038, 0.05, new Color(215, 45, 45));
            e.ball(g, x, y + 0.125, z, 0.052, 0.012, 0.052, new Color(240, 240, 240), 3, 8, false);
            e.limb(g, x, y + 0.12, z, x + 0.012, y + 0.23, z - 0.01, 0.005, 0.005, new Color(250, 250, 250));
        }
    }

    static class Phone extends Prop {
        double[][] pose(double X, double F, double Z, double hy) {
            return new double[][]{{X - 0.18, F + 0.82, Z - 0.12}, {X - 0.07, F + 0.82, Z - 0.34}, {X + 0.18, F + 0.82, Z - 0.12}, {X + 0.07, F + 0.82, Z - 0.34}};
        }

        void draw(Engine3D e, Graphics2D g, double X, double F, double Z, double[][] pose) {
            double x = (pose[1][0] + pose[3][0]) / 2;
            double y = F + 0.88;
            double z = Z - 0.36;
            double width = 0.08, height = 0.14;
            double edge = 0.014;
            double depth = 0.010;

            e.fill(g, new Color(235, 239, 244),
                    x - width / 2, y - height / 2, z - depth,
                    x + width / 2, y - height / 2, z - depth,
                    x + width / 2, y + height / 2, z - depth,
                    x - width / 2, y + height / 2, z - depth);
            e.fill(g, new Color(18, 22, 28),
                    x - width / 2 + edge, y - height / 2 + edge, z - depth - 0.002,
                    x + width / 2 - edge, y - height / 2 + edge, z - depth - 0.002,
                    x + width / 2 - edge, y + height / 2 - edge, z - depth - 0.002,
                    x - width / 2 + edge, y + height / 2 - edge, z - depth - 0.002);

            e.fill(g, new Color(28, 92, 155),
                    x - width / 2 + edge * 2, y - height / 2 + edge * 2, z - depth - 0.004,
                    x + width / 2 - edge * 2, y - height / 2 + edge * 2, z - depth - 0.004,
                    x + width / 2 - edge * 2, y + height / 2 - edge * 2, z - depth - 0.004,
                    x - width / 2 + edge * 2, y + height / 2 - edge * 2, z - depth - 0.004);

            double icon = 0.025;
            e.ball(g, x - width * 0.22, y + height * 0.24, z - depth - 0.006,
                    icon, icon, icon * 0.15, new Color(210, 245, 255), 6, 8, false);
            e.limb(g, x - width * 0.28, y + height * 0.08, z - depth - 0.006,
                    x + width * 0.28, y + height * 0.08, z - depth - 0.006,
                    0.006, 0.006, new Color(210, 235, 255));
            e.limb(g, x - width * 0.28, y - height * 0.08, z - depth - 0.006,
                    x + width * 0.28, y - height * 0.08, z - depth - 0.006,
                    0.006, 0.006, new Color(210, 235, 255));
            e.ball(g, x, y - height * 0.38, z - depth - 0.008,
                    0.008, 0.008, 0.003, new Color(220, 225, 230), 5, 7, false);

            if (e.cz < z) return;
            e.glow(g, x, y - height * 0.25, z - depth - 0.01,
                    0.16, new Color(70, 145, 210, 28));
        }
    }
}

import javax.swing.*;
import javax.swing.Timer;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

// small 3D engine: camera, lighting, shapes, cached multi-core rendering, frame limit
abstract class Engine3D extends JPanel {
    static final double NEAR = 0.08;
    static final int THREADS = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
    static final double RENDER_SCALE = 1.12;
    static final double GPU_SCALE = 1.0;
    static final ExecutorService POOL = Executors.newFixedThreadPool(THREADS, r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });

    static {
        Thread t = new Thread(() -> { try { Thread.sleep(Long.MAX_VALUE); } catch (InterruptedException e) { } });
        t.setDaemon(true);
        t.start();
    }

    // camera
    double cx, cy, cz, sinP, cosP, sinY, cosY, foc, midX, midY, house = 1, ambient = 0.08;
    // lights
    double[] sun = {0, 3.2, 0};
    double[][] lamps = new double[0][];
    // settings
    static final int TARGET_FPS = 60;
    // frame
    BufferedImage cache;
    int[] pixels;
    double[] zBuffer;
    int[] alphaPixels;
    double[] alphaDepth;
    int bufferWidth;
    boolean dirty = true, queued;
    volatile boolean gpuChecked;
    boolean gpuFrame;
    GpuRenderer gpuRenderer;
    BufferedImage gpuCache;
    int[] gpuPixels;
    long nextFrame;
    final ThreadLocal<double[]> detail = ThreadLocal.withInitial(() -> new double[]{1});

    abstract void camera(int w, int h);
    abstract void scene(Graphics2D g);
    void overlay(Graphics2D g) { }

    // frame limiter
    public void repaint() {
        requestRepaint(true);
    }

    void requestRepaint(boolean invalidate) {
        if (invalidate) dirty = true;
        long wait = nextFrame - System.nanoTime();
        if (wait <= 0) super.repaint();
        else if (!queued) {
            queued = true;
            Timer t = new Timer((int) Math.max(1, wait / 1_000_000), e -> { queued = false; super.repaint(); });
            t.setRepeats(false);
            t.start();
        }
    }

    protected void paintComponent(Graphics g0) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        int rw = Math.max(1, (int) (w * RENDER_SCALE)), rh = Math.max(1, (int) (h * RENDER_SCALE));
        prepareBuffers(rw, rh);
        if (dirty) {
            dirty = false;
            long t0 = System.nanoTime();
            render(rw, rh);
            nextFrame = t0 + 1_000_000_000L / TARGET_FPS;
        }
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.drawImage(cache, 0, 0, w, h, null);
        camera(w, h);
        overlay(g);
        g.dispose();
    }

    void prepareBuffers(int rw, int rh) {
        if (cache == null || cache.getWidth() != rw || cache.getHeight() != rh) {
            cache = new BufferedImage(rw, rh, BufferedImage.TYPE_INT_RGB);
            pixels = ((DataBufferInt) cache.getRaster().getDataBuffer()).getData();
            zBuffer = new double[rw * rh];
            alphaPixels = new int[rw * rh];
            alphaDepth = new double[rw * rh];
            bufferWidth = rw;
            dirty = true;
        }
    }

    void preloadFrame(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalStateException("3D view has no size to preload");
        int rw = Math.max(1, (int) (width * RENDER_SCALE)), rh = Math.max(1, (int) (height * RENDER_SCALE));
        prepareBuffers(rw, rh);
        dirty = false;
        render(rw, rh);
        dirty = false;
    }

    // split the frame in bands and draw them on all cores
    void render(int w, int h) {
        camera(w, h);
        int gw = Math.max(1, (int) Math.ceil(w * GPU_SCALE)), gh = Math.max(1, (int) Math.ceil(h * GPU_SCALE));
        prepareRenderer(gw, gh);
        if (gpuRenderer != null) {
            Graphics2D g = cache.createGraphics();
            g.setClip(0, 0, gw, gh);
            gpuRenderer.beginFrame();
            gpuFrame = true;
            try {
                camera(gw, gh);
                scene(g);
            } finally {
                gpuFrame = false;
                g.dispose();
            }
            try {
                gpuRenderer.render(gpuPixels);
                Graphics2D downsample = cache.createGraphics();
                downsample.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                downsample.drawImage(gpuCache, 0, 0, w, h, null);
                downsample.dispose();
                return;
            } catch (RuntimeException | LinkageError e) {
                gpuRenderer.dispose();
                gpuRenderer = null;
                gpuCache = null;
                gpuPixels = null;
                System.err.println("GPU rendering failed; switching to CPU: " + e.getMessage());
            }
        }
        renderSoftware(w, h);
    }

    void prepareRenderer(int gw, int gh) {
        if (gpuRenderer != null && !gpuRenderer.matches(gw, gh)) {
            gpuRenderer.dispose();
            gpuRenderer = null;
            gpuCache = null;
            gpuPixels = null;
            gpuChecked = false;
        }
        if (!gpuChecked) {
            gpuChecked = true;
            if ("cpu".equalsIgnoreCase(System.getProperty("cinema.renderer"))) {
                System.out.println("CPU renderer selected");
            } else {
                try {
                    gpuRenderer = new GpuRenderer(gw, gh);
                    gpuCache = new BufferedImage(gw, gh, BufferedImage.TYPE_INT_RGB);
                    gpuPixels = ((DataBufferInt) gpuCache.getRaster().getDataBuffer()).getData();
                    System.out.println("GPU renderer: " + gpuRenderer.renderer);
                } catch (RuntimeException | LinkageError e) {
                    System.err.println("GPU unavailable; using CPU renderer: " + e.getMessage());
                }
            }
        }
    }

    void renderSoftware(int w, int h) {
        camera(w, h);
        Arrays.fill(zBuffer, 0);
        Arrays.fill(alphaDepth, 0);
        int n = Math.max(1, Math.min(THREADS, h / 160));
        Graphics2D[] gs = new Graphics2D[n];
        for (int i = 0; i < n; i++) {
            gs[i] = cache.createGraphics();
            gs[i].setClip(0, h * i / n, w, h * (i + 1) / n - h * i / n);
            gs[i].setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            gs[i].setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        }
        if (n == 1) scene(gs[0]);
        else {
            List<Callable<Object>> jobs = new ArrayList<>();
            for (Graphics2D g : gs) jobs.add(() -> { scene(g); return null; });
            try { for (Future<Object> f : POOL.invokeAll(jobs)) f.get(); } catch (Exception e) { throw new RuntimeException(e); }
        }
        for (Graphics2D g : gs) g.dispose();
        compositeAlpha(w, h);
    }

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
    static double lerp(double a, double b, double e) { return a + (b - a) * e; }

    // projection
    double[] cam(double x, double y, double z) {
        double vx = x - cx, vy = y - cy, vz = z - cz;
        double xc = vx * cosY - vz * sinY, d0 = -vx * sinY - vz * cosY;
        return new double[]{xc, vy * cosP + d0 * sinP, -vy * sinP + d0 * cosP};
    }

    double depth(double x, double y, double z) {
        double vx = x - cx, vy = y - cy, vz = z - cz;
        double d0 = -vx * sinY - vz * cosY;
        return -vy * sinP + d0 * cosP;
    }

    // project polygon points and cut at the near plane
    double[] project(double... p) {
        int n = p.length / 3, k = 0;
        double[] out = new double[6 * n];
        double vx = p[3 * n - 3] - cx, vy = p[3 * n - 2] - cy, vz = p[3 * n - 1] - cz;
        double prevX = vx * cosY - vz * sinY, d0 = -vx * sinY - vz * cosY;
        double prevY = vy * cosP + d0 * sinP, prevZ = -vy * sinP + d0 * cosP;
        for (int i = 0; i < n; i++) {
            vx = p[3 * i] - cx; vy = p[3 * i + 1] - cy; vz = p[3 * i + 2] - cz;
            double curX = vx * cosY - vz * sinY;
            d0 = -vx * sinY - vz * cosY;
            double curY = vy * cosP + d0 * sinP, curZ = -vy * sinP + d0 * cosP;
            boolean in = curZ >= NEAR, was = prevZ >= NEAR;
            if (in != was) {
                double s = (NEAR - prevZ) / (curZ - prevZ);
                double x = prevX + s * (curX - prevX), y = prevY + s * (curY - prevY);
                out[k++] = midX + foc * x / NEAR;
                out[k++] = midY - foc * y / NEAR;
                out[k++] = NEAR;
            }
            if (in) {
                out[k++] = midX + foc * curX / curZ;
                out[k++] = midY - foc * curY / curZ;
                out[k++] = curZ;
            }
            prevX = curX; prevY = curY; prevZ = curZ;
        }
        return k < 9 ? null : Arrays.copyOf(out, k);
    }

    double[] screen(double... p) {
        double[] q = project(p);
        if (q == null) return null;
        double[] out = new double[2 * q.length / 3];
        for (int i = 0, j = 0; i < q.length; i += 3) { out[j++] = q[i]; out[j++] = q[i + 1]; }
        return out;
    }

    boolean onScreen(Graphics2D g, double[] s) {
        return onScreen(g, s, 2);
    }

    boolean onScreen(Graphics2D g, double[] s, int stride) {
        Rectangle r = g.getClipBounds();
        double x0 = s[0], x1 = s[0], y0 = s[1], y1 = s[1];
        for (int i = stride; i < s.length; i += stride) {
            x0 = Math.min(x0, s[i]); x1 = Math.max(x1, s[i]);
            y0 = Math.min(y0, s[i + 1]); y1 = Math.max(y1, s[i + 1]);
        }
        return x1 >= r.x && x0 <= r.x + r.width && y1 >= r.y && y0 <= r.y + r.height;
    }

    void paint(Graphics2D g, Color c, double[] s) {
        if (c.getAlpha() != 255) {
            if (gpuFrame) gpuRenderer.addTransparent(c, s);
            else rasterizeAlpha(g, c, s);
            return;
        }
        if (gpuFrame) {
            gpuRenderer.add(c, s);
            return;
        }
        rasterize(g, c, s);
    }

    void rasterizeAlpha(Graphics2D g, Color c, double[] s) {
        Rectangle clip = g.getClipBounds();
        int n = s.length / 3;
        int rgba = c.getRGB();
        for (int i = 1; i < n - 1; i++) {
            double ax = s[0], ay = s[1], az = s[2];
            double bx = s[i * 3], by = s[i * 3 + 1], bz = s[i * 3 + 2];
            double dx = s[(i + 1) * 3], dy = s[(i + 1) * 3 + 1], dz = s[(i + 1) * 3 + 2];
            double area = edge(ax, ay, bx, by, dx, dy);
            if (Math.abs(area) < 1e-8) continue;
            int x0 = Math.max(clip.x, (int) Math.floor(Math.min(ax, Math.min(bx, dx))));
            int x1 = Math.min(clip.x + clip.width - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, dx))));
            int y0 = Math.max(clip.y, (int) Math.floor(Math.min(ay, Math.min(by, dy))));
            int y1 = Math.min(clip.y + clip.height - 1, (int) Math.ceil(Math.max(ay, Math.max(by, dy))));
            double invArea = 1 / area;
            double waDx = (dy - by) * invArea, waDy = (bx - dx) * invArea;
            double wbDx = (ay - dy) * invArea, wbDy = (dx - ax) * invArea;
            double waRow = edge(bx, by, dx, dy, x0 + 0.5, y0 + 0.5) * invArea;
            double wbRow = edge(dx, dy, ax, ay, x0 + 0.5, y0 + 0.5) * invArea;
            double ia = 1 / az, ib = 1 / bz, id = 1 / dz;
            for (int y = y0; y <= y1; y++) {
                double wa = waRow, wb = wbRow;
                int index = y * bufferWidth + x0;
                for (int x = x0; x <= x1; x++, index++) {
                    double wd = 1 - wa - wb;
                    if (wa >= 0 && wb >= 0 && wd >= 0) {
                        double invZ = wa * ia + wb * ib + wd * id;
                        if (invZ > alphaDepth[index]) {
                            alphaDepth[index] = invZ;
                            alphaPixels[index] = rgba;
                        }
                    }
                    wa += waDx;
                    wb += wbDx;
                }
                waRow += waDy;
                wbRow += wbDy;
            }
        }
    }

    void compositeAlpha(int w, int h) {
        for (int i = 0; i < w * h; i++) {
            int src = alphaPixels[i], a = src >>> 24;
            if (a == 0 || alphaDepth[i] <= zBuffer[i]) continue;
            int dst = pixels[i], inv = 255 - a;
            int r = (((src >> 16) & 255) * a + ((dst >> 16) & 255) * inv) / 255;
            int g = (((src >> 8) & 255) * a + ((dst >> 8) & 255) * inv) / 255;
            int b = ((src & 255) * a + (dst & 255) * inv) / 255;
            pixels[i] = (r << 16) | (g << 8) | b;
        }
    }

    void rasterize(Graphics2D g, Color c, double[] s) {
        Rectangle clip = g.getClipBounds();
        int n = s.length / 3;
        for (int i = 1; i < n - 1; i++) {
            int a = 0, b = i, d = i + 1;
            double ax = s[a * 3], ay = s[a * 3 + 1], az = s[a * 3 + 2];
            double bx = s[b * 3], by = s[b * 3 + 1], bz = s[b * 3 + 2];
            double dx = s[d * 3], dy = s[d * 3 + 1], dz = s[d * 3 + 2];
            double area = edge(ax, ay, bx, by, dx, dy);
            if (Math.abs(area) < 1e-8) continue;
            int x0 = Math.max(clip.x, (int) Math.floor(Math.min(ax, Math.min(bx, dx))));
            int x1 = Math.min(clip.x + clip.width - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, dx))));
            int y0 = Math.max(clip.y, (int) Math.floor(Math.min(ay, Math.min(by, dy))));
            int y1 = Math.min(clip.y + clip.height - 1, (int) Math.ceil(Math.max(ay, Math.max(by, dy))));
            double invArea = 1 / area;
            double waDx = (dy - by) * invArea, waDy = (bx - dx) * invArea;
            double wbDx = (ay - dy) * invArea, wbDy = (dx - ax) * invArea;
            double waRow = edge(bx, by, dx, dy, x0 + 0.5, y0 + 0.5) * invArea;
            double wbRow = edge(dx, dy, ax, ay, x0 + 0.5, y0 + 0.5) * invArea;
            double ia = 1 / az, ib = 1 / bz, id = 1 / dz;
            int rgb = c.getRGB() & 0x00ffffff;
            for (int y = y0; y <= y1; y++) {
                double wa = waRow, wb = wbRow;
                int index = y * bufferWidth + x0;
                for (int x = x0; x <= x1; x++, index++) {
                    double wd = 1 - wa - wb;
                    if (wa >= 0 && wb >= 0 && wd >= 0) {
                        double invZ = wa * ia + wb * ib + wd * id;
                        if (invZ > zBuffer[index]) {
                            zBuffer[index] = invZ;
                            pixels[index] = rgb;
                        }
                    }
                    wa += waDx;
                    wb += wbDx;
                }
                waRow += waDy;
                wbRow += wbDy;
            }
        }
    }

    double edge(double ax, double ay, double bx, double by, double x, double y) {
        return (x - ax) * (by - ay) - (y - ay) * (bx - ax);
    }

    void fill(Graphics2D g, Color c, double... p) {
        double[] s = project(p);
        if (s != null && onScreen(g, s, 3)) paint(g, c, s);
    }

    void face(Graphics2D g, Color c, double nx, double ny, double nz, double... p) {
        double[] s = project(p);
        if (s == null || !onScreen(g, s, 3)) return;
        double mx = 0, my = 0, mz = 0;
        int n = p.length / 3;
        for (int i = 0; i < n; i++) { mx += p[3 * i]; my += p[3 * i + 1]; mz += p[3 * i + 2]; }
        paint(g, light(c, mx / n, my / n, mz / n, nx, ny, nz), s);
    }

    void box(Graphics2D g, double x0, double x1, double y0, double y1, double z0, double z1, Color c) {
        box(g, x0, x1, y0, y1, z0, z1, c, true);
    }

    void box(Graphics2D g, double x0, double x1, double y0, double y1, double z0, double z1, Color c, boolean lit) {
        if (cz > z1) boxFace(g, c, lit, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        if (cz < z0) boxFace(g, c, lit, 0, 0, -1, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        if (cx < x0) boxFace(g, c, lit, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        if (cx > x1) boxFace(g, c, lit, 1, 0, 0, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        if (cy > y1) boxFace(g, c, lit, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
        if (cy < y0) boxFace(g, c, lit, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
    }

    void boxFace(Graphics2D g, Color c, boolean lit, double nx, double ny, double nz, double... p) {
        if (lit) face(g, c, nx, ny, nz, p);
        else {
            double shade = ny > 0 ? 1.12 : ny < 0 ? 0.6 : nx != 0 ? 0.76 : 0.94;
            fill(g, new Color(Math.min(255, (int) (c.getRed() * shade)),
                    Math.min(255, (int) (c.getGreen() * shade)),
                    Math.min(255, (int) (c.getBlue() * shade))), p);
        }
    }

    void glow(Graphics2D g, double x, double y, double z, double rad, Color c) {
        double[] p = cam(x, y, z);
        if (p[2] < 0.2) return;
        double sx = midX + foc * p[0] / p[2], sy = midY - foc * p[1] / p[2], r = foc * rad / p[2];
        Rectangle clip = g.getClipBounds();
        if (r < 1 || !clip.intersects(sx - r, sy - r, 2 * r, 2 * r)) return;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(sx, sy), (float) r, new float[]{0f, 1f}, new Color[]{c, new Color(c.getRed(), c.getGreen(), c.getBlue(), 0)}));
        g.fill(new Ellipse2D.Double(sx - r, sy - r, 2 * r, 2 * r));
    }

    // lighting: ambient + screen + wall lamps + soft shine
    Color light(Color c, double x, double y, double z, double nx, double ny, double nz) {
        double up = 0.05 * (ny * 0.5 + 0.5);
        double lr = ambient + up, lg = ambient + up, lb = ambient + up;
        double sx = sun[0] - x, sy = sun[1] - y, sz = sun[2] - z, d2 = sx * sx + sy * sy + sz * sz, d = Math.sqrt(d2);
        double s = Math.max(0, (nx * sx + ny * sy + nz * sz) / d) * 2.4 / (1 + d2 / 180);
        lr += s * 0.95; lg += s; lb += s * 1.1;
        for (double[] l : lamps) {
            double ax = l[0] - x, ay = l[1] - y, az = l[2] - z, dd = ax * ax + ay * ay + az * az;
            boolean ceiling = l.length > 3;
            if (dd > (ceiling ? 260 : 80)) continue;
            double spread = ceiling ? 28 : 8;
            double power = ceiling ? l[3] : 0.65;
            double w = Math.max(0, (nx * ax + ny * ay + nz * az) / (Math.sqrt(dd) + 1e-6)) * power / (1 + dd / spread);
            lr += w; lg += w * (ceiling ? 0.94 : 0.62); lb += w * (ceiling ? 0.82 : 0.32);
        }
        double vx = cx - x, vy = cy - y, vz = cz - z, vl = Math.sqrt(vx * vx + vy * vy + vz * vz) + 1e-6;
        double hx = sx / d + vx / vl, hy = sy / d + vy / vl, hz = sz / d + vz / vl;
        double h = Math.max(0, (nx * hx + ny * hy + nz * hz) / (Math.sqrt(hx * hx + hy * hy + hz * hz) + 1e-6));
        double h2 = h * h, h4 = h2 * h2, h8 = h4 * h4, spec = h8 * h8 * 12 / (1 + d2 / 120);
        return new Color((int) clamp(c.getRed() * lr * house + spec, 0, 255), (int) clamp(c.getGreen() * lg * house + spec, 0, 255), (int) clamp(c.getBlue() * lb * house + spec, 0, 255));
    }

    // ellipsoid
    void ball(Graphics2D g, double x, double y, double z, double rx, double ry, double rz, Color c, int lat, int lon, boolean cap) {
        ball(g, x, y, z, rx, ry, rz, c, lat, lon, cap ? 1 : 0);
    }

    // cap: 0 all, 1 hair cap, 2 chin, 3 back half
    void ball(Graphics2D g, double x, double y, double z, double rx, double ry, double rz, Color c, int lat, int lon, int cap) {
        double dt = detail.get()[0];
        lat = Math.max(3, (int) Math.round(lat * dt));
        lon = Math.max(5, (int) Math.round(lon * dt));
        for (int i = 0; i < lat; i++)
            for (int j = 0; j < lon; j++) {
                double a0 = Math.PI * i / lat, a1 = Math.PI * (i + 1) / lat, b0 = 2 * Math.PI * j / lon, b1 = 2 * Math.PI * (j + 1) / lon;
                double am = (a0 + a1) / 2, bm = (b0 + b1) / 2;
                double nx = Math.sin(am) * Math.cos(bm) / rx, ny = Math.cos(am) / ry, nz = Math.sin(am) * Math.sin(bm) / rz, nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
                nx /= nl; ny /= nl; nz /= nl;
                if (cap == 1 && !(ny > 0.3 || nz > 0.15)) continue;
                if (cap == 2 && !(ny < 0.3 && nz < 0.4)) continue;
                if (cap == 3 && nz < 0.1) continue;
                double mx = x + rx * Math.sin(am) * Math.cos(bm), my = y + ry * Math.cos(am), mz = z + rz * Math.sin(am) * Math.sin(bm);
                if (nx * (cx - mx) + ny * (cy - my) + nz * (cz - mz) <= 0) continue;
                double[] s = project(
                        x + rx * Math.sin(a0) * Math.cos(b0), y + ry * Math.cos(a0), z + rz * Math.sin(a0) * Math.sin(b0),
                        x + rx * Math.sin(a1) * Math.cos(b0), y + ry * Math.cos(a1), z + rz * Math.sin(a1) * Math.sin(b0),
                        x + rx * Math.sin(a1) * Math.cos(b1), y + ry * Math.cos(a1), z + rz * Math.sin(a1) * Math.sin(b1),
                        x + rx * Math.sin(a0) * Math.cos(b1), y + ry * Math.cos(a0), z + rz * Math.sin(a0) * Math.sin(b1));
                if (s != null && onScreen(g, s, 3)) paint(g, light(c, mx, my, mz, nx, ny, nz), s);
            }
    }

    // cylinder
    void limb(Graphics2D g, double x0, double y0, double z0, double x1, double y1, double z1, double r0, double r1, Color c) {
        double ax = x1 - x0, ay = y1 - y0, az = z1 - z0, al = Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= al; ay /= al; az /= al;
        double ux = -az, uz = ax, ul = Math.sqrt(ux * ux + uz * uz);
        if (ul < 1e-3) { ux = 1; uz = 0; ul = 1; }
        ux /= ul; uz /= ul;
        double vx = ay * uz, vy = az * ux - ax * uz, vz = -ay * ux;
        int seg = detail.get()[0] > 0.9 ? 10 : 6;
        for (int k = 0; k < seg; k++) {
            double t0 = 2 * Math.PI * k / seg, t1 = 2 * Math.PI * (k + 1) / seg, tm = (t0 + t1) / 2;
            double nx = Math.cos(tm) * ux + Math.sin(tm) * vx, ny = Math.sin(tm) * vy, nz = Math.cos(tm) * uz + Math.sin(tm) * vz;
            double mx = (x0 + x1) / 2 + nx * (r0 + r1) / 2, my = (y0 + y1) / 2 + ny * (r0 + r1) / 2, mz = (z0 + z1) / 2 + nz * (r0 + r1) / 2;
            if (nx * (cx - mx) + ny * (cy - my) + nz * (cz - mz) <= 0) continue;
            double c0 = Math.cos(t0), s0 = Math.sin(t0), c1 = Math.cos(t1), s1 = Math.sin(t1);
            double[] s = project(
                    x0 + r0 * (c0 * ux + s0 * vx), y0 + r0 * s0 * vy, z0 + r0 * (c0 * uz + s0 * vz),
                    x0 + r0 * (c1 * ux + s1 * vx), y0 + r0 * s1 * vy, z0 + r0 * (c1 * uz + s1 * vz),
                    x1 + r1 * (c1 * ux + s1 * vx), y1 + r1 * s1 * vy, z1 + r1 * (c1 * uz + s1 * vz),
                    x1 + r1 * (c0 * ux + s0 * vx), y1 + r1 * s0 * vy, z1 + r1 * (c0 * uz + s0 * vz));
            if (s != null && onScreen(g, s, 3)) paint(g, light(c, mx, my, mz, nx, ny, nz), s);
        }
    }
}

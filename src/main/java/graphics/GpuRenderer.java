import com.jogamp.opengl.GL;
import com.jogamp.opengl.GL2;
import com.jogamp.opengl.GLAutoDrawable;
import com.jogamp.opengl.GLCapabilities;
import com.jogamp.opengl.GLDrawableFactory;
import com.jogamp.opengl.GLEventListener;
import com.jogamp.opengl.GLProfile;
import java.awt.Color;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

final class GpuRenderer implements GLEventListener {
    final int width, height;
    final GLAutoDrawable drawable;
    FloatBuffer vertices = allocateVertices(12);
    ByteBuffer colors = ByteBuffer.allocateDirect(12 * 3);
    int vertexCount;
    FloatBuffer transparentVertices = allocateVertices(12);
    ByteBuffer transparentColors = ByteBuffer.allocateDirect(12 * 4);
    int transparentVertexCount;
    int[] output;
    IntBuffer readback;
    String renderer;

    GpuRenderer(int width, int height) {
        this.width = width;
        this.height = height;
        GLProfile.initSingleton();
        GLProfile profile = GLProfile.get(GLProfile.GL2);
        GLCapabilities caps = new GLCapabilities(profile);
        caps.setOnscreen(false);
        caps.setDoubleBuffered(false);
        caps.setDepthBits(24);
        drawable = GLDrawableFactory.getFactory(profile).createOffscreenAutoDrawable(null, caps, null, width, height);
        drawable.addGLEventListener(this);
        try {
            drawable.display();
            if (renderer == null) throw new IllegalStateException("OpenGL did not provide a renderer");
            String name = renderer.toLowerCase(java.util.Locale.ROOT);
            if (name.contains("llvmpipe") || name.contains("softpipe") || name.contains("swrast")
                    || name.contains("software") || name.contains("basic render driver")
                    || name.contains("gdi generic")) {
                throw new IllegalStateException("OpenGL is using a software renderer: " + renderer);
            }
        } catch (RuntimeException | LinkageError e) {
            drawable.destroy();
            throw e;
        }
    }

    boolean matches(int w, int h) {
        return width == w && height == h;
    }

    void beginFrame() {
        vertexCount = 0;
        transparentVertexCount = 0;
        vertices.clear();
        colors.clear();
        transparentVertices.clear();
        transparentColors.clear();
    }

    void add(Color c, double[] polygon) {
        ensureCapacity(vertexCount + (polygon.length / 3 - 2) * 3);
        int rgb = c.getRGB();
        for (int i = 1; i < polygon.length / 3 - 1; i++) {
            addVertex(vertices, colors, 3, polygon, 0, rgb);
            addVertex(vertices, colors, 3, polygon, i, rgb);
            addVertex(vertices, colors, 3, polygon, i + 1, rgb);
        }
    }

    void addTransparent(Color c, double[] polygon) {
        int count = (polygon.length / 3 - 2) * 3;
        ensureTransparentCapacity(transparentVertexCount + count);
        int rgba = c.getRGB();
        for (int i = 1; i < polygon.length / 3 - 1; i++) {
            addVertex(transparentVertices, transparentColors, 4, polygon, 0, rgba);
            addVertex(transparentVertices, transparentColors, 4, polygon, i, rgba);
            addVertex(transparentVertices, transparentColors, 4, polygon, i + 1, rgba);
        }
    }

    void ensureCapacity(int count) {
        int capacity = vertices.capacity() / 3;
        if (count <= capacity) return;
        int size = Math.max(count, capacity * 2);
        FloatBuffer nextVertices = allocateVertices(size);
        ByteBuffer nextColors = ByteBuffer.allocateDirect(size * 3);
        vertices.flip();
        colors.flip();
        nextVertices.put(vertices);
        nextColors.put(colors);
        vertices = nextVertices;
        colors = nextColors;
    }

    static FloatBuffer allocateVertices(int count) {
        return ByteBuffer.allocateDirect(count * 3 * Float.BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    void ensureTransparentCapacity(int count) {
        int capacity = transparentVertices.capacity() / 3;
        if (count <= capacity) return;
        int size = Math.max(count, capacity * 2);
        FloatBuffer nextVertices = allocateVertices(size);
        ByteBuffer nextColors = ByteBuffer.allocateDirect(size * 4);
        transparentVertices.flip();
        transparentColors.flip();
        nextVertices.put(transparentVertices);
        nextColors.put(transparentColors);
        transparentVertices = nextVertices;
        transparentColors = nextColors;
    }

    void addVertex(FloatBuffer targetVertices, ByteBuffer targetColors, int colorSize, double[] polygon, int point, int rgba) {
        if (colorSize == 3) vertexCount++;
        else transparentVertexCount++;
        targetVertices.put((float) polygon[3 * point]);
        targetVertices.put((float) polygon[3 * point + 1]);
        targetVertices.put((float) (2 * Engine3D.NEAR / polygon[3 * point + 2] - 1));
        targetColors.put((byte) (rgba >> 16));
        targetColors.put((byte) (rgba >> 8));
        targetColors.put((byte) rgba);
        if (colorSize == 4) targetColors.put((byte) (rgba >> 24));
    }

    void render(int[] pixels) {
        output = pixels;
        drawable.display();
        output = null;
    }

    void dispose() {
        drawable.destroy();
    }

    public void init(GLAutoDrawable d) {
        GL2 gl = d.getGL().getGL2();
        renderer = gl.glGetString(GL.GL_RENDERER);
        gl.glDisable(GL.GL_CULL_FACE);
        gl.glDisable(GL.GL_BLEND);
        gl.glEnable(GL.GL_DEPTH_TEST);
        gl.glDepthFunc(GL.GL_LESS);
        gl.glClearDepth(1);
    }

    public void display(GLAutoDrawable d) {
        GL2 gl = d.getGL().getGL2();
        gl.glViewport(0, 0, width, height);
        gl.glClearColor(4f / 255, 4f / 255, 8f / 255, 1);
        gl.glClear(GL.GL_COLOR_BUFFER_BIT | GL.GL_DEPTH_BUFFER_BIT);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glLoadIdentity();
        gl.glOrtho(0, width, height, 0, -1, 1);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glLoadIdentity();
        draw(gl, vertices, colors, vertexCount, 3);
        if (transparentVertexCount > 0) {
            gl.glEnable(GL.GL_BLEND);
            gl.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA);
            gl.glDepthMask(false);
            draw(gl, transparentVertices, transparentColors, transparentVertexCount, 4);
            gl.glDepthMask(true);
            gl.glDisable(GL.GL_BLEND);
        }
        if (output == null) return;
        if (readback == null || readback.capacity() < width * height) {
            readback = ByteBuffer.allocateDirect(width * height * Integer.BYTES)
                    .order(ByteOrder.nativeOrder()).asIntBuffer();
        }

        readback.clear();
        gl.glReadPixels(0, 0, width, height, GL.GL_BGRA, GL2.GL_UNSIGNED_INT_8_8_8_8_REV, readback);
        readback.limit(width * height);
        for (int y = 0; y < height; y++)
            readback.position((height - 1 - y) * width).get(output, y * width, width);
    }

    void draw(GL2 gl, FloatBuffer vertexBuffer, ByteBuffer colorBuffer, int count, int colorSize) {
        if (count == 0) return;
        vertexBuffer.flip();
        colorBuffer.flip();
        gl.glEnableClientState(GL2.GL_VERTEX_ARRAY);
        gl.glEnableClientState(GL2.GL_COLOR_ARRAY);
        gl.glVertexPointer(3, GL.GL_FLOAT, 0, vertexBuffer);
        gl.glColorPointer(colorSize, GL.GL_UNSIGNED_BYTE, 0, colorBuffer);
        gl.glDrawArrays(GL.GL_TRIANGLES, 0, count);
        gl.glDisableClientState(GL2.GL_COLOR_ARRAY);
        gl.glDisableClientState(GL2.GL_VERTEX_ARRAY);
    }

    public void reshape(GLAutoDrawable d, int x, int y, int w, int h) { }
    public void dispose(GLAutoDrawable d) { }
}

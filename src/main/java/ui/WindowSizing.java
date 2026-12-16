import java.awt.Dimension;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;

final class WindowSizing {
    private WindowSizing() { }

    static void fit(Window window, Window owner, Dimension preferred, Dimension minimum) {
        HandCursor.install();
        HandCursor.applyTree(window);
        Rectangle bounds = availableBounds(owner == null ? window : owner);
        int width = Math.min(preferred.width, bounds.width);
        int height = Math.min(preferred.height, bounds.height);
        window.setMaximumSize(new Dimension(bounds.width, bounds.height));
        window.setMinimumSize(new Dimension(Math.min(minimum.width, width),
                Math.min(minimum.height, height)));
        window.setSize(width, height);
        center(window, owner, bounds, width, height);
    }

    static void fitAspectRatio(Window window, Window owner, int preferredWidth,
                              int minimumWidth, int aspectWidth, int aspectHeight) {
        HandCursor.install();
        HandCursor.applyTree(window);
        Rectangle bounds = availableBounds(owner == null ? window : owner);
        int width = Math.min(preferredWidth, bounds.width);
        int height = width * aspectHeight / aspectWidth;
        if (height > bounds.height) {
            height = bounds.height;
            width = height * aspectWidth / aspectHeight;
        }
        int minWidth = Math.min(minimumWidth, width);
        int minHeight = minWidth * aspectHeight / aspectWidth;
        window.setMaximumSize(new Dimension(bounds.width, bounds.height));
        window.setMinimumSize(new Dimension(minWidth, minHeight));
        window.setSize(width, height);
        center(window, owner, bounds, width, height);
    }

    private static Rectangle availableBounds(Window reference) {
        GraphicsConfiguration configuration = reference == null
                ? GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration()
                : reference.getGraphicsConfiguration();
        Rectangle screen = configuration.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
        return new Rectangle(screen.x + insets.left, screen.y + insets.top,
                Math.max(1, screen.width - insets.left - insets.right),
                Math.max(1, screen.height - insets.top - insets.bottom));
    }

    private static void center(Window window, Window owner, Rectangle bounds, int width, int height) {
        int x = owner == null ? bounds.x + (bounds.width - width) / 2
                : owner.getX() + (owner.getWidth() - width) / 2;
        int y = owner == null ? bounds.y + (bounds.height - height) / 2
                : owner.getY() + (owner.getHeight() - height) / 2;
        x = Math.max(bounds.x, Math.min(x, bounds.x + bounds.width - width));
        y = Math.max(bounds.y, Math.min(y, bounds.y + bounds.height - height));
        window.setLocation(x, y);
    }
}

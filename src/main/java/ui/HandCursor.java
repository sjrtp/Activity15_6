import javax.swing.AbstractButton;
import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.MouseEvent;

final class HandCursor {
    private static final Cursor HAND = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
    private static boolean installed;

    private HandCursor() { }

    static synchronized void install() {
        if (installed) return;
        AWTEventListener listener = event -> {
            if (!(event instanceof MouseEvent mouse)
                    || (mouse.getID() != MouseEvent.MOUSE_ENTERED
                    && mouse.getID() != MouseEvent.MOUSE_MOVED)) return;
            Component component = mouse.getComponent();
            if (component instanceof AbstractButton button) {
                Cursor cursor = button.isEnabled() ? HAND : Cursor.getDefaultCursor();
                if (component.getCursor().getType() != cursor.getType()) {
                    component.setCursor(cursor);
                }
            }
        };
        Toolkit.getDefaultToolkit().addAWTEventListener(listener,
                AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK);
        installed = true;
    }

    static void applyTree(Component component) {
        if (component instanceof AbstractButton) component.setCursor(HAND);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) applyTree(child);
        }
    }
}
